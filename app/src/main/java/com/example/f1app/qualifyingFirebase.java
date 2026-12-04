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
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Qualifying from our own database: qualifying/{season}/{round}. The answer has the same shape
 * as the Jolpica QualifyingResults list, so every screen reads it the same way.
 *
 * The node is used only when it can be trusted: it has results and either at least one real
 * time or manualOverride=true. Otherwise (no node, only empty times, no network, 4 s timeout)
 * the answer is null and the caller asks Jolpica.
 *
 * The times are read from the keys Q1, Q2, Q3; a node written with q1, q2, q3 is read the same.
 */
final class qualifyingFirebase {

    interface Callback {
        void onLoaded(@Nullable JSONArray results);
    }

    interface CircuitCallback {
        void onLoaded(@Nullable List<JSONArray> races);
    }

    /** One line of qualifying/{season}/{round}/results. */
    static final class Row {
        String driverId = "";
        String code = "";
        String name = "";
        String constructorId = "";
        String constructorName = "";
        String position = "";
        String q1 = "";
        String q2 = "";
        String q3 = "";
    }

    private static final long TIMEOUT_MS = 4000L;
    private static final long KEEP_MS = 5 * 60 * 1000L;

    private static final Map<String, JSONArray> CACHE = new HashMap<>();
    private static final Map<String, Long> STAMP = new HashMap<>();
    private static Handler main;

    private qualifyingFirebase() {
    }

    // ---------- one round ----------

    static void load(String season, String round, Callback callback) {
        if (!safe(season) || !safe(round)) {
            callback.onLoaded(null);
            return;
        }

        final String key = season + "|" + round;
        JSONArray known = remembered(key);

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

        FirebaseDatabase.getInstance().getReference().child("qualifying")
                .child(season).child(round)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);

                        JSONArray results = parse(snapshot);

                        if (results != null) {
                            remember(key, results);
                        }

                        callback.onLoaded(results);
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

    // ---------- all rounds of a circuit (the qualifying tab only knows the circuit) ----------

