package com.example.f1app;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The weather of a finished weekend does not change, so it is asked from the weather services
 * once and kept in Firebase for everybody: weatherCache/{season}/{race}/{language}.
 * The texts are stored in the language of the user who saved them, hence the language node.
 */
final class weatherCache {

    private static final String ROOT = "weatherCache";
    private static final String RACE_KEY = "race_event";

    private weatherCache() {
    }

    /**
     * Reads the saved weather; when there is none, loads it with weekendWeather and, if the
     * weekend is over and the data is complete, saves it. The callback gets the same data
     * either way.
     */
    static void load(Context context, String season, String raceName, boolean weekendOver,
                     weekendWeather.Callback callback) {

        final Context app = context.getApplicationContext();
        final DatabaseReference ref = reference(season, raceName);

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Map<String, sessionWeather> cached = read(app, snapshot);
                String note = snapshot.child("note").getValue(String.class);

                if (cached != null && note != null && !note.isEmpty()) {
                    callback.onLoaded(cached, note);
                    return;
                }

                fetch(app, ref, season, raceName, weekendOver, callback);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.w("weatherCache", "read failed: " + error.getMessage());
                // the base is not available: ask the services, do not try to save
                fetch(app, ref, season, raceName, false, callback);
            }
        });
    }

    static void load(Context context, String season, String raceName,
                     weekendWeather.Callback callback) {
        final Context app = context.getApplicationContext();

        FirebaseDatabase.getInstance().getReference()
                .child("schedule").child("season").child(season).child(raceName).child("raceDate")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        boolean over = false;
                        String date = snapshot.getValue(String.class);

                        try {
                            over = date != null && LocalDate.now().isAfter(
                                    LocalDate.parse(date, DateTimeFormatter.ofPattern("yyyy-M-d"))
                                            .plusDays(1));
                        } catch (RuntimeException ignored) {
                            // not over: nothing is saved
                        }

                        load(app, season, raceName, over, callback);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        load(app, season, raceName, false, callback);
                    }
                });
    }

    private static void fetch(Context app, DatabaseReference ref, String season, String raceName,
                              boolean save, weekendWeather.Callback callback) {

        weekendWeather.load(app, season, raceName, (byKey, note) -> {
            callback.onLoaded(byKey, note);

            if (save) {
                write(app, ref, byKey, note);
            }
        });
    }

    private static DatabaseReference reference(String season, String raceName) {
        return FirebaseDatabase.getInstance().getReference(ROOT)
                .child(season)
                .child(raceName.replaceAll("[^A-Za-z0-9]", ""))
                .child(Locale.getDefault().getLanguage());
    }

    // ---------- write ----------

    private static void write(Context app, DatabaseReference ref,
                              Map<String, sessionWeather> byKey, String note) {

        // never save an empty or partial weekend: the next visit would show it forever
        if (byKey == null || byKey.isEmpty() || note == null || note.isEmpty()
                || !byKey.containsKey(RACE_KEY)) {
            return;
        }

        Map<String, Object> sessions = new HashMap<>();

        for (Map.Entry<String, sessionWeather> entry : byKey.entrySet()) {
            Map<String, Object> encoded = encode(app, entry.getValue());

            if (encoded != null) {
                sessions.put(entry.getKey(), encoded);
            }
        }

        if (!sessions.containsKey(RACE_KEY)) {
            return;
        }

        Map<String, Object> node = new HashMap<>();
        node.put("note", note);
        node.put("savedAt", ServerValue.TIMESTAMP);
        node.put("sessions", sessions);

        ref.setValue(node).addOnFailureListener(error ->
                Log.w("weatherCache", "save failed: " + error.getMessage()));
    }

    /** The icon is stored by the name of the drawable: the numeric id changes between builds. */
    private static Map<String, Object> encode(Context app, sessionWeather w) {
        if (w == null || w.temp == null) {
            return null;
        }

        String icon;

        try {
            icon = app.getResources().getResourceEntryName(w.icon);
        } catch (RuntimeException error) {
            return null;
        }

        Map<String, Object> m = new HashMap<>();
        m.put("icon", icon);
        m.put("iconRain", w.iconRain);
        m.put("temp", w.temp);
        m.put("rain", w.rain == null ? "" : w.rain);
        m.put("wind", w.wind == null ? "" : w.wind);
        m.put("wet", w.wet);
        m.put("measured", w.measured);
        m.put("windFull", w.windFull == null ? "" : w.windFull);
        m.put("trackState", w.trackState == null ? "" : w.trackState);
        m.put("condition", w.condition == null ? "" : w.condition);

        // Firebase refuses NaN: an unknown number is simply not stored
        putFinite(m, "air", w.air);
        putFinite(m, "track", w.track);
        putFinite(m, "humidity", w.humidity);
        return m;
    }

    private static void putFinite(Map<String, Object> m, String key, double value) {
        if (!Double.isNaN(value) && !Double.isInfinite(value)) {
            m.put(key, value);
        }
    }

    // ---------- read ----------

    /** Null when nothing usable is saved: no race session or an icon this build does not know. */
    private static Map<String, sessionWeather> read(Context app, DataSnapshot snapshot) {
        DataSnapshot sessions = snapshot.child("sessions");

        if (!sessions.hasChild(RACE_KEY)) {
            return null;
        }

        Map<String, sessionWeather> result = new HashMap<>();

        for (DataSnapshot s : sessions.getChildren()) {
            sessionWeather w = decode(app, s);

            if (w == null || s.getKey() == null) {
                return null;
            }

            result.put(s.getKey(), w);
        }

        return result.isEmpty() ? null : result;
    }

    private static sessionWeather decode(Context app, DataSnapshot s) {
        String iconName = s.child("icon").getValue(String.class);
        String temp = s.child("temp").getValue(String.class);

        if (iconName == null || temp == null) {
            return null;
        }

        int icon = app.getResources().getIdentifier(iconName, "drawable", app.getPackageName());

        if (icon == 0) {
            return null;
        }

        String wind = text(s, "wind");
        String windFull = text(s, "windFull");

        sessionWeather w = new sessionWeather(
                icon,
                flag(s, "iconRain"),
                temp,
                text(s, "rain"),
                wind,
                flag(s, "wet"),
                flag(s, "measured"),
                number(s, "air"),
                number(s, "track"),
                number(s, "humidity"),
                windFull.isEmpty() ? wind : windFull,
                text(s, "trackState"));

        w.condition = text(s, "condition");
        return w;
    }

    private static String text(DataSnapshot s, String key) {
        String value = s.child(key).getValue(String.class);
        return value == null ? "" : value;
    }

    private static boolean flag(DataSnapshot s, String key) {
        return Boolean.TRUE.equals(s.child(key).getValue(Boolean.class));
    }

    private static double number(DataSnapshot s, String key) {
        Double value = s.child(key).getValue(Double.class);
        return value == null ? Double.NaN : value;
    }
}
