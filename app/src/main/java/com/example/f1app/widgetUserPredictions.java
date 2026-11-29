package com.example.f1app;

import static com.example.f1app.userPredictionAdapter.formatPoints;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** The widget of the prediction game: the points, the accuracy, the rank and the open predictions. */
final class widgetUserPredictions {
    static final String ACTION_TICK = "com.example.f1app.WIDGET_PREDICTIONS_TICK";

    private static final String PREFS = "widget_user_predictions";
    private static final String KEY = "state";
    private static final int[] WIDTHS = {180, 240, 360};
    private static final int[] HEIGHTS = {140, 190, 230};

    private static final int[] CARDS = {R.id.wp_card1, R.id.wp_card2, R.id.wp_card3,
            R.id.wp_card4, R.id.wp_card5};
    private static final int[] VALUES = {R.id.wp_v1, R.id.wp_v2, R.id.wp_v3,
            R.id.wp_v4, R.id.wp_v5};
    private static final int[] CAPTIONS = {R.id.wp_c1, R.id.wp_c2, R.id.wp_c3,
            R.id.wp_c4, R.id.wp_c5};

    private static int generation;

    private widgetUserPredictions() {
    }

    static boolean exists(Context context) {
        return ids(context).length > 0;
    }

    private static int[] ids(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
                new ComponentName(context, userPredictionsWidgetProvider.class));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String uid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? "" : user.getUid();
    }

    static void clearStored(Context context) {
        prefs(context).edit().clear().apply();
        cancelTick(context);
    }

    /** Quick: reads only what this widget needs. */
    static void refreshNow(Context context) {
        Context app = context.getApplicationContext();

        if (exists(app)) {
            refresh(app, () -> { });
        }
    }

    /** After a change: at once, and once more when the server has counted the answer. */
    static void requestRefresh(Context context) {
        Context app = context.getApplicationContext();

        if (!exists(app)) {
            return;
        }

        refresh(app, () -> { });
        widgetRefreshWorker.runFreshLater(app, 10);
    }

    // ---------- loading ----------

    static void refresh(Context context, Runnable done) {
        Context app = context.getApplicationContext();

        if (!exists(app)) {
            done.run();
            return;
        }

        String owner = uid();

        if (owner.isEmpty()) {
            prefs(app).edit().remove(KEY).apply();
            updateAll(app);
            done.run();
            return;
        }

        final int mine = ++generation;
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();

        root.child("status").child("predictions_season")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String season = snapshot.getValue(String.class);

                        if (season == null || !season.matches("\\d{4}")) {
                            season = String.valueOf(java.time.LocalDate.now().getYear());
                        }

                        load(app, root, owner, season, mine, done);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        load(app, root, owner,
                                String.valueOf(java.time.LocalDate.now().getYear()), mine, done);
                    }
                });
    }

    private static void load(Context app, DatabaseReference root, String owner, String season,
                             int mine, Runnable done) {
        final JSONObject data = new JSONObject();
        final boolean[] failed = {false};
        final long[] statsCount = {0};
        final Set<String> answered = new HashSet<>();
        final Map<String, Long> open = new HashMap<>();
        final long now = System.currentTimeMillis();
        final AtomicInteger left = new AtomicInteger(5);

        Runnable join = () -> {
            if (left.decrementAndGet() > 0) {
                return;
            }

            if (mine != generation || !owner.equals(uid())) {
                done.run();
                return;
            }

            // the deadlines of the open predictions that still wait for an answer
            List<Long> waiting = new ArrayList<>();

            for (Map.Entry<String, Long> entry : open.entrySet()) {
                if (!answered.contains(entry.getKey())) {
                    waiting.add(entry.getValue());
                }
            }

            Collections.sort(waiting);

            // the answers are the truth for the count: the statistics are counted by the server later
            long total = Math.max(statsCount[0], answered.size());

            try {
                JSONArray deadlines = new JSONArray();

                for (long deadline : waiting) {
                    deadlines.put(deadline);
                }

                data.put("deadlines", deadlines);
                data.put("count", total);
                data.put("any", total > 0);
            } catch (JSONException error) {
                failed[0] = true;
            }

            JSONObject previous = read(app);
            boolean keepOld = failed[0] && previous != null
                    && owner.equals(previous.optString("uid"))
                    && "ready".equals(previous.optString("status"));

            if (!keepOld) {
                save(app, owner, season, failed[0] ? "error"
                        : data.optBoolean("any") ? "ready" : "empty", data);
            }

            updateAll(app);
            done.run();
        };

        root.child("userPredictionStats").child(owner)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        userPredictionStats stats = snapshot.getValue(userPredictionStats.class);

                        try {
                            data.put("points", stats == null ? "0"
                                    : formatPoints(stats.getTotalPoints()));
                            data.put("correct", stats == null ? 0 : zero(stats.getCorrectPredictions()));
                            data.put("incorrect", stats == null ? 0 : zero(stats.getIncorrectPredictions()));
                            statsCount[0] = stats == null ? 0 : zero(stats.getPredictionsCount());
                        } catch (JSONException error) {
                            failed[0] = true;
                        }

                        join.run();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        failed[0] = true;
                        join.run();
                    }
                });

        readRank(root.child("leaderboard").child(season).child(owner).child("rank"),
                data, "seasonRank", join);
        readRank(root.child("leaderboard").child("global").child(owner).child("rank"),
                data, "globalRank", join);

        root.child("userPredictionAnswers").child(owner)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        for (DataSnapshot child : snapshot.getChildren()) {
                            answered.add(child.getKey());
                        }

                        join.run();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        failed[0] = true;
                        join.run();
                    }
                });

        // only the predictions with a deadline in the future (needs ".indexOn": ["deadline"])
        root.child("userPredictions").orderByChild("deadline").startAt(now)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        for (DataSnapshot child : snapshot.getChildren()) {
                            String status = child.child("status").getValue(String.class);
                            Long deadline = child.child("deadline").getValue(Long.class);

                            if ((status != null && !"open".equals(status))
                                    || deadline == null || deadline <= now) {
                                continue;
                            }

                            open.put(child.getKey(), deadline);
                        }

                        join.run();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        join.run();
                    }
                });
    }

    private static void readRank(DatabaseReference ref, JSONObject data, String name,
                                 Runnable join) {
        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Integer rank = snapshot.getValue(Integer.class);

                try {
                    data.put(name, rank == null ? 0 : rank);
                } catch (JSONException ignored) {
                    // the rank stays unknown
                }

                join.run();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                join.run();
            }
        });
    }

    private static long zero(Long value) {
        return value == null ? 0 : value;
    }

    private static void save(Context context, String uid, String season, String status,
                             JSONObject data) {
        try {
            JSONObject state = new JSONObject();
            state.put("uid", uid);
            state.put("season", season);
            state.put("status", status);
            state.put("data", data);
            prefs(context).edit().putString(KEY, state.toString()).apply();
        } catch (JSONException error) {
            android.util.Log.e("PredictionsWidget", "Cannot save state", error);
        }
    }

    private static JSONObject read(Context context) {
        try {
            String raw = prefs(context).getString(KEY, null);
            return raw == null ? null : new JSONObject(raw);
        } catch (JSONException error) {
            return null;
        }
    }

    // ---------- the deadlines ----------

    /** {how many deadlines are still ahead, the nearest of them or 0}: the old ones are dropped. */
    private static long[] upcoming(JSONObject data, long now) {
        JSONArray list = data == null ? null : data.optJSONArray("deadlines");
        long count = 0;
        long next = 0;

        for (int i = 0; list != null && i < list.length(); i++) {
            long deadline = list.optLong(i);

            if (deadline <= now) {
                continue;
            }

            count++;

            if (next == 0 || deadline < next) {
                next = deadline;
            }
        }

        return new long[]{count, next};
    }

    private static PendingIntent tickIntent(Context context) {
        Intent intent = new Intent(context, userPredictionsWidgetProvider.class)
                .setAction(ACTION_TICK);

        return PendingIntent.getBroadcast(context, 7, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void cancelTick(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);

        if (alarms != null) {
            alarms.cancel(tickIntent(context));
        }
    }

    /** One alarm at the nearest deadline: the widget redraws itself when the prediction closes. */
    private static void scheduleTick(Context context, JSONObject state) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);

        if (alarms == null) {
            return;
        }

        long next = upcoming(state == null ? null : state.optJSONObject("data"),
                System.currentTimeMillis())[1];

        if (next == 0) {
            alarms.cancel(tickIntent(context));
            return;
        }

        // not waking: a sleeping phone sleeps on, the widget catches up when it wakes
        alarms.set(AlarmManager.RTC, next + 1000, tickIntent(context));
    }

    // ---------- drawing ----------

    static void updateAll(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        int[] ids = ids(app);

        if (ids.length == 0) {
            cancelTick(app);
            return;
        }

        for (int id : ids) {
            update(app, manager, id);
        }
    }

    static void update(Context context, AppWidgetManager manager, int id) {
        JSONObject state = read(context);
        long now = System.currentTimeMillis();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Map<SizeF, RemoteViews> views = new LinkedHashMap<>();

            for (int w : WIDTHS) {
                for (int h : HEIGHTS) {
                    views.put(new SizeF(w, h), build(context, state, w, h, now));
                }
            }

            manager.updateAppWidget(id, new RemoteViews(views));
        } else {
            Bundle options = manager.getAppWidgetOptions(id);
            boolean landscape = context.getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;

            int width = options.getInt(landscape
                    ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                    : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 240);
            int height = options.getInt(landscape
                    ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                    : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 190);

            if (width <= 0) width = 240;
            if (height <= 0) height = 190;

            manager.updateAppWidget(id, build(context, state, width, height, now));
        }

        scheduleTick(context, state);
    }

    /** The card of the widget picker: fixed numbers, no sign-in needed. */
    static RemoteViews previewViews(Context context) {
        try {
            ZoneId zone = ZoneId.systemDefault();
            long saturday = LocalDateTime.of(2026, 11, 28, 18, 0)
                    .atZone(zone).toInstant().toEpochMilli();
            long sunday = LocalDateTime.of(2026, 11, 29, 16, 0)
                    .atZone(zone).toInstant().toEpochMilli();

            JSONObject data = new JSONObject();
            data.put("points", "184");
            data.put("count", 38);
            data.put("correct", 27);
            data.put("incorrect", 9);
            data.put("seasonRank", 12);
            data.put("globalRank", 148);
            data.put("deadlines", new JSONArray().put(saturday).put(sunday).put(sunday));

            RemoteViews v = base(context);
            fill(context, v, data, 2026, 270, 210, saturday - 20L * 3_600_000L);
            return v;
        } catch (JSONException error) {
            return base(context);
        }
    }

    private static RemoteViews base(Context context) {
        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_user_predictions);

        int[] hidden = {R.id.wp_stats, R.id.wp_title, R.id.wp_sub, R.id.wp_action,
                R.id.wp_msg_title};

        for (int id : hidden) {
            v.setViewVisibility(id, View.GONE);
        }

        v.setViewVisibility(R.id.wp_info, View.VISIBLE);
        v.setTextViewText(R.id.wp_header, context.getString(R.string.wup_label));
        v.setOnClickPendingIntent(R.id.wp_root, null);
        return v;
    }

    private static RemoteViews build(Context context, JSONObject state, int width, int height,
                                     long now) {
        RemoteViews v = base(context);
        String currentUid = uid();

        if (currentUid.isEmpty()) {
            message(context, v, R.string.wup_signin_title,
                    context.getString(R.string.wup_signin_message),
                    R.string.wd_signin, new Intent(context, logInPageActivity.class));
            return v;
        }

        if (state == null || !currentUid.equals(state.optString("uid"))) {
            v.setTextViewText(R.id.wp_message, context.getString(R.string.wup_loading));
            return v;
        }

        String status = state.optString("status");
        int season = state.optInt("season");
        JSONObject data = state.optJSONObject("data");
        Intent open = new Intent(context, userPredictionsActivity.class);

        if ("empty".equals(status)) {
            long[] ahead = upcoming(data, now);

            if (ahead[0] > 0) {
                message(context, v, R.string.wup_empty_title,
                        availableLine(context, (int) ahead[0], ahead[1]),
                        R.string.wup_make, new Intent(context, predictionActivity.class));
            } else {
                message(context, v, R.string.wup_empty_title,
                        context.getString(R.string.wup_none_open),
                        R.string.wup_open, open);
            }

            return v;
        }

        if (!"ready".equals(status) || data == null) {
            v.setTextViewText(R.id.wp_message, context.getString(R.string.wup_error));
            return v;
        }

        fill(context, v, data, season, width, height, now);
        v.setOnClickPendingIntent(R.id.wp_root, widgetNavigation.open(
                context, open, "user-predictions", String.valueOf(season)));
        return v;
    }

    private static void message(Context context, RemoteViews v, int title, String text,
                                int button, Intent intent) {
        v.setViewVisibility(R.id.wp_msg_title, View.VISIBLE);
        v.setTextViewText(R.id.wp_msg_title, context.getString(title));
        v.setTextViewText(R.id.wp_message, text);
        v.setViewVisibility(R.id.wp_action, View.VISIBLE);
        v.setTextViewText(R.id.wp_action, context.getString(button));
        v.setOnClickPendingIntent(R.id.wp_action,
                widgetNavigation.open(context, intent, "user-predictions/action", null));
    }

    private static String availableLine(Context context, int available, long deadline) {
        String when = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault())
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(deadline));

        return context.getString(R.string.wup_available, available, when);
    }

    private static void fill(Context context, RemoteViews v, JSONObject data, int season,
                             int width, int height, long now) {
        boolean five = width >= 360;
        int columns = five ? 5 : 3;

        long count = data.optLong("count");
        long correct = data.optLong("correct");
        long done = correct + data.optLong("incorrect");
        String accuracy = done == 0 ? "—" : Math.round(correct * 100.0 / done) + "%";
        int seasonRank = data.optInt("seasonRank");
        int globalRank = data.optInt("globalRank");
        String rank = seasonRank > 0 ? String.valueOf(seasonRank) : "—";
        String points = data.optString("points", "0");

        String[] values = five
                ? new String[]{points, String.valueOf(count), String.valueOf(correct), accuracy, rank}
                : new String[]{points, String.valueOf(correct), rank};
        int[] captions = five
                ? new int[]{R.string.wd_points, R.string.wup_count, R.string.wup_correct,
                R.string.wup_accuracy, R.string.wup_rank}
                : new int[]{R.string.wd_points, R.string.wup_correct, R.string.wup_rank};

        v.setViewVisibility(R.id.wp_info, View.GONE);
        v.setViewVisibility(R.id.wp_stats, View.VISIBLE);
        v.setViewVisibility(R.id.wp_title, View.VISIBLE);
        v.setTextViewText(R.id.wp_header,
                context.getString(R.string.wup_label) + " · " + season);

        widgetFavoriteDriver.image(context, v, R.id.wp_title,
                context.getString(R.string.wup_title), R.font.good_timing_bd, 17,
                Math.max(60, width - 24), 1);

        boolean sub = height >= 190;
        v.setViewVisibility(R.id.wp_sub, sub ? View.VISIBLE : View.GONE);

        if (sub) {
            long[] ahead = upcoming(data, now);

            v.setTextViewText(R.id.wp_sub, ahead[0] > 0
                    ? availableLine(context, (int) ahead[0], ahead[1])
                    : context.getString(R.string.wup_sub, accuracy,
                    globalRank > 0 ? String.valueOf(globalRank) : "—"));
        }

        for (int i = 0; i < CARDS.length; i++) {
            boolean shown = i < values.length;
            v.setViewVisibility(CARDS[i], shown ? View.VISIBLE : View.GONE);

            if (shown) {
                widgetFavoriteDriver.metric(context, v, VALUES[i], values[i], width, columns);
                v.setTextViewText(CAPTIONS[i], context.getString(captions[i]));
            }
        }
    }
}