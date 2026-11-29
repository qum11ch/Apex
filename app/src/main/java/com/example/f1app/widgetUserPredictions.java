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
import android.content.res.Resources;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;
import android.text.style.StyleSpan;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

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

import java.io.File;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** The widget of the prediction game: the numbers, the open predictions and the last results. */
final class widgetUserPredictions {
    static final String ACTION_TICK = "com.example.f1app.WIDGET_PREDICTIONS_TICK";
    private static final int WHEN_MIN_WIDTH = 360;
    private static final String WAITING = "—";
    private static final String PREFS = "widget_user_predictions";
    private static final String KEY = "state";
    private static final int[] WIDTHS = {180, 240, 360};
    private static final int[] HEIGHTS = {140, 190, 230, 260};
    private static final int ROW_DP = 24;
    private static final int RIBBON_DP = 34;
    private static final int RIBBON_SIZE = 5;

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

        String demo = demoMode(app);

        if (demo != null) {
            applyDemo(app, owner, demo);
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
        final Map<String, userPredictionAnswer> answers = new HashMap<>();
        final Map<String, JSONObject> open = new HashMap<>();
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

            android.util.Log.d("PredictionsWidget", "answers=" + answers.keySet() + " open=" + open.keySet());

            try {
                // the open predictions: the ones that wait for an answer and the ones already answered
                List<JSONObject> rows = new ArrayList<>();

                for (Map.Entry<String, JSONObject> entry : open.entrySet()) {
                    JSONObject row = entry.getValue();
                    userPredictionAnswer answer = answers.get(entry.getKey());

                    row.put("r", answer != null);
                    row.put("a", pick(answer, row.optString("o")));
                    rows.add(row);
                }

                Collections.sort(rows, (a, b) -> Long.compare(a.optLong("d"), b.optLong("d")));
                data.put("rows", new JSONArray(rows));

                // the last answers, the oldest first
                List<userPredictionAnswer> sorted = new ArrayList<>(answers.values());
                Collections.sort(sorted, (a, b) -> Long.compare(stamp(a), stamp(b)));

                JSONArray recent = new JSONArray();

                for (int i = Math.max(0, sorted.size() - RIBBON_SIZE); i < sorted.size(); i++) {
                    userPredictionAnswer answer = sorted.get(i);
                    JSONObject item = new JSONObject();
                    item.put("r", answer.getResult() == null ? "pending" : answer.getResult());
                    item.put("p", answer.getPoints() == null ? 0 : answer.getPoints());
                    recent.put(item);
                }

                data.put("recent", recent);

                // the answers are the truth for the count: the statistics are counted later
                long total = Math.max(statsCount[0], answers.size());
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
                            userPredictionAnswer answer = child.getValue(userPredictionAnswer.class);

                            if (answer != null && child.getKey() != null) {
                                answers.put(child.getKey(), answer);
                            }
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

                            try {
                                JSONObject row = new JSONObject();
                                LocalizedText title = child.child("title").getValue(LocalizedText.class);
                                Double points = child.child("points").getValue(Double.class);

                                if (points == null) {
                                    Long whole = child.child("points").getValue(Long.class);
                                    points = whole == null ? 0 : whole.doubleValue();
                                }

                                row.put("d", deadline);
                                row.put("p", points);
                                row.put("te", title == null || title.getEn() == null ? "" : title.getEn());
                                row.put("tr", title == null || title.getRu() == null ? "" : title.getRu());
                                row.put("o", child.child("optionType").getValue(String.class) == null
                                        ? "" : child.child("optionType").getValue(String.class));
                                open.put(child.getKey(), row);
                            } catch (JSONException ignored) {
                                // this prediction is skipped
                            }
                        }

                        join.run();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        join.run();
                    }
                });
    }

    private static long stamp(userPredictionAnswer answer) {
        long a = answer.getUpdatedAt() == null ? 0 : answer.getUpdatedAt();
        long b = answer.getSubmittedAt() == null ? 0 : answer.getSubmittedAt();
        return Math.max(a, b);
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

    /** The chosen option as a short text: the title, or the readable id (the surname for a driver). */
    private static String pick(userPredictionAnswer answer, String optionType) {
        if (answer == null) {
            return "";
        }

        String title = answer.getOptionTitle();

        if (title != null && !title.trim().isEmpty()) {
            return title.trim();
        }

        String id = answer.getOptionId();

        if (id == null || id.trim().isEmpty()) {
            return "";
        }

        String[] parts = id.trim().split("[_\\-\\s]+");

        if ("driver".equals(optionType)) {
            return capital(parts[parts.length - 1]);
        }

        StringBuilder out = new StringBuilder();

        for (String part : parts) {
            if (out.length() > 0) {
                out.append(' ');
            }

            out.append(capital(part));
        }

        return out.toString();
    }

    private static String capital(String word) {
        return word.isEmpty() ? word
                : word.substring(0, 1).toUpperCase(Locale.ROOT)
                + word.substring(1).toLowerCase(Locale.ROOT);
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

    /** The rows whose deadline is still ahead: the closed ones are dropped when the widget draws. */
    private static JSONArray futureRows(JSONObject data, long now) {
        JSONArray all = data == null ? null : data.optJSONArray("rows");
        JSONArray out = new JSONArray();

        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject row = all.optJSONObject(i);

            if (row != null && row.optLong("d") > now) {
                out.put(row);
            }
        }

        return out;
    }

    /** {how many wait for an answer, the nearest of them or 0, the nearest of all or 0}. */
    private static long[] upcoming(JSONObject data, long now) {
        JSONArray rows = futureRows(data, now);
        long waiting = 0;
        long nextWaiting = 0;
        long nextAny = 0;

        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            long deadline = row.optLong("d");

            if (nextAny == 0 || deadline < nextAny) {
                nextAny = deadline;
            }

            if (!row.optBoolean("r")) {
                waiting++;

                if (nextWaiting == 0 || deadline < nextWaiting) {
                    nextWaiting = deadline;
                }
            }
        }

        return new long[]{waiting, nextWaiting, nextAny};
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

    /** One alarm at the nearest deadline: the widget redraws itself when a prediction closes. */
    private static void scheduleTick(Context context, JSONObject state) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);

        if (alarms == null) {
            return;
        }

        long next = upcoming(state == null ? null : state.optJSONObject("data"),
                System.currentTimeMillis())[2];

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

            data.put("rows", new JSONArray()
                    .put(new JSONObject().put("d", saturday).put("p", 10)
                            .put("te", "Race winner").put("tr", "Победитель гонки")
                            .put("r", true).put("a", "Verstappen"))
                    .put(new JSONObject().put("d", sunday).put("p", 5)
                            .put("te", "Safety car").put("tr", "Машина безопасности")
                            .put("r", true).put("a", "Да")));

            data.put("recent", new JSONArray()
                    .put(new JSONObject().put("r", "correct").put("p", 10))
                    .put(new JSONObject().put("r", "incorrect").put("p", 0))
                    .put(new JSONObject().put("r", "correct").put("p", 5))
                    .put(new JSONObject().put("r", "tie").put("p", 2))
                    .put(new JSONObject().put("r", "pending").put("p", 0)));

            RemoteViews v = base(context);
            fill(context, v, data, 2026, 270, 230, saturday - 20L * 3_600_000L, true);
            return v;
        } catch (JSONException error) {
            return base(context);
        }
    }

    private static RemoteViews base(Context context) {
        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_user_predictions);

        int[] hidden = {R.id.wp_stats, R.id.wp_title, R.id.wp_sub, R.id.wp_action,
                R.id.wp_msg_title, R.id.wp_rows, R.id.wp_recent_group};

        for (int id : hidden) {
            v.setViewVisibility(id, View.GONE);
        }

        // always clear children: the host may reuse the previous layout
        v.removeAllViews(R.id.wp_rows);
        v.removeAllViews(R.id.wp_ribbon);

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

        fill(context, v, data, season, width, height, now, false);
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

    private static String when(long time) {
        return DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault())
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(time));
    }

    private static String availableLine(Context context, int available, long deadline) {
        return context.getString(R.string.wup_available, available, when(deadline));
    }

    private static void fill(Context context, RemoteViews v, JSONObject data, int season,
                             int width, int height, long now, boolean preview) {
        boolean night = isNight(context, preview);
        boolean five = width >= 360;
        int columns = five ? 5 : 3;

        android.util.Log.d("PredictionsWidget", "night system="
                + isNight(context, false) + " context=" + isNight(context, true));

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

        // the free height: 24 padding + 14 header + the chips (53) + the title (36)
        int free = height - 38 - 53 - 36;
        JSONArray recent = data.optJSONArray("recent");
        boolean anyResult = false;

        for (int i = 0; recent != null && i < recent.length(); i++) {
            JSONObject item = recent.optJSONObject(i);

            if (item != null && !"pending".equals(item.optString("r"))) {
                anyResult = true;
                break;
            }
        }

        boolean ribbon = anyResult && free >= RIBBON_DP;
        int afterRibbon = free - (ribbon ? RIBBON_DP : 0);

        JSONArray rows = futureRows(data, now);
        int shown = Math.min(Math.min(3, Math.max(0, afterRibbon / ROW_DP)), rows.length());
        long[] ahead = upcoming(data, now);

        v.setViewVisibility(R.id.wp_rows, shown > 0 ? View.VISIBLE : View.GONE);

        if (shown > 0) {
            drawRows(context, night, v, rows, shown, width);
        }

        boolean sub = shown == 0 && afterRibbon >= 18;
        v.setViewVisibility(R.id.wp_sub, sub ? View.VISIBLE : View.GONE);

        if (sub) {
            v.setTextViewText(R.id.wp_sub, ahead[0] > 0
                    ? availableLine(context, (int) ahead[0], ahead[1])
                    : context.getString(R.string.wup_sub, accuracy,
                    globalRank > 0 ? String.valueOf(globalRank) : "—"));
        }

        v.setViewVisibility(R.id.wp_recent_group, ribbon ? View.VISIBLE : View.GONE);

        if (ribbon) {
            drawRibbon(context, v, recent);
        }

        for (int i = 0; i < CARDS.length; i++) {
            boolean visible = i < values.length;
            v.setViewVisibility(CARDS[i], visible ? View.VISIBLE : View.GONE);

            if (visible) {
                widgetFavoriteDriver.metric(context, v, VALUES[i], values[i], width, columns);
                v.setTextViewText(CAPTIONS[i], context.getString(captions[i]));
            }
        }
    }

    private static void drawRows(Context context, boolean night, RemoteViews v, JSONArray rows,
                                 int shown, int width) {
        boolean ru = "ru".equals(Locale.getDefault().getLanguage());
        boolean withDate = width >= WHEN_MIN_WIDTH;
        int layout = width < 230 ? R.layout.widget_prediction_row_narrow
                : R.layout.widget_prediction_row;

        for (int i = 0; i < shown; i++) {
            JSONObject row = rows.optJSONObject(i);

            if (row == null) {
                continue;
            }

            RemoteViews item = new RemoteViews(context.getPackageName(), layout);
            boolean answered = row.optBoolean("r");

            String title = row.optString(ru ? "tr" : "te");

            if (title.isEmpty()) {
                title = row.optString(ru ? "te" : "tr");
            }

            String pick = answered ? row.optString("a") : "";

            // the right side: only the points, and the date where there is room for it
            double max = row.optDouble("p", 0);
            String right = max > 0 ? "+" + formatPoints(max) : "—";

            if (withDate) {
                right = max > 0 ? right + " · " + when(row.optLong("d")) : when(row.optLong("d"));
            }

            item.setTextViewText(R.id.wpr_title, leftText(context, night, title, pick));
            item.setTextViewText(R.id.wpr_time, right);
            widgetGlyphs.tint(context, item, R.id.wpr_dot,
                    answered ? R.color.widget_text_secondary : R.color.hero_accent);
            v.addView(R.id.wp_rows, item);
        }
    }

    /** The widget is drawn by the launcher: the theme of the system decides, not the one of the app. */
    private static boolean isNight(Context context, boolean preview) {
        int mode = preview
                ? context.getResources().getConfiguration().uiMode
                : Resources.getSystem().getConfiguration().uiMode;

        return (mode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static CharSequence leftText(Context context, boolean night, String title, String pick) {
        if (pick.isEmpty()) {
            return title;
        }

        int question = ContextCompat.getColor(context,
                night ? R.color.pred_text_dark : R.color.pred_text_light);
        int bright = ContextCompat.getColor(context,
                night ? R.color.pred_accent_dark : R.color.pred_accent_light);

        SpannableStringBuilder text = new SpannableStringBuilder(title);
        text.setSpan(new ForegroundColorSpan(question), 0, title.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

        int from = text.length();
        text.append(" · ").append(pick);
        text.setSpan(new ForegroundColorSpan(bright), from, text.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new StyleSpan(Typeface.BOLD), from, text.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /** The question and the chosen option in one text: the question gives way, the option stays. */
    private static CharSequence leftText(String title, String pick, int roomDp) {
        int chars = Math.max(8, Math.round(roomDp / 5.4f));
        String shownPick = pick;
        String shownTitle = title;

        if (!pick.isEmpty()) {
            if (shownPick.length() > 14 && chars < 30) {
                shownPick = shownPick.substring(0, 13).trim() + "…";
            }

            int budget = chars - shownPick.length() - 3;

            if (shownTitle.length() > Math.max(8, budget)) {
                shownTitle = shownTitle.substring(0, Math.max(7, budget) - 1).trim() + "…";
            }
        } else if (shownTitle.length() > chars) {
            shownTitle = shownTitle.substring(0, chars - 1).trim() + "…";
        }

        if (shownPick.isEmpty()) {
            return shownTitle;
        }

        SpannableStringBuilder text = new SpannableStringBuilder(shownTitle + " · " + shownPick);
        int from = shownTitle.length() + 3;
        text.setSpan(new StyleSpan(Typeface.BOLD), from, text.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private static void drawRibbon(Context context, RemoteViews v, JSONArray recent) {
        int count = recent.length();

        for (int slot = 0; slot < RIBBON_SIZE; slot++) {
            RemoteViews chip = new RemoteViews(context.getPackageName(),
                    R.layout.widget_prediction_result);
            int index = slot - (RIBBON_SIZE - count);

            if (index < 0) {
                chip.setViewVisibility(R.id.wpx_chip, View.INVISIBLE);
                v.addView(R.id.wp_ribbon, chip);
                continue;
            }

            JSONObject item = recent.optJSONObject(index);
            String result = item == null ? "pending" : item.optString("r");
            double earned = item == null ? 0 : item.optDouble("p", 0);

            int background = R.drawable.widget_chip;
            int color = R.color.widget_text_secondary;
            String text = WAITING;

            if ("correct".equals(result)) {
                background = R.drawable.widget_chip_correct;
                color = android.R.color.white;
                text = "+" + formatPoints(earned);
            } else if ("incorrect".equals(result)) {
                background = R.drawable.widget_chip_wrong;
                color = android.R.color.white;
                text = "0";
            } else if ("tie".equals(result)) {
                background = R.drawable.widget_chip_tie;
                color = android.R.color.white;
                text = earned > 0 ? "+" + formatPoints(earned) : "=";
            }

            chip.setInt(R.id.wpx_chip, "setBackgroundResource", background);
            chip.setTextViewText(R.id.wpx_chip, text);
            widgetGlyphs.textColor(context, chip, R.id.wpx_chip, color);
            v.addView(R.id.wp_ribbon, chip);
        }
    }

    /** The colors of the spans are chosen by the theme of the system: the launcher draws by it. */
    private static Context bySystemTheme(Context context) {
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK);
        return context.createConfigurationContext(config);
    }

    // ---------- debug demo: files/widget_demo switches it on ----------

    private static String demoMode(Context context) {
        if (!BuildConfig.DEBUG) {
            return null;
        }

        File file = new File(context.getFilesDir(), "widget_demo");

        if (!file.exists()) {
            return null;
        }

        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                new java.io.FileReader(file))) {
            String line = reader.readLine();
            return line == null || line.trim().isEmpty() ? "ready" : line.trim();
        } catch (java.io.IOException error) {
            return "ready";
        }
    }

    private static JSONObject sampleData(long now, boolean withRows) throws JSONException {
        long hour = 3_600_000L;

        JSONObject data = new JSONObject();
        data.put("points", "184");
        data.put("count", 38);
        data.put("correct", 27);
        data.put("incorrect", 9);
        data.put("seasonRank", 12);
        data.put("globalRank", 148);

        JSONArray rows = new JSONArray();

        if (withRows) {
            rows.put(new JSONObject().put("d", now + 5 * hour).put("p", 10)
                    .put("te", "Race winner").put("tr", "Победитель гонки")
                    .put("r", false).put("a", ""));
            rows.put(new JSONObject().put("d", now + 28 * hour).put("p", 5)
                    .put("te", "Safety car").put("tr", "Машина безопасности")
                    .put("r", true).put("a", "Да"));
            rows.put(new JSONObject().put("d", now + 52 * hour).put("p", 8)
                    .put("te", "Norris vs Piastri").put("tr", "Норрис или Пиастри")
                    .put("r", false).put("a", ""));
        }

        data.put("rows", rows);
        data.put("recent", new JSONArray()
                .put(new JSONObject().put("r", "correct").put("p", 10))
                .put(new JSONObject().put("r", "incorrect").put("p", 0))
                .put(new JSONObject().put("r", "correct").put("p", 5))
                .put(new JSONObject().put("r", "tie").put("p", 2))
                .put(new JSONObject().put("r", "pending").put("p", 0)));
        return data;
    }

    private static void applyDemo(Context app, String owner, String mode) {
        long now = System.currentTimeMillis();
        String season = String.valueOf(LocalDate.now().getYear());

        try {
            if ("empty".equals(mode)) {
                save(app, owner, season, "empty", sampleData(now, true));
            } else if ("bare".equals(mode)) {
                save(app, owner, season, "empty", sampleData(now, false));
            } else {
                save(app, owner, season, "ready", sampleData(now, true));
            }
        } catch (JSONException ignored) {
            // the real state stays
        }

        updateAll(app);
    }
}