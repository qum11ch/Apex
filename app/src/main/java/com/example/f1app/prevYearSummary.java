package com.example.f1app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicBoolean;

/** Last year's winner and pole at one circuit: the pole from Firebase, both kept forever. */
final class prevYearSummary {

    static final class Summary {
        String winnerDriver = "";
        String winnerTeam = "";
        String poleDriver = "";
        String poleTeam = "";
        String poleTime = "";
        int laps;

        boolean hasWinner() {
            return !winnerDriver.isEmpty();
        }

        /** A pole without a time is not final: it is shown, but never remembered. */
        boolean hasPole() {
            return !poleDriver.isEmpty() && !poleTime.isEmpty();
        }

        boolean isComplete() {
            return hasWinner() && hasPole();
        }
    }

    interface PoleCallback {
        void onPole(@Nullable Summary pole); // null: ask Jolpica
    }

    private static final String PREFS = "prev_year_summary";
    private static final long TIMEOUT_MS = 4000L;
    private static Handler main;

    private prevYearSummary() {
    }

    static String key(int previous, String circuitId) {
        return "prev_year_summary_" + previous + "_" + circuitId;
    }

    // ---------- the forever cache ----------

    @Nullable
    static Summary cached(Context context, int previous, String circuitId) {
        String key = key(previous, circuitId);
        SharedPreferences prefs = prefs(context);
        String raw = prefs.getString(key, null);

        if (raw == null) {
            return null;
        }

        try {
            JSONObject json = new JSONObject(raw);
            Summary summary = new Summary();
            summary.winnerDriver = json.optString("winnerDriver", "");
            summary.winnerTeam = json.optString("winnerTeam", "");
            summary.poleDriver = json.optString("poleDriver", "");
            summary.poleTeam = json.optString("poleTeam", "");
            summary.poleTime = json.optString("poleTime", "");
            summary.laps = json.optInt("laps");

            if (summary.isComplete()) {
                return summary;
            }
        } catch (JSONException ignored) {
            // a broken entry is dropped below
        }

        prefs.edit().remove(key).apply();
        return null;
    }

    static void store(Context context, int previous, String circuitId, Summary summary) {
        if (!summary.isComplete()) {
            return;
        }

        try {
            JSONObject json = new JSONObject();
            json.put("winnerDriver", summary.winnerDriver);
            json.put("winnerTeam", summary.winnerTeam);
            json.put("poleDriver", summary.poleDriver);
            json.put("poleTeam", summary.poleTeam);
            json.put("poleTime", summary.poleTime);
            json.put("laps", summary.laps);

            prefs(context).edit().putString(key(previous, circuitId), json.toString()).apply();
        } catch (JSONException ignored) {
            // nothing is remembered, the next visit asks again
        }
    }

    // ---------- the pole from Firebase: qualifying/{season}, matched by circuitId ----------

    static void loadPole(String season, String circuitId, PoleCallback callback) {
        if (!safe(season) || !safe(circuitId)) {
            callback.onPole(null);
            return;
        }

        final AtomicBoolean answered = new AtomicBoolean(false);
        final Runnable giveUp = () -> {
            if (answered.compareAndSet(false, true)) {
                callback.onPole(null);
            }
        };

        handler().postDelayed(giveUp, TIMEOUT_MS);

        FirebaseDatabase.getInstance().getReference().child("qualifying").child(season)
                .orderByChild("circuitId").equalTo(circuitId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);
                        callback.onPole(poleOf(snapshot));
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);
                        callback.onPole(null);
                    }
                });
    }

    @Nullable
    private static Summary poleOf(DataSnapshot rounds) {
        try {
            for (DataSnapshot round : rounds.getChildren()) {
                for (DataSnapshot row : round.child("results").getChildren()) {
                    if (!"1".equals(text(row.child("position").getValue()))) {
                        continue;
                    }

                    String driver = familyName(text(row.child("driverName").getValue()));
                    String time = bestTime(
                            text(row.child("Q1").getValue()),
                            text(row.child("Q2").getValue()),
                            text(row.child("Q3").getValue()));

                    // no time in the node: Jolpica is asked instead
                    if (driver.isEmpty() || time.isEmpty()) {
                        continue;
                    }

                    Summary pole = new Summary();
                    pole.poleDriver = driver;
                    pole.poleTeam = text(row.child("constructorName").getValue());
                    pole.poleTime = time;
                    return pole;
                }
            }
        } catch (RuntimeException ignored) {
            // falls back to Jolpica
        }

        return null;
    }

    // ---------- small pure helpers ----------

    /** Q3, else Q2, else Q1; placeholders are not times. */
    static String bestTime(String q1, String q2, String q3) {
        if (isTime(q3)) return q3.trim();
        if (isTime(q2)) return q2.trim();
        if (isTime(q1)) return q1.trim();
        return "";
    }

    static boolean isTime(String value) {
        if (value == null) {
            return false;
        }

        String text = value.trim();

        return !text.isEmpty() && !"--".equals(text) && !"-".equals(text)
                && !"null".equalsIgnoreCase(text);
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

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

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

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static synchronized Handler handler() {
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }

        return main;
    }
}