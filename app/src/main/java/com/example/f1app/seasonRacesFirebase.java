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
 * Every race of one season from our own database, read once: raceResults/{season}.
 *
 * The answer has the shape of the Jolpica Races list: one object per round with "round" (a
 * string), "raceName" and "Results" (the list that raceSessionFirebase builds for one round),
 * in the order of the rounds. The widgets filter it for one driver or one team and read it the
 * way they read a Jolpica answer.
 *
 * A round without rows is left out. The answer is null for a season before
 * seasonResultsRepository.FIRST_SEASON, a missing node, no rows at all, no network or after 8 s:
 * the caller then asks Jolpica.
 *
 * The sprints of a season have their own twin: seasonSprintsFirebase.
 */
final class seasonRacesFirebase {

    interface Callback {
        void onLoaded(@Nullable JSONArray races);
    }

    private static final long TIMEOUT_MS = 8000L;
    private static final long KEEP_MS = 5 * 60 * 1000L;

    private static final Map<String, JSONArray> CACHE = new HashMap<>();
    private static final Map<String, Long> STAMP = new HashMap<>();
    private static Handler main;

    private seasonRacesFirebase() {
    }

    static void load(String season, Callback callback) {
        if (!seasonResultsRepository.supported(season)) {
            callback.onLoaded(null);
            return;
        }

        JSONArray known = remembered(season);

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

        FirebaseDatabase.getInstance().getReference().child("raceResults").child(season)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);

                        JSONArray races = null;

                        try {
                            races = snapshot.exists() ? fromNode(snapshot.getValue()) : null;
                        } catch (RuntimeException error) {
                            races = null;
                        }

                        if (races != null) {
                            remember(season, races);
                        }

                        callback.onLoaded(races);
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

    /**
     * The node of one season. Firebase hands the keys 1..n back as a List (with an empty first
     * place) when most of them are filled, otherwise as a Map: both are read the same way.
     * Null when no round has rows.
     */
    @Nullable
    static JSONArray fromNode(@Nullable Object node) {
        List<JSONObject> races = new ArrayList<>();

        try {
            if (node instanceof Map) {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) node).entrySet()) {
                    addRace(races, seasonResultsRepository.integer(entry.getKey()), entry.getValue());
                }
            } else if (node instanceof List) {
                List<?> list = (List<?>) node;

                for (int i = 0; i < list.size(); i++) {
                    addRace(races, i, list.get(i));
                }
            }
        } catch (JSONException error) {
            return null;
        }

        if (races.isEmpty()) {
            return null;
        }

        Collections.sort(races, (a, b) -> Integer.compare(a.optInt("round"), b.optInt("round")));

        JSONArray array = new JSONArray();

        for (JSONObject race : races) {
            array.put(race);
        }

        return array;
    }

    private static void addRace(List<JSONObject> races, int round, @Nullable Object record)
            throws JSONException {
        if (round <= 0 || !(record instanceof Map)) {
            return;
        }

        raceSessionFirebase.Loaded loaded = raceSessionFirebase.fromNode(record);

        if (loaded == null || loaded.results.length() == 0) {
            return;
        }

        JSONObject race = new JSONObject();
        race.put("round", String.valueOf(round));
        race.put("raceName", seasonResultsRepository.text(((Map<?, ?>) record).get("raceName")));
        race.put("Results", loaded.results);
        races.add(race);
    }

    // ---------- cache ----------

    @Nullable
    private static synchronized JSONArray remembered(String season) {
        Long at = STAMP.get(season);

        if (at == null || System.currentTimeMillis() - at > KEEP_MS) {
            CACHE.remove(season);
            STAMP.remove(season);
            return null;
        }

        return CACHE.get(season);
    }

    private static synchronized void remember(String season, JSONArray races) {
        CACHE.put(season, races);
        STAMP.put(season, System.currentTimeMillis());
    }

    /** Forget everything (races and sprints), so the next load reads the database again. */
    static synchronized void invalidate() {
        CACHE.clear();
        STAMP.clear();
        seasonSprintsFirebase.invalidate();
    }

    private static synchronized Handler handler() {
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }

        return main;
    }
}
