package com.example.f1app;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A race or a sprint from our own database: raceResults/{season}/{round} and
 * sprintResults/{season}/{round}. The answer has the shape of the Jolpica Results (or
 * SprintResults) list, so every screen reads it the same way as before.
 *
 * The answer says whether it is COMPLETE: true when no winner and no classified "Finished" driver
 * lacks a finish time (see sessionTimeCheck). A protocol with gaps is only PARTIAL: the caller asks
 * Jolpica first and keeps this answer for the case that Jolpica has nothing.
 *
 * Like Jolpica: a lapped driver has no Time and the status "+1 Lap" / "+2 Laps" (from the laps of
 * the winner); a retirement has no Time; lap times are "1:54.210"; the gap of a driver is "+2.366"
 * or "+1:45.506"; the time of the winner is "1:20:26.843". The constructorId is the key of
 * constructors/ ("red_bull", "aston_martin"), also when a protocol wrote "redbull" or "astonmartin".
 *
 * The answer is null (the caller asks Jolpica) for a season before seasonResultsRepository.FIRST_SEASON,
 * a missing node, no rows, no network or after 4 s.
 */
final class raceSessionFirebase {

    /** A race or a sprint of one round. */
    static final class Loaded {
        final JSONArray results;
        final boolean complete;

        Loaded(JSONArray results, boolean complete) {
            this.results = results;
            this.complete = complete;
        }
    }

    /** All rounds of one circuit in a season, the races in the order of the rounds. */
    static final class Circuit {
        final List<JSONArray> races;
        final boolean complete;

        Circuit(List<JSONArray> races, boolean complete) {
            this.races = races;
            this.complete = complete;
        }
    }

    interface Callback {
        void onLoaded(@Nullable Loaded loaded);
    }

    interface CircuitCallback {
        void onLoaded(@Nullable Circuit circuit);
    }

    /** One line of a protocol. */
    static final class Row {
        String driverId = "";
        String code = "";
        String name = "";
        String constructorId = "";
        String constructorName = "";
        String positionText = "";
        String status = "";
        String time = "";
        int position;
        int grid;
        int laps;
        int fastestLapRank;
        double fastestLap;
        double points;
    }

    private static final long TIMEOUT_MS = 4000L;
    private static final long KEEP_MS = 5 * 60 * 1000L;

    private static final Map<String, Loaded> CACHE = new HashMap<>();
    private static final Map<String, Long> STAMP = new HashMap<>();
    private static Handler main;

    private raceSessionFirebase() {
    }

    // ---------- one round ----------

    static void load(String season, String round, boolean sprint, Callback callback) {
        if (!seasonResultsRepository.supported(season) || !safe(season) || !safe(round)) {
            callback.onLoaded(null);
            return;
        }

        final String key = (sprint ? "sprint|" : "race|") + season + "|" + round;
        Loaded known = remembered(key);

        if (known != null) {
            callback.onLoaded(known);
            return;
        }

        final AtomicBoolean answered = new AtomicBoolean(false);
        final Runnable giveUp = () -> {
            if (answered.compareAndSet(false, true)) {
                callback.onLoaded(null);
            }
        };

        handler().postDelayed(giveUp, TIMEOUT_MS);

        FirebaseDatabase.getInstance().getReference()
                .child(sprint ? "sprintResults" : "raceResults")
                .child(season).child(round)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);

                        Loaded loaded = null;

                        try {
                            loaded = snapshot.exists() ? fromNode(snapshot.getValue()) : null;
                        } catch (RuntimeException error) {
                            loaded = null;
                        }

                        if (loaded != null) {
                            remember(key, loaded);
                        }

