package com.example.f1app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.Request;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONException;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * The red championship button on the home screen (R.id.winnersWDS). Its text follows the
 * same calculation as the championship screen (wdcContention.Result.label): contenders,
 * a fight for a place, or the results.
 */
final class wdcMainButton {

    private static final String PREFS = "wdc_main_button";
    private static final long RESUME_INTERVAL_MS = 10 * 60 * 1000L;
    private static final long RELOAD_GAP_MS = 3 * 1000L;

    private static long lastRefresh = 0;
    private static WeakReference<Activity> observed = new WeakReference<>(null);

    private wdcMainButton() {
    }

    /** Called when the home screen is shown. */
    static void refresh(Activity activity) {
        View view = activity.findViewById(R.id.winnersWDS);

        if (!(view instanceof TextView)) {
            return;
        }

        TextView button = (TextView) view;
        String cached = cachedLabel(activity, null);

        if (cached != null) {
            button.setText(cached);
        }

        observeStandings(activity, button);

        long now = System.currentTimeMillis();

        if (now - lastRefresh < RESUME_INTERVAL_MS) {
            return;
        }

        lastRefresh = now;
        loadStatus(activity, button);
    }

    /** The home screen reloads the standings (start, pull to refresh): the button follows. */
    private static void observeStandings(Activity activity, TextView button) {
        RecyclerView drivers = activity.findViewById(R.id.recyclerView_drivers);

        if (drivers == null || drivers.getAdapter() == null || observed.get() == activity) {
            return;
        }

        observed = new WeakReference<>(activity);

        drivers.getAdapter().registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            private void reload() {
                long now = System.currentTimeMillis();

                if (now - lastRefresh < RELOAD_GAP_MS
                        || activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }

                lastRefresh = now;
                loadStatus(activity, button);
            }

            @Override
            public void onChanged() {
                reload();
            }

            @Override
            public void onItemRangeInserted(int positionStart, int itemCount) {
                reload();
            }

            @Override
            public void onItemRangeChanged(int positionStart, int itemCount) {
                reload();
            }
        });
    }

    /** The label computed last, or null. A null season accepts any remembered one. */
    static String cachedLabel(Context context, String season) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String saved = prefs.getString("season", null);

        if (saved == null || (season != null && !season.equals(saved))) {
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

    private static void loadStatus(Activity activity, TextView button) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();

        root.child("status").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String fromStatus = snapshot.child("season").getValue(String.class);

                if (fromStatus == null || fromStatus.trim().isEmpty()) {
                    return;
                }

                final Integer round = snapshot.child("last_update/last_round")
                        .getValue(Integer.class);
                final String lastRace = snapshot.child("last_update/last_race")
                        .getValue(String.class);

                // the same season as on the home screen
                seasonResolver.resolve(fromStatus, resolved -> {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }

                    boolean sameSeason = round != null
                            && lastRace != null
                            && lastRace.startsWith(resolved);

                    loadSchedule(activity, button, root, resolved, sameSeason ? round : 0);
                });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // the button keeps its text
            }
        });
    }

    private static void loadSchedule(Activity activity, TextView button,
                                     DatabaseReference root, String season, int lastRound) {

        root.child("schedule/season/" + season)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        int maxPoints = wdcStandings.remaining(snapshot, lastRound).points();

                        loadStandings(activity, button, season, maxPoints);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        // the button keeps its text
                    }
                });
    }

    private static void loadStandings(Activity activity, TextView button,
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

                        Context app = activity.getApplicationContext();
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
