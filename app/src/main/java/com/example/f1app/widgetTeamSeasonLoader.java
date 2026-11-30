package com.example.f1app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.android.volley.Request;
import com.android.volley.toolbox.JsonObjectRequest;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

final class widgetTeamSeasonLoader {

    enum State {
        READY, NO_SEASON_ENTRY, ERROR
    }

    interface Callback {
        void onLoaded(State state, JSONObject snapshot, boolean stale);
    }

    private static final String BASE = "https://api.jolpi.ca/ergast/f1/";
    private static final String TAG = "WidgetTeamSeason";
    private static final long TTL_MS = 3 * 60 * 60 * 1000L;
    private static final int VERSION = 3;
    private static final int RECENT = 5;

    private widgetTeamSeasonLoader() {
    }

    static void load(Context context, int season, String teamName,
                     boolean force, Callback callback) {
        Context app = context.getApplicationContext();

        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(
                    () -> load(app, season, teamName, force, callback));
            return;
        }

        if (season < 1950 || teamName == null || teamName.trim().isEmpty()) {
            callback.onLoaded(State.ERROR, null, false);
            return;
        }

        new Load(app, season, teamName.trim(), force, callback).start();
    }

    private static final class Load {
        final int season;
        final String teamName;
        final String key;
        final boolean force;
        final Callback callback;
        final SharedPreferences prefs;
        final JSONObject old;
        final Handler main = new Handler(Looper.getMainLooper());
        final Runnable timeout;

        boolean finished;
        JSONObject snapshot;
        List<JSONObject> allResults = new ArrayList<>();
        String apiId;
        String teamId;

        Load(Context app, int season, String teamName,
             boolean force, Callback callback) {
            this.season = season;
            this.teamName = teamName;
            this.force = force;
            this.callback = callback;
            this.key = season + ":" + key(teamName);
            this.prefs = app.getSharedPreferences(
                    "widget_team_seasons", Context.MODE_PRIVATE);
            this.old = read(prefs.getString(key, null));
            this.timeout = this::fail;
        }

        void start() {
            long age = old == null ? Long.MAX_VALUE
                    : System.currentTimeMillis() - old.optLong("updatedAt");

            if (!force && old != null && age >= 0 && age < TTL_MS) {
                finish(State.READY, old, false);
                return;
            }

            main.postDelayed(timeout, 45_000L);

            get(BASE + season + "/constructorstandings/?format=json&limit=100",
                    response -> {
                        JSONObject table = response.getJSONObject("MRData")
                                .getJSONObject("StandingsTable");

                        requireSeason(table);
                        JSONArray lists = table.getJSONArray("StandingsLists");
                        JSONObject entry = null;
                        String entryName = "";

                        for (int i = 0; i < lists.length() && entry == null; i++) {
                            JSONArray rows = lists.getJSONObject(i)
                                    .getJSONArray("ConstructorStandings");

                            for (int j = 0; j < rows.length(); j++) {
                                JSONObject row = rows.getJSONObject(j);
                                JSONObject team = row.getJSONObject("Constructor");
                                String id = team.getString("constructorId");
                                String name = team.getString("name");
                                String appName = name;

                                // the same rename the driver widget applies from 2026
                                if (season >= 2026
                                        && ("sauber".equals(id) || name.contains("Sauber"))) {
                                    appName = "Audi";
                                }

                                if (sameTeam(appName, teamName) || sameTeam(name, teamName)) {
                                    entry = row;
                                    entryName = appName;
                                    break;
                                }
                            }
                        }

                        if (entry == null) {
                            Log.w(TAG, "No standings row for \"" + teamName + "\"");
                            prefs.edit().remove(key).apply();
                            finish(State.NO_SEASON_ENTRY, null, false);
                            return;
                        }

                        JSONObject team = entry.getJSONObject("Constructor");
                        apiId = team.getString("constructorId");
                        teamId = season >= 2026 && "sauber".equals(apiId) ? "audi" : apiId;

                        snapshot = new JSONObject();
                        snapshot.put("v", VERSION);
                        snapshot.put("season", season);
                        snapshot.put("teamName", entryName);
                        snapshot.put("teamId", teamId);
                        snapshot.put("position", entry.getString("positionText"));
                        snapshot.put("points", entry.getString("points"));
                        snapshot.put("wins", entry.getInt("wins"));

                        loadResults();
                    });
        }

        void loadResults() {
            get(BASE + season + "/constructors/" + android.net.Uri.encode(apiId)
                    + "/results/?format=json&limit=100", response -> {
                JSONArray races = races(response, "Results");
                List<JSONObject> results = new ArrayList<>();
                int podiums = 0;
                int best = 0;
                int retired = 0;

                for (int i = 0; i < races.length(); i++) {
                    JSONObject race = races.getJSONObject(i);
                    JSONArray rows = race.getJSONArray("Results");

                    if (rows.length() == 0) {
                        continue;
                    }

                    JSONArray cars = new JSONArray();

                    for (int j = 0; j < rows.length(); j++) {
                        JSONObject row = rows.getJSONObject(j);
                        JSONObject driver = row.getJSONObject("Driver");
                        int position = row.getInt("position");

                        if (position >= 1 && position <= 3) {
                            podiums++;
                        }

                        String finishText = row.getString("positionText");

                        if (String.valueOf(position).equals(finishText) && (best == 0 || position < best)) {
                            best = position;
                        }

                        if ("R".equals(finishText)) {
                            retired++;
                        }

                        JSONObject car = new JSONObject();
                        car.put("name", driver.getString("givenName")
                                + " " + driver.getString("familyName"));
                        car.put("code", driver.optString("code", ""));
                        car.put("position", position);
                        car.put("positionText", row.getString("positionText"));
                        car.put("status", row.getString("status"));
                        cars.put(car);
                    }

                    JSONObject result = new JSONObject();
                    result.put("round", race.getInt("round"));
                    result.put("raceName", race.getString("raceName"));
                    result.put("drivers", cars);
                    results.add(result);
                }

                results.sort(Comparator.comparingInt(a -> a.optInt("round")));
                allResults = results;

                JSONArray recent = new JSONArray();

                for (int i = Math.max(0, results.size() - RECENT);
                     i < results.size(); i++) {
                    recent.put(results.get(i));
                }

                snapshot.put("podiums", podiums);
                snapshot.put("best", best);
                snapshot.put("retired", retired);
                snapshot.put("raceResultsCount", results.size());
                snapshot.put("recent", recent);

                loadQualifying();
            });
        }

        void loadQualifying() {
            get(BASE + season + "/constructors/" + android.net.Uri.encode(apiId)
                    + "/qualifying/?format=json&limit=100", response -> {
                JSONArray races = races(response, "QualifyingResults");
                int poles = 0;

                for (int i = 0; i < races.length(); i++) {
                    JSONArray rows = races.getJSONObject(i)
                            .getJSONArray("QualifyingResults");

                    for (int j = 0; j < rows.length(); j++) {
                        if (rows.getJSONObject(j).getInt("position") == 1) {
                            poles++;
                        }
                    }
                }

                snapshot.put("poles", poles);
                loadLineup();
            });
        }

        /** The line-up comes from driverLineUp, like on the team page. */
        void loadLineup() {
            FirebaseDatabase.getInstance().getReference()
                    .child("driverLineUp").child("season")
                    .child(String.valueOf(season)).child(teamId).child("drivers")
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot data) {
                            if (finished) {
                                return;
                            }

                            List<String> names = new ArrayList<>();

                            for (DataSnapshot driver : data.getChildren()) {
                                // a driver marked false has left the team
                                if (driver.getKey() != null
                                        && !Boolean.FALSE.equals(driver.getValue())) {
                                    names.add(driver.getKey());
                                }
                            }

                            useLineup(names);
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            Log.w(TAG, "Line-up read failed", error.toException());

                            if (!finished) {
                                useLineup(new ArrayList<>());
                            }
                        }
                    });
        }

        void useLineup(List<String> names) {
            try {
                if (names.isEmpty()) {
                    names = lastRaceDrivers();
                }

                JSONArray lineup = new JSONArray();

                for (String name : names) {
                    String[] parts = driverNameFormatter.split(name);
                    String code = codeOf(name);

                    if (code.isEmpty()) {
                        String family = parts.length > 1 ? parts[1] : name;
                        code = family.length() >= 3
                                ? family.substring(0, 3).toUpperCase(Locale.ROOT)
                                : family.toUpperCase(Locale.ROOT);
                    }

                    JSONObject driver = new JSONObject();
                    driver.put("name", name);
                    driver.put("code", code);
                    lineup.put(driver);
                }

                snapshot.put("lineup", lineup);
                putDuel(lineup);
                loadColor();
            } catch (JSONException | RuntimeException error) {
                Log.w(TAG, "Invalid line-up", error);
                fail();
            }
        }

        void putDuel(JSONArray lineup) throws JSONException {
            int a = 0;
            int b = 0;

            if (lineup.length() >= 2) {
                String first = key(lineup.getJSONObject(0).getString("name"));
                String second = key(lineup.getJSONObject(1).getString("name"));

                for (JSONObject race : allResults) {
                    JSONObject carA = null;
                    JSONObject carB = null;
                    JSONArray cars = race.getJSONArray("drivers");

                    for (int i = 0; i < cars.length(); i++) {
                        JSONObject car = cars.getJSONObject(i);
                        String name = key(car.getString("name"));

                        if (name.equals(first)) {
                            carA = car;
                        } else if (name.equals(second)) {
                            carB = car;
                        }
                    }

                    // one of them did not race, or both did not finish: no point
                    if (carA == null || carB == null || (!classified(carA) && !classified(carB))) {
                        continue;
                    }

                    if (carA.getInt("position") < carB.getInt("position")) {
                        a++;
                    } else {
                        b++;
                    }
                }
            }

            snapshot.put("duelA", a);
            snapshot.put("duelB", b);
        }

        boolean classified(JSONObject car) {
            return String.valueOf(car.optInt("position")).equals(car.optString("positionText"));
        }

        List<String> lastRaceDrivers() {
            List<String> names = new ArrayList<>();
            JSONArray recent = snapshot.optJSONArray("recent");

            if (recent == null || recent.length() == 0) {
                return names;
            }

            JSONArray cars = recent.optJSONObject(recent.length() - 1)
                    .optJSONArray("drivers");

            for (int i = 0; cars != null && i < cars.length(); i++) {
                names.add(cars.optJSONObject(i).optString("name"));
            }

            return names;
        }

        String codeOf(String fullName) {
            JSONArray recent = snapshot.optJSONArray("recent");

            for (int i = recent == null ? -1 : recent.length() - 1; i >= 0; i--) {
                JSONArray cars = recent.optJSONObject(i).optJSONArray("drivers");

                for (int j = 0; cars != null && j < cars.length(); j++) {
                    JSONObject car = cars.optJSONObject(j);

                    if (key(car.optString("name")).equals(key(fullName))) {
                        return car.optString("code");
                    }
                }
            }

            return "";
        }

        void loadColor() {
            FirebaseDatabase.getInstance().getReference()
                    .child("constructors").child(teamId).child("color")
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot data) {
                            if (finished) {
                                return;
                            }

                            String color = teamColors.normalize(pastTeamPalette.resolve(
                                    teamId, data.getValue(String.class)));
                            saveColor(color == null ? "" : color);
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            if (!finished) {
                                saveColor("");
                            }
                        }
                    });
        }

        void saveColor(String color) {
            try {
                snapshot.put("color", color);
                snapshot.put("updatedAt", System.currentTimeMillis());

                prefs.edit().putString(key, snapshot.toString()).apply();
                finish(State.READY, snapshot, false);
            } catch (JSONException | RuntimeException error) {
                Log.w(TAG, "Cannot save the season", error);
                fail();
            }
        }

        JSONArray races(JSONObject response, String rowsField) throws JSONException {
            JSONObject data = response.getJSONObject("MRData");
            JSONObject table = data.getJSONObject("RaceTable");
            requireSeason(table);

            JSONArray races = table.getJSONArray("Races");
            int rows = 0;

            for (int i = 0; i < races.length(); i++) {
                rows += races.getJSONObject(i).getJSONArray(rowsField).length();
            }

            // limit counts result rows, two per race: compare rows, not races
            if (data.getInt("total") > rows) {
                throw new JSONException("Incomplete result page");
            }

            return races;
        }

        void requireSeason(JSONObject table) throws JSONException {
            if (!String.valueOf(season).equals(table.getString("season"))) {
                throw new JSONException("Unexpected season");
            }
        }

        void get(String url, JsonCallback next) {
            JsonObjectRequest request = new JsonObjectRequest(
                    Request.Method.GET, url, null,
                    response -> {
                        if (finished) {
                            return;
                        }

                        try {
                            next.accept(response);
                        } catch (JSONException | RuntimeException error) {
                            Log.w(TAG, "Invalid season data", error);
                            fail();
                        }
                    },
                    error -> {
                        if (!finished) {
                            Log.w(TAG, "Request failed", error);
                            fail();
                        }
                    });

            request.setShouldCache(false);
            request.setTag(this);
            apiQueue.get().add(request);
        }

        void fail() {
            finish(old == null ? State.ERROR : State.READY, old, old != null);
        }

        void finish(State state, JSONObject data, boolean stale) {
            if (finished) {
                return;
            }

            finished = true;
            main.removeCallbacks(timeout);
            apiQueue.get().cancelAll(this);
            callback.onLoaded(state, data, stale);
        }
    }

    private interface JsonCallback {
        void accept(JSONObject value) throws JSONException;
    }

    private static JSONObject read(String raw) {
        if (raw == null) {
            return null;
        }

        try {
            JSONObject value = new JSONObject(raw);
            return value.optInt("v") == VERSION ? value : null;
        } catch (JSONException error) {
            return null;
        }
    }

    private static boolean sameTeam(String a, String b) {
        String x = key(a);
        String y = key(b);

        if (x.isEmpty() || y.isEmpty()) {
            return false;
        }

        return x.equals(y)
                || (Math.min(x.length(), y.length()) >= 4
                && (x.startsWith(y) || y.startsWith(x)));
    }

    private static String key(String value) {
        String text = java.text.Normalizer.normalize(
                        value == null ? "" : value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replace("formula 1 team", "")
                .replace("f1 team", "")
                .replace("team", "")
                .replaceAll("[^a-z0-9]", "");

        switch (text) {
            case "racingbulls":
            case "visacashapprb":
                return "rb";
            default:
                return text;
        }
    }
}