    static void loadForCircuit(String season, String circuitId, CircuitCallback callback) {
        if (!safe(season) || !safe(circuitId)) {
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

                            if (id != null && circuitId.equals(String.valueOf(id))
                                    && round != null) {
                                int number = positionNumber(text(round));

                                if (number != Integer.MAX_VALUE) {
                                    rounds.add(number);
                                }
                            }
                        }

                        if (rounds.isEmpty()) {
                            callback.onLoaded(null);
                            return;
                        }

                        Collections.sort(rounds);
                        loadAll(season, rounds, 0, new ArrayList<>(), callback);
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
    private static void loadAll(String season, List<Integer> rounds, int index,
                                List<JSONArray> collected, CircuitCallback callback) {
        if (index >= rounds.size()) {
            callback.onLoaded(collected);
            return;
        }

        load(season, String.valueOf(rounds.get(index)), results -> {
            if (results == null) {
                callback.onLoaded(null);
                return;
            }

            collected.add(results);
            loadAll(season, rounds, index + 1, collected, callback);
        });
    }

    // ---------- the node -> Jolpica shape ----------

    @Nullable
    private static JSONArray parse(DataSnapshot node) {
        try {
            if (node == null || !node.exists()) {
                return null;
            }

            List<Row> rows = new ArrayList<>();

            for (DataSnapshot item : node.child("results").getChildren()) {
                Row row = new Row();
                row.driverId = text(item.child("driverId").getValue());
                row.code = text(item.child("driverCode").getValue());
                row.name = text(item.child("driverName").getValue());
                row.constructorId = text(item.child("constructorId").getValue());
                row.constructorName = text(item.child("constructorName").getValue());
                row.position = text(item.child("position").getValue());
                row.q1 = pick(item.child("Q1").getValue(), item.child("q1").getValue());
                row.q2 = pick(item.child("Q2").getValue(), item.child("q2").getValue());
                row.q3 = pick(item.child("Q3").getValue(), item.child("q3").getValue());
                rows.add(row);
            }

            Object flag = node.child("manualOverride").getValue();
            boolean manual = Boolean.TRUE.equals(flag) || "true".equals(text(flag));

            return build(rows, manual);
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** The value of the key written as Q1; when it is empty, the one written as q1. */
    static String pick(@Nullable Object preferred, @Nullable Object fallback) {
        String first = text(preferred);

        return first.isEmpty() ? text(fallback) : first;
    }

    /** True when the node can be shown instead of asking Jolpica. */
    static boolean usable(List<Row> rows, boolean manualOverride) {
        if (rows == null || rows.isEmpty()) {
            return false;
        }

        if (manualOverride) {
            return true;
        }

        for (Row row : rows) {
            if (isTime(row.q1) || isTime(row.q2) || isTime(row.q3)) {
                return true;
            }
        }

        return false;
    }

    @Nullable
    static JSONArray build(List<Row> rows, boolean manualOverride) {
        if (!usable(rows, manualOverride)) {
            return null;
        }

        List<Row> sorted = new ArrayList<>(rows);
        Collections.sort(sorted, (a, b) ->
                Integer.compare(positionNumber(a.position), positionNumber(b.position)));

        try {
            JSONArray array = new JSONArray();

            for (int i = 0; i < sorted.size(); i++) {
                Row row = sorted.get(i);
                String family = familyName(row.name);

                JSONObject driver = new JSONObject();
                driver.put("driverId", row.driverId);
                driver.put("code", row.code.isEmpty() ? shortCode(family) : row.code);
                driver.put("familyName", family);

                JSONObject constructor = new JSONObject();
                constructor.put("constructorId", row.constructorId);
                constructor.put("name", row.constructorName.isEmpty()
                        ? row.constructorId : row.constructorName);

                JSONObject item = new JSONObject();
                item.put("position", row.position.isEmpty()
                        ? String.valueOf(i + 1) : row.position);
                item.put("Driver", driver);
                item.put("Constructor", constructor);

                // like Jolpica: a segment the driver did not reach has no key at all
                if (isTime(row.q1)) item.put("Q1", row.q1);
                if (isTime(row.q2)) item.put("Q2", row.q2);
                if (isTime(row.q3)) item.put("Q3", row.q3);

                array.put(item);
            }

            return array;
        } catch (JSONException error) {
            return null;
        }
    }

    // ---------- small pure helpers ----------

    static boolean isTime(String value) {
        if (value == null) {
            return false;
        }

        String trimmed = value.trim();

        return !trimmed.isEmpty() && !"--".equals(trimmed) && !"-".equals(trimmed)
                && !"null".equalsIgnoreCase(trimmed);
    }

    /** "Andrea Kimi Antonelli" -> "Antonelli". */
    static String familyName(String fullName) {
        if (fullName == null) {
            return "";
        }

        String trimmed = fullName.trim();
        int space = trimmed.lastIndexOf(' ');

        return space < 0 ? trimmed : trimmed.substring(space + 1);
    }

    static int positionNumber(String position) {
        try {
            return Integer.parseInt(position.trim());
        } catch (RuntimeException error) {
            return Integer.MAX_VALUE;
        }
    }

    private static String shortCode(String family) {
        return family.length() <= 3 ? family.toUpperCase() : family.substring(0, 3).toUpperCase();
    }

    private static String text(Object value) {
        if (value == null) {
            return "";
        }

        if (value instanceof Double || value instanceof Float) {
            double number = ((Number) value).doubleValue();

            if (number == Math.rint(number)) {
                return String.valueOf((long) number);
            }
        }

        return String.valueOf(value).trim();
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

    private static synchronized JSONArray remembered(String key) {
        Long at = STAMP.get(key);

        if (at == null || System.currentTimeMillis() - at > KEEP_MS) {
            CACHE.remove(key);
            STAMP.remove(key);
            return null;
        }

        return CACHE.get(key);
    }

    private static synchronized void remember(String key, JSONArray results) {
        CACHE.put(key, results);
        STAMP.put(key, System.currentTimeMillis());
    }

    private static synchronized Handler handler() {
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }

        return main;
    }
}
