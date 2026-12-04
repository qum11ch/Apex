package com.example.f1app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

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
import java.util.List;

/**
 * The season of one driver for the widget: place, points, wins, podiums, poles, the last races.
 *
 * The table comes from standingsRepository (our database, then Jolpica). When the table is ours,
 * the races and the poles are ours too: raceResults of the season in one read, and
 * qualifying/{season}/{round} for every round. The table was checked against the schedule, so
 * the rounds are all there. When a qualifying round is missing, the poles are asked from
 * Jolpica as a whole. A table from Jolpica keeps the old way: three Jolpica requests.
 */
final class widgetDriverSeasonLoader {

    enum State {
        READY, NO_SEASON_ENTRY, ERROR
    }

    interface Callback {
        void onLoaded(State state, JSONObject snapshot, boolean stale);
    }

    private static final String BASE = "https://api.jolpi.ca/ergast/f1/";
    private static final String TAG = "WidgetDriverSeason";
    private static final long TTL_MS = 3 * 60 * 60 * 1000L;

    private widgetDriverSeasonLoader() {
    }

    static void load(Context context, int season, String fullName,
                     boolean force, Callback callback) {
        Context app = context.getApplicationContext();

        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(
                    () -> load(app, season, fullName, force, callback));
            return;
        }

        if (season < 1950 || fullName == null || fullName.trim().isEmpty()) {
            callback.onLoaded(State.ERROR, null, false);
            return;
        }

