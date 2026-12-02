package com.example.f1app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.android.volley.Request;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONException;

import java.util.Calendar;
import java.util.List;

/**
 * The red championship button on the home screen. Its text follows the same
 * calculation as the championship screen: contenders, a fight for a place, or the results.
 */
final class wdcMainButton {

    private static final String PREFS = "wdc_main_button";
    private static final String BUTTON_ID = "winnersWDC";
    private static final long MIN_INTERVAL_MS = 10 * 60 * 1000L;

    private static long lastRefresh = 0;

    private wdcMainButton() {
    }

    /** Called when the home screen is shown. */
    static void refresh(Activity activity) {
        int id = activity.getResources()
                .getIdentifier(BUTTON_ID, "id", activity.getPackageName());

        if (id == 0) {
            return;
        }

        View view = activity.findViewById(id);

        if (!(view instanceof TextView)) {
            return;
        }

        TextView button = (TextView) view;
        Context app = activity.getApplicationContext();
        String cached = cachedLabel(activity, currentYear());

        if (cached != null) {
            button.setText(cached);
        }

        long now = System.currentTimeMillis();

        if (now - lastRefresh < MIN_INTERVAL_MS) {
            return;
        }

        lastRefresh = now;
        loadStatus(activity, button, app);
    }

    /** The label the championship screen or this button computed last, or null. */
    static String cachedLabel(Context context, String season) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        if (!season.equals(prefs.getString("season", null))) {
            return null;
        }

        return wdcContention.label(
                context, prefs.getInt("kind", 0), prefs.getInt("place", 0));
    }

    static void remember(Context context, String season, wdcContention.Result result) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("season", season)
                .putInt("kind", result.kind())
                .putInt("place", result.openPlace)
                .apply();
    }

    private static String currentYear() {
        return String.valueOf(Calendar.getInstance().get(Calendar.YEAR));
    }

    private static void loadStatus(Activity activity, TextView button, Context app) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();

        root.child("status").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Object raw = snapshot.child("season").getValue();
                String season = raw == null ? currentYear() : String.valueOf(raw).trim();

                if (!season.matches("\\d{4}")) {
                    season = currentYear();
                }

                Integer round = snapshot.child("last_update/last_round")
                        .getValue(Integer.class);
                String lastRace = snapshot.child("last_update/last_race")
                        .getValue(String.class);

                boolean sameSeason = round != null
                        && lastRace != null
                        && lastRace.startsWith(season);

                loadSchedule(activity, button, app, root, season, sameSeason ? round : 0);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // the button keeps its text
            }
        });
    }

    private static void loadSchedule(Activity activity, TextView button, Context app,
                                     DatabaseReference root, String season, int lastRound) {

        root.child("schedule/season/" + season)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        int maxPoints = wdcStandings.remaining(snapshot, lastRound).points();

                        loadStandings(activity, button, app, season, maxPoints);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        // the button keeps its text
                    }
                });
    }

    private static void loadStandings(Activity activity, TextView button, Context app,
                                      String season, int maxPoints) {

        String url = "https://api.jolpi.ca/ergast/f1/" + season + "/driverstandings/?format=json";

        apiQueue.get().add(new cachedJsonRequest(
                Request.Method.GET,
                url,
                null,
                response -> {
                    try {
                        List<driversWDCPointsList> standings =
                                wdcStandings.parse(response, season, maxPoints);

                        if (standings.isEmpty()) {
                            return;
                        }

                        wdcContention.Result result =
                                wdcContention.analyze(app, standings, maxPoints);

                        remember(app, season, result);

                        if (!activity.isFinishing() && !activity.isDestroyed()) {
                            button.setText(result.label(activity));
                        }
                    } catch (JSONException | NumberFormatException ignored) {
                        // the button keeps its text
                    }
                },
                error -> {
                    // the button keeps its text
                }));
    }
}