                        callback.onLoaded(loaded);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);
                        callback.onLoaded(null);
                    }
                });
    }

    // ---------- all rounds of a circuit (the results tabs only know the circuit) ----------

    static void loadForCircuit(String season, String circuitId, boolean sprint,
                               CircuitCallback callback) {
        if (!seasonResultsRepository.supported(season) || !safe(season) || !safe(circuitId)) {
            callback.onLoaded(null);
            return;
        }

        final AtomicBoolean answered = new AtomicBoolean(false);
        final Runnable giveUp = () -> {
            if (answered.compareAndSet(false, true)) {
                callback.onLoaded(null);
            }
        };

        handler().postDelayed(giveUp, TIMEOUT_MS);

        FirebaseDatabase.getInstance().getReference().child("schedule").child("season")
                .child(season)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);

                        List<Integer> rounds = new ArrayList<>();

                        for (DataSnapshot race : snapshot.getChildren()) {
                            Object id = race.child("Circuit").child("circuitId").getValue();
                            Object round = race.child("round").getValue();

                            if (id != null && circuitId.equals(String.valueOf(id)) && round != null) {
                                int number = seasonResultsRepository.integer(round);

                                if (number > 0) {
                                    rounds.add(number);
                                }
                            }
                        }

                        if (rounds.isEmpty()) {
                            callback.onLoaded(null);
                            return;
                        }

                        Collections.sort(rounds);
                        loadAll(season, rounds, 0, sprint, new ArrayList<JSONArray>(), true, callback);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);
                        callback.onLoaded(null);
                    }
                });
    }

    /** All or nothing: one round without usable data sends the whole circuit to Jolpica. */
    private static void loadAll(String season, List<Integer> rounds, int index, boolean sprint,
                                List<JSONArray> collected, boolean complete,
                                CircuitCallback callback) {
        if (index >= rounds.size()) {
            callback.onLoaded(new Circuit(collected, complete));
            return;
        }

        load(season, String.valueOf(rounds.get(index)), sprint, loaded -> {
            if (loaded == null) {
                callback.onLoaded(null);
                return;
            }

            collected.add(loaded.results);
            loadAll(season, rounds, index + 1, sprint, collected,
                    complete && loaded.complete, callback);
        });
    }

    // ---------- the node -> Jolpica shape (pure, no Firebase) ----------

    /** The record of one round: a Map with "results" (a Map by driver, or a List). */
    @Nullable
    static Loaded fromNode(@Nullable Object record) {
        if (!(record instanceof Map)) {
            return null;
        }

        Object results = ((Map<?, ?>) record).get("results");
        List<Row> rows = new ArrayList<>();

        if (results instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) results).entrySet()) {
                addRow(rows, String.valueOf(entry.getKey()), entry.getValue());
            }
        } else if (results instanceof List) {
            for (Object item : (List<?>) results) {
                addRow(rows, "", item);
            }
        }

        return build(rows);
    }

    private static void addRow(List<Row> rows, String key, Object value) {
        if (!(value instanceof Map)) {
            return;
        }

        Map<?, ?> map = (Map<?, ?>) value;
        Row row = new Row();
        row.driverId = seasonResultsRepository.text(map.get("driverId"));

        if (row.driverId.isEmpty()) {
            row.driverId = key;
        }

        row.code = seasonResultsRepository.text(map.get("driverCode"));
        row.name = seasonResultsRepository.text(map.get("driverName"));
        row.constructorId = seasonResultsRepository.text(map.get("constructorId"));
        row.constructorName = seasonResultsRepository.text(map.get("constructorName"));
        row.position = seasonResultsRepository.integer(map.get("position"));
        row.positionText = seasonResultsRepository.text(map.get("positionText"));

        if (row.positionText.isEmpty() && row.position > 0) {
            row.positionText = String.valueOf(row.position);
        }

        row.status = seasonResultsRepository.text(map.get("status"));
        row.time = seasonResultsRepository.text(map.get("time"));
        row.grid = seasonResultsRepository.integer(map.get("grid"));
        row.laps = seasonResultsRepository.integer(map.get("laps"));
        row.fastestLapRank = seasonResultsRepository.integer(map.get("fastestLapRank"));
        row.fastestLap = lapSeconds(map.get("fastestLapTime"));
        row.points = seasonResultsRepository.number(map.get("points"));
        rows.add(row);
    }

    /** Null when there are no rows or the JSON cannot be built. */
    @Nullable
    static Loaded build(@Nullable List<Row> rows) {
        if (rows == null || rows.isEmpty()) {
            return null;
        }

        List<Row> sorted = new ArrayList<>(rows);
        Collections.sort(sorted, (a, b) -> {
            int result = Integer.compare(order(a), order(b));
            return result != 0 ? result : a.driverId.compareTo(b.driverId);
        });

        int winnerLaps = winnerLaps(sorted);
        boolean gaps = false;

        try {
            JSONArray array = new JSONArray();

            for (int i = 0; i < sorted.size(); i++) {
                Row row = sorted.get(i);
                int classified = standingsCalculator.classifiedPosition(row.positionText, row.position);

                if (sessionTimeCheck.isGap(classified, row.status, !row.time.isEmpty())) {
                    gaps = true;
                }

                array.put(item(row, i, classified, winnerLaps));
            }

            return new Loaded(array, !gaps);
        } catch (JSONException error) {
            return null;
        }
    }

    /** "1:28.532" or 88.532 or "88.532" -> seconds; 0 when unreadable. */
    static double lapSeconds(Object value) {
        if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            return Double.isFinite(number) && number > 0 ? number : 0;
        }

        if (value == null) {
            return 0;
        }

        String text = String.valueOf(value).trim();
        int colon = text.indexOf(':');

        try {
            double seconds = colon < 0
                    ? Double.parseDouble(text)
                    : Double.parseDouble(text.substring(0, colon)) * 60
                    + Double.parseDouble(text.substring(colon + 1));

            return Double.isFinite(seconds) && seconds > 0 ? seconds : 0;
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    private static int order(Row row) {
        return row.position > 0 ? row.position : Integer.MAX_VALUE;
    }

    /** The laps of the winner; the most laps of anybody when nobody is classified first. */
    static int winnerLaps(List<Row> sorted) {
        int most = 0;

        for (Row row : sorted) {
            if (standingsCalculator.classifiedPosition(row.positionText, row.position) == 1) {
                return row.laps;
            }

            most = Math.max(most, row.laps);
        }

        return most;
    }

    private static JSONObject item(Row row, int index, int classified, int winnerLaps)
            throws JSONException {
        String family = jolpicaShape.familyName(row.name);
        String given = jolpicaShape.givenName(row.name);

        JSONObject driver = new JSONObject();
        driver.put("driverId", row.driverId);
        driver.put("code", row.code.isEmpty() ? shortCode(family) : row.code);
        driver.put("givenName", given.isEmpty() ? family : given);
        driver.put("familyName", family);

        // the key of constructors/ ("red_bull"), whether the protocol wrote "redbull" or "red_bull"
        String teamId = constructorColor.canonicalId(row.constructorId);

        JSONObject constructor = new JSONObject();
        constructor.put("constructorId", teamId);
        constructor.put("name", row.constructorName.isEmpty() ? teamId : row.constructorName);

        JSONObject item = new JSONObject();
        item.put("position", String.valueOf(row.position > 0 ? row.position : index + 1));
        item.put("positionText", row.positionText.isEmpty()
                ? String.valueOf(index + 1) : row.positionText);
        item.put("points", jolpicaShape.formatPoints(row.points));
        item.put("grid", String.valueOf(row.grid));
        item.put("laps", String.valueOf(row.laps));
        item.put("status", status(row, winnerLaps));
        item.put("Driver", driver);
        item.put("Constructor", constructor);

        // like Jolpica: a retirement and a lapped driver have no Time at all
        if (classified > 0 && !row.time.isEmpty() && !isLapped(row.status)) {
            item.put("Time", new JSONObject().put("time", displayTime(row.time, classified == 1)));
        }

        if (row.fastestLapRank > 0 && row.fastestLap > 0) {
            JSONObject lap = new JSONObject();
            lap.put("rank", String.valueOf(row.fastestLapRank));
            lap.put("Time", new JSONObject().put("time", lapTime(row.fastestLap)));
            item.put("FastestLap", lap);
        }

        return item;
    }

    private static boolean isLapped(String status) {
        return status != null && status.trim().equalsIgnoreCase("Lapped");
    }

    /** "Lapped" becomes "+1 Lap" / "+2 Laps", as Jolpica writes it. */
    static String status(Row row, int winnerLaps) {
        if (!isLapped(row.status)) {
            return row.status;
        }

        int behind = winnerLaps - row.laps;

        if (behind < 1) {
            return row.status;
        }

        return "+" + behind + (behind == 1 ? " Lap" : " Laps");
    }

    /**
     * The winner: "1:20:26.843". The others: "+2.366" or "+1:45.506". A ready text with a colon is
     * kept; a plain number of seconds is written as Jolpica writes it.
     */
    static String displayTime(String raw, boolean winner) {
        String text = raw.trim();
        boolean signed = text.startsWith("+");
        String body = signed ? text.substring(1).trim() : text;

        if (body.indexOf(':') >= 0) {
            return winner ? body : "+" + body;
        }

        double seconds;

        try {
            seconds = Double.parseDouble(body);
        } catch (NumberFormatException error) {
            return winner ? body : "+" + body;
        }

        if (!(seconds >= 0) || Double.isInfinite(seconds)) {
            return winner ? body : "+" + body;
        }

        String clock = clock(Math.round(seconds * 1000.0), winner);
        return winner ? clock : "+" + clock;
    }

    private static String clock(long millis, boolean winner) {
        long hours = millis / 3600000L;
        long minutes = (millis % 3600000L) / 60000L;
        long wholeSeconds = (millis % 60000L) / 1000L;
        long thousandths = millis % 1000L;

        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d.%03d", hours, minutes, wholeSeconds,
                    thousandths);
        }

        if (minutes > 0 || winner) {
            return String.format(Locale.US, "%d:%02d.%03d", minutes, wholeSeconds, thousandths);
        }

        return String.format(Locale.US, "%d.%03d", wholeSeconds, thousandths);
    }

    /** 114.21 s -> "1:54.210". */
    static String lapTime(double seconds) {
        long millis = Math.round(seconds * 1000.0);
        long minutes = millis / 60000L;
        long wholeSeconds = (millis % 60000L) / 1000L;
        long thousandths = millis % 1000L;
        return String.format(Locale.US, "%d:%02d.%03d", minutes, wholeSeconds, thousandths);
    }

    private static String shortCode(String family) {
        String upper = family.toUpperCase(Locale.ROOT);
        return upper.length() <= 3 ? upper : upper.substring(0, 3);
    }

    /** Only letters, digits, - and _ may become a Firebase path segment. */
    private static boolean safe(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            if (!Character.isLetterOrDigit(c) && c != '_' && c != '-') {
                return false;
            }
        }

        return true;
    }

    // ---------- cache ----------

    @Nullable
    private static synchronized Loaded remembered(String key) {
        Long at = STAMP.get(key);

        if (at == null || System.currentTimeMillis() - at > KEEP_MS) {
            CACHE.remove(key);
            STAMP.remove(key);
            return null;
        }

        return CACHE.get(key);
    }

    private static synchronized void remember(String key, Loaded loaded) {
        CACHE.put(key, loaded);
        STAMP.put(key, System.currentTimeMillis());
    }

    /** Forget everything, so the next load reads the database again (pull to refresh). */
    static synchronized void invalidate() {
        CACHE.clear();
        STAMP.clear();
    }

    private static synchronized Handler handler() {
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }

        return main;
    }
}