        new Load(app, season, fullName.trim(), force, callback).start();
    }

    private static final class Load {
        final int season;
        final String fullName;
        final String key;
        final boolean force;
        final Callback callback;
        final SharedPreferences prefs;
        final JSONObject old;
        final Handler main = new Handler(Looper.getMainLooper());
        final Runnable timeout;

        boolean finished;
        boolean fromRtdb;
        JSONObject snapshot;
        String driverId;
        final List<Integer> seasonRounds = new ArrayList<>();

        Load(Context app, int season, String fullName,
             boolean force, Callback callback) {
            this.season = season;
            this.fullName = fullName;
            this.force = force;
            this.callback = callback;
            this.key = season + ":" + fullName;
            this.prefs = app.getSharedPreferences(
                    "widget_driver_seasons", Context.MODE_PRIVATE);
            this.old = read(prefs.getString(key, null));
            this.timeout = this::fail;
        }

        void start() {
            long age = old == null ? Long.MAX_VALUE
                    : System.currentTimeMillis() - old.optLong("updatedAt");

            if (!force && old != null && age >= 0 && age < TTL_MS) {
                android.util.Log.i(TAG, season + " " + fullName + ": saved snapshot, no request");
                finish(State.READY, old, false);
                return;
            }

            main.postDelayed(timeout, 45_000L);

            standingsRepository.load(standingsRepository.Kind.DRIVERS, String.valueOf(season),
                    null, table -> {
                        if (finished) {
                            return;
                        }

                        if (table == null) {
                            android.util.Log.w(TAG, "No standings from any source");
                            fail();
                            return;
                        }

                        android.util.Log.i(TAG, season + " " + fullName + ": standings from "
                                + table.source + ", " + table.quality);

                        try {
                            fromRtdb = standingsRepository.SOURCE_RTDB.equals(table.source);
                            useStandings(table.json);
                        } catch (JSONException | RuntimeException error) {
                            android.util.Log.w(TAG, "Invalid standings", error);
                            fail();
                        }
                    });
        }

        /** The standings in the Jolpica shape, from either source. */
        void useStandings(JSONObject response) throws JSONException {
            JSONObject table = response.getJSONObject("MRData")
                    .getJSONObject("StandingsTable");

            requireSeason(table);
            JSONArray lists = table.getJSONArray("StandingsLists");
            JSONObject entry = null;

            for (int i = 0; i < lists.length(); i++) {
                JSONArray rows = lists.getJSONObject(i)
                        .getJSONArray("DriverStandings");

                for (int j = 0; j < rows.length(); j++) {
                    JSONObject row = rows.getJSONObject(j);
                    JSONObject driver = row.getJSONObject("Driver");

                    String name = driver.getString("givenName")
                            + " " + driver.getString("familyName");

                    if (normalize(name).equals(normalize(fullName))) {
                        entry = row;
                        break;
                    }
                }

                if (entry != null) {
                    break;
                }
            }

            if (entry == null) {
                prefs.edit().remove(key).apply();
                finish(State.NO_SEASON_ENTRY, null, false);
                return;
            }

            JSONObject driver = entry.getJSONObject("Driver");
            driverId = driver.getString("driverId");

            snapshot = new JSONObject();
            snapshot.put("v", 4);
            snapshot.put("season", season);
            snapshot.put("fullName", fullName);
            snapshot.put("driverId", driverId);

            JSONArray constructors = entry.optJSONArray("Constructors");
            String teamId = "";
            String teamName = "";

            if (constructors != null && constructors.length() > 0) {
                JSONObject team = constructors.getJSONObject(constructors.length() - 1);
                teamId = team.optString("constructorId", "");
                teamName = team.optString("name", "");
            }

            // the same rename the driver page applies from 2026
            if (season >= 2026 && ("sauber".equals(teamId) || teamName.contains("Sauber"))) {
                teamId = "audi";
                teamName = "Audi";
            }

            // our protocols may hold redbull or astonmartin: the key of the database is red_bull
            String canonical = constructorColor.canonicalId(teamId);

            if (canonical != null && !canonical.isEmpty()) {
                teamId = canonical;
            }

            snapshot.put("teamId", teamId);
            snapshot.put("teamName", teamName);

            snapshot.put("code", driver.optString("code", ""));
            snapshot.put("position", entry.getString("positionText"));
            snapshot.put("points", entry.getString("points"));
            snapshot.put("wins", entry.getInt("wins"));

            loadResults();
        }

        // ---------- the races ----------

        void loadResults() {
            if (!fromRtdb) {
                android.util.Log.i(TAG, "The table is not ours: the results come from Jolpica");
                loadResultsFromJolpica();
                return;
            }

            seasonRacesFirebase.load(String.valueOf(season), races -> {
                if (finished) {
                    return;
                }

                if (races == null) {
                    android.util.Log.w(TAG, "No season races in our database: the results come from Jolpica");
                    fromRtdb = false;
                    loadResultsFromJolpica();
                    return;
                }

                try {
                    seasonRounds.clear();

                    for (int i = 0; i < races.length(); i++) {
                        seasonRounds.add(races.getJSONObject(i).getInt("round"));
                    }

                    android.util.Log.i(TAG, "Season races from our database: " + seasonRounds);
                    useResults(mine(races));
                } catch (JSONException | RuntimeException error) {
                    android.util.Log.w(TAG, "Invalid season races", error);
                    fail();
                }
            });
        }

        /** The races of the season cut to the one line of this driver; a round he missed is left out. */
        JSONArray mine(JSONArray races) throws JSONException {
            JSONArray cut = new JSONArray();

            for (int i = 0; i < races.length(); i++) {
                JSONObject race = races.getJSONObject(i);
                JSONArray rows = race.getJSONArray("Results");

                for (int j = 0; j < rows.length(); j++) {
                    JSONObject row = rows.getJSONObject(j);
                    JSONObject driver = row.optJSONObject("Driver");

                    if (driver != null && driverId.equals(driver.optString("driverId"))) {
                        JSONObject one = new JSONObject();
                        one.put("round", race.getString("round"));
                        one.put("raceName", race.getString("raceName"));
                        one.put("Results", new JSONArray().put(row));
                        cut.put(one);
                        break;
                    }
                }
            }

            return cut;
        }

        void loadResultsFromJolpica() {
            String url = BASE + season + "/drivers/"
                    + android.net.Uri.encode(driverId)
                    + "/results/?format=json&limit=100";

            get(url, response -> useResults(races(response)));
        }

        /** The races of this driver, one line each, in the Jolpica shape. */
        void useResults(JSONArray races) throws JSONException {
            List<JSONObject> results = new ArrayList<>();
            int podiums = 0;
            int scored = 0;
            int best = 0;
            int retired = 0;

            for (int i = 0; i < races.length(); i++) {
                JSONObject race = races.getJSONObject(i);
                JSONArray rows = race.getJSONArray("Results");

                if (rows.length() != 1) {
                    throw new JSONException("Expected one driver result");
                }

                JSONObject row = rows.getJSONObject(0);
                int position = row.getInt("position");

                String finishText = row.getString("positionText");

                if (row.optDouble("points", 0) > 0) {
                    scored++;
                }

                if (String.valueOf(position).equals(finishText) && (best == 0 || position < best)) {
                    best = position;
                }

                if ("R".equals(finishText)) {
                    retired++;
                }

                if (position >= 1 && position <= 3) {
                    podiums++;
                }

                JSONObject result = new JSONObject();
                result.put("round", race.getInt("round"));
                result.put("raceName", race.getString("raceName"));
                result.put("position", position);
                result.put("positionText", row.getString("positionText"));
                result.put("status", row.getString("status"));
                results.add(result);
            }

            results.sort((a, b) ->
                    Integer.compare(a.optInt("round"), b.optInt("round")));

            JSONArray recent = new JSONArray();

            for (int i = Math.max(0, results.size() - 5);
                 i < results.size(); i++) {
                recent.put(results.get(i));
            }

            snapshot.put("podiums", podiums);
            snapshot.put("scored", scored);
            snapshot.put("best", best);
            snapshot.put("retired", retired);
            snapshot.put("raceResultsCount", results.size());
            snapshot.put("recent", recent);

            loadQualifying();
        }

        // ---------- the poles ----------

        void loadQualifying() {
            if (fromRtdb && !seasonRounds.isEmpty()) {
                readQualifying();
            } else {
                loadQualifyingFromJolpica();
            }
        }

        /** Every round is read at once; the poles are counted when all the answers are in. */
        void readQualifying() {
            final int count = seasonRounds.size();
            final JSONArray[] answers = new JSONArray[count];
            final int[] waiting = {count};

            for (int i = 0; i < count; i++) {
                final int index = i;

                qualifyingFirebase.load(String.valueOf(season),
                        String.valueOf(seasonRounds.get(index)), results -> {
                            if (finished) {
                                return;
                            }

                            answers[index] = results;
                            waiting[0]--;

                            if (waiting[0] == 0) {
                                countPoles(answers);
                            }
                        });
            }
        }

        /** One round without data sends the whole count to Jolpica; all such rounds are logged. */
        void countPoles(JSONArray[] answers) {
            List<Integer> missing = new ArrayList<>();
            int poles = 0;

            for (int i = 0; i < answers.length; i++) {
                if (answers[i] == null) {
                    missing.add(seasonRounds.get(i));
                } else if (isMyPole(answers[i])) {
                    poles++;
                }
            }

            if (!missing.isEmpty()) {
                android.util.Log.w(TAG, "No qualifying in our database for rounds " + missing
                        + ": the poles come from Jolpica");
                loadQualifyingFromJolpica();
                return;
            }

            try {
                snapshot.put("poles", poles);
            } catch (JSONException error) {
                fail();
                return;
            }

            android.util.Log.i(TAG, "Poles from our database: " + poles);
            loadColor();
        }

        /** The driver of the first place: the same driverId, or the same code when the ids are written differently. */
        boolean isMyPole(JSONArray results) {
            for (int i = 0; i < results.length(); i++) {
                JSONObject row = results.optJSONObject(i);

                if (row == null || !"1".equals(row.optString("position"))) {
                    continue;
                }

                JSONObject driver = row.optJSONObject("Driver");

                if (driver == null) {
                    return false;
                }

                if (driverId.equals(driver.optString("driverId"))) {
                    return true;
                }

                String code = snapshot.optString("code");
                return !code.isEmpty() && code.equalsIgnoreCase(driver.optString("code"));
            }

            return false;
        }

        void loadQualifyingFromJolpica() {
            String url = BASE + season + "/drivers/"
                    + android.net.Uri.encode(driverId)
                    + "/qualifying/?format=json&limit=100";

            get(url, response -> {
                JSONArray races = races(response);
                int poles = 0;

                for (int i = 0; i < races.length(); i++) {
                    JSONArray rows = races.getJSONObject(i)
                            .getJSONArray("QualifyingResults");

                    if (rows.length() != 1) {
                        throw new JSONException("Expected one qualifying result");
                    }

                    if (rows.getJSONObject(0).getInt("position") == 1) {
                        poles++;
                    }
                }

                snapshot.put("poles", poles);
                loadColor();
            });
        }

        void loadColor() {
            String teamId = snapshot.optString("teamId");

            if (teamId.isEmpty()) {
                saveReady("");
                return;
            }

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
                            saveReady(color == null ? "" : color);
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            if (!finished) {
                                saveReady("");
                            }
                        }
                    });
        }

        void saveReady(String color) {
            try {
                snapshot.put("color", color);
                snapshot.put("updatedAt", System.currentTimeMillis());

                prefs.edit().putString(key, snapshot.toString()).apply();
                finish(State.READY, snapshot, false);
            } catch (JSONException | RuntimeException error) {
                android.util.Log.w(TAG, "Cannot save the season", error);
                fail();
            }
        }

        JSONArray races(JSONObject response) throws JSONException {
            JSONObject data = response.getJSONObject("MRData");
            JSONObject table = data.getJSONObject("RaceTable");
            requireSeason(table);

            JSONArray races = table.getJSONArray("Races");

            if (data.getInt("total") > races.length()) {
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
                            android.util.Log.w(TAG, "Invalid season data", error);
                            fail();
                        }
                    },
                    error -> {
                        if (!finished) {
                            android.util.Log.w(TAG, "Request failed", error);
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
            return value.optInt("v") == 4 ? value : null;
        } catch (JSONException error) {
            return null;
        }
    }

    private static String normalize(String value) {
        return java.text.Normalizer.normalize(
                        value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(java.util.Locale.ROOT)
                .trim()
                .replaceAll("\\s+", " ");
    }
}
