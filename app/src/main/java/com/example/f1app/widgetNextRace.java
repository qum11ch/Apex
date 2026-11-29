package com.example.f1app;

import static com.example.f1app.MainActivity.getStringByName;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The "next stage" widget, always two rows high; three cards by the width: SMALL (two columns),
 * MEDIUM (three columns, the default) and WIDE (four columns). The launcher picks the variant that fits.
 */
final class widgetNextRace {

    static final String ACTION_TICK = "com.example.f1app.WIDGET_TICK";

    private static final int TIMELINE_MIN_DP = 200;
    private static final int SMALL_TITLE_MIN_DP = 175;
    private static final int SMALL_WEATHER_MIN_DP = 210;
    private static final int SMALL_FULL_MIN_DP = 232;
    private static final int MEDIUM_MIN_DP = 240;
    private static final int WIDE_MIN_DP = 360;
    private static final long MINUTE_MS = 60_000L;
    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 24 * HOUR_MS;

    private static final int SMALL = 0;
    private static final int MEDIUM = 1;
    private static final int WIDE = 2;

    /** Sizes (width, height in dp) at which the card changes; the launcher picks the one that fits. */
    private static final int[][] VARIANTS = {
            {150, 100}, {150, 175}, {150, 210}, {150, 232},
            {176, 100}, {176, 175}, {176, 210}, {176, 232},
            {240, 100}, {240, 200}, {240, 235},
            {360, 100}, {360, 200}, {360, 232}};

    private static final int[] COL = {R.id.col_1, R.id.col_2, R.id.col_3,
            R.id.col_4, R.id.col_5, R.id.col_6};
    private static final int[] LBL = {R.id.lbl_1, R.id.lbl_2, R.id.lbl_3,
            R.id.lbl_4, R.id.lbl_5, R.id.lbl_6};
    private static final int[] DY = {R.id.dy_1, R.id.dy_2, R.id.dy_3,
            R.id.dy_4, R.id.dy_5, R.id.dy_6};
    private static final int[] TM = {R.id.tm_1, R.id.tm_2, R.id.tm_3,
            R.id.tm_4, R.id.tm_5, R.id.tm_6};

    private static final int[] ROW = {R.id.row_1, R.id.row_2, R.id.row_3,
            R.id.row_4, R.id.row_5, R.id.row_6};
    private static final int[] RL = {R.id.rl_1, R.id.rl_2, R.id.rl_3,
            R.id.rl_4, R.id.rl_5, R.id.rl_6};
    private static final int[] RT = {R.id.rt_1, R.id.rt_2, R.id.rt_3,
            R.id.rt_4, R.id.rt_5, R.id.rt_6};

    private widgetNextRace() {
    }

    static void updateAll(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        int[] ids = manager.getAppWidgetIds(new ComponentName(app, nextRaceWidgetProvider.class));

        if (ids.length == 0) {
            cancelTick(app);
            return;
        }

        for (int id : ids) {
            update(app, manager, id);
        }
    }

    static void update(Context context, AppWidgetManager manager, int id) {
        long now = System.currentTimeMillis();
        widgetSnapshot snapshot = widgetSnapshotStore.load(context);

        if (snapshot != null && !snapshot.sessions.isEmpty()) {
            long lastEnd = snapshot.sessions.get(snapshot.sessions.size() - 1).end;

            // the data is older than the end of the weekend: ask for the next one once
            if (now >= lastEnd && snapshot.updatedAt < lastEnd) {
                widgetRefreshWorker.runNow(context);
            }
        }

        manager.updateAppWidget(id,
                create(context, snapshot, manager.getAppWidgetOptions(id), now));
        scheduleTick(context, snapshot, now);
    }

    private static RemoteViews create(Context context, widgetSnapshot s, Bundle options, long now) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Map<SizeF, RemoteViews> variants = new LinkedHashMap<>();

            for (int[] size : VARIANTS) {
                try {
                    variants.put(new SizeF(size[0], size[1]),
                            build(context, s, size[0], size[1], now));
                } catch (RuntimeException error) {
                    Log.e("NextRaceWidget", "variant " + size[0] + "x" + size[1], error);
                }
            }

            if (!variants.isEmpty()) {
                return new RemoteViews(variants);
            }
        }

        boolean portrait = context.getResources().getConfiguration().orientation
                != Configuration.ORIENTATION_LANDSCAPE;
        int width = options.getInt(portrait
                ? AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
                : AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 190);
        int height = options.getInt(portrait
                ? AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
                : AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 250);

        return build(context, s, width, height, now);
    }

    static RemoteViews build(Context context, widgetSnapshot s, int widthDp, int heightDp,
                             long now) {
        int kind = widthDp >= WIDE_MIN_DP ? WIDE : widthDp >= MEDIUM_MIN_DP ? MEDIUM : SMALL;
        RemoteViews v = new RemoteViews(context.getPackageName(), kind == WIDE
                ? R.layout.widget_next_race_wide
                : kind == MEDIUM ? R.layout.widget_next_race_medium
                : R.layout.widget_next_race_small);
        resetViews(v, kind);

        PendingIntent open = openRace(context, s);

        if (open != null) {
            v.setOnClickPendingIntent(R.id.widget_root, open);
        }

        if (s == null || s.raceName.isEmpty() || s.sessions.isEmpty()) {
            int text = s == null
                    ? (networkNotice.isOnline(context) ? R.string.widget_loading : R.string.widget_offline)
                    : s.drivers.isEmpty() ? R.string.widget_no_data : R.string.widget_season_over;

            message(context, v, kind, widthDp, text);
            return v;
        }

        widgetSnapshot.Session live = null;
        widgetSnapshot.Session next = null;

        for (widgetSnapshot.Session x : s.sessions) {
            if (now >= x.start && now < x.end) {
                live = x;
                break;
            }

            if (x.start > now && next == null) {
                next = x;
            }
        }

        widgetSnapshot.Session shown = live != null ? live : next;

        if (shown == null) {
            message(context, v, kind, widthDp, R.string.awaiting_results_text);
            return v;
        }

        ZoneId zone = ZoneId.systemDefault();
        float doneAlpha = isNight(context) ? 0.45f : 0.62f;
        DateTimeFormatter dayTime = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault())
                .withZone(zone);
        String raceTitle = predictionRaceNameFormatter.getName(context, s.raceName);

        v.setInt(R.id.widget_root, "setBackgroundResource",
                live != null ? R.drawable.widget_glass_live : R.drawable.widget_glass);
        v.setViewVisibility(R.id.live_badge, live != null ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.round_pill, s.round > 0 ? View.VISIBLE : View.GONE);

        if (s.round > 0) {
            v.setImageViewBitmap(R.id.round_pill_text, widgetGlyphs.text(context,
                    context.getString(R.string.round_pill, String.valueOf(s.round)),
                    R.font.audiowide, kind == SMALL ? 11 : 12, 120, 1, false));
            widgetGlyphs.tint(context, v, R.id.round_pill_text, R.color.hero_accent);
        }

        int nameRes = getStringByName(shown.key + "_text");
        String sessionName = nameRes == 0 ? shown.key : context.getString(nameRes);

        // the time with its units
        long left = (live != null ? live.end : shown.start) - now;
        boolean hasWeather = shown.hasWeather();
        String[][] parts = timeParts(context, left, live != null);
        int timeColor = live != null ? R.color.hero_accent : R.color.widget_text;
        int timeMax = kind == WIDE ? widthDp - 32 - 150 - 12
                : kind == MEDIUM ? widthDp - 32 - (hasWeather ? 130 : 0) : widthDp - 24;

        Bitmap countdown = widgetGlyphs.time(context, parts[0], parts[1],
                R.font.audiowide, kind == SMALL ? (heightDp >= 230 ? 28 : 24)
                        : (kind == WIDE && heightDp < 232 ? 28 : 32),
                kind == SMALL ? 12 : 14, Math.max(60, timeMax));
        v.setImageViewBitmap(R.id.countdown_img, countdown);
        v.setContentDescription(R.id.countdown_img, describe(parts));
        widgetGlyphs.tint(context, v, R.id.countdown_img, timeColor);

        // the weather of the session
        boolean showChip = hasWeather;
        v.setViewVisibility(R.id.weather_chip, showChip ? View.VISIBLE : View.GONE);

        if (showChip) {
            int icon = shown.iconRes(context);

            v.setTextViewText(R.id.weather_text, shown.temp + ", " + shown.rain);
            v.setViewVisibility(R.id.weather_icon, icon != 0 ? View.VISIBLE : View.GONE);

            if (icon != 0) {
                v.setImageViewResource(R.id.weather_icon, icon);
                widgetGlyphs.tint(context, v, R.id.weather_icon, R.color.widget_text);
            }
        }

        LocalDate first = Instant.ofEpochMilli(s.sessions.get(0).start).atZone(zone).toLocalDate();
        LocalDate last = Instant.ofEpochMilli(s.sessions.get(s.sessions.size() - 1).end)
                .atZone(zone).toLocalDate();
        String range = mainFutureRaceAdapter.dateRange(first, last);

        if (kind == SMALL) {
            v.setTextViewText(R.id.countdown_label, sessionName);
            v.setTextViewText(R.id.session_time, live != null
                    ? context.getString(R.string.widget_until_end)
                    : dayTime.format(Instant.ofEpochMilli(shown.start)));

            float density = context.getResources().getDisplayMetrics().density;

            Bitmap dates = widgetGlyphs.text(context, range, R.font.audiowide, 11,
                    widthDp - 24, 1, true);
            Bitmap title = widgetGlyphs.text(context, raceTitle, R.font.good_timing_bd, 16,
                    Math.max(60, widthDp - 24), 2, false);

            int countdownDp = Math.round(countdown.getHeight() / density) + 4;
            int datesDp = Math.round(dates.getHeight() / density) + 4;
            int timeDp = 15;
            int chipDp = hasWeather ? 34 : 0;

            // padding 24 + the round pill 22 + the margin of the title 6 + the label 18 + the countdown
            int base = 24 + 22 + 6 + 18 + countdownDp;
            int titleDp = Math.round(title.getHeight() / density);

            // the weather does not fit with a title of two lines: the title shrinks to one line
            if (base + titleDp + chipDp > heightDp) {
                title = widgetGlyphs.fit(context, raceTitle, R.font.good_timing_bd, 16,
                        Math.max(60, widthDp - 24));
                titleDp = Math.round(title.getHeight() / density);
            }

            // by importance: the weather, then the time of the session, then the dates
            int used = base + titleDp;
            boolean chipFits = hasWeather && used + chipDp <= heightDp;
            used += chipFits  ? chipDp : 0;
            boolean showTime = used + timeDp <= heightDp;
            used += showTime ? timeDp : 0;
            boolean showDates = used + datesDp <= heightDp;

            v.setViewVisibility(R.id.weather_chip, chipFits  ? View.VISIBLE : View.GONE);
            v.setViewVisibility(R.id.session_time, showTime ? View.VISIBLE : View.GONE);
            v.setViewVisibility(R.id.title_img, View.VISIBLE);
            v.setViewVisibility(R.id.dates, showDates ? View.VISIBLE : View.GONE);

            v.setImageViewBitmap(R.id.title_img, title);
            v.setContentDescription(R.id.title_img, raceTitle);
            widgetGlyphs.tint(context, v, R.id.title_img, R.color.widget_text);

            if (showDates) {
                v.setImageViewBitmap(R.id.dates, dates);
                widgetGlyphs.tint(context, v, R.id.dates, R.color.widget_text_secondary);
            }

            return v;
        }

        v.setTextViewText(R.id.countdown_label, context.getString(
                live != null ? R.string.countdown_ends : R.string.countdown_starts, sessionName));

        String head = s.location.isEmpty() ? raceTitle : place(context, s.location, s.country);

        v.setImageViewBitmap(R.id.dates,
                widgetGlyphs.text(context, range, R.font.audiowide, 12, 160, 1, true));
        widgetGlyphs.tint(context, v, R.id.dates, R.color.widget_text_secondary);

        v.setImageViewBitmap(R.id.headline, widgetGlyphs.fit(context, head, R.font.good_timing_bd,
                20, kind == WIDE ? widthDp - 32 - 150 - 12 : widthDp - 32));
        v.setContentDescription(R.id.headline, head);
        widgetGlyphs.tint(context, v, R.id.headline, R.color.widget_text);

        if (kind == WIDE) {
            v.setViewVisibility(R.id.race_name, View.VISIBLE);
            v.setTextViewText(R.id.race_name,
                    predictionRaceNameFormatter.getNameWithSeason(context, s.raceName, s.season));

            int circuitRes = getStringByName(s.circuitId + "_text");
            v.setViewVisibility(R.id.circuit_name,
                    circuitRes != 0 && heightDp >= 232 ? View.VISIBLE : View.GONE);

            if (circuitRes != 0) {
                v.setTextViewText(R.id.circuit_name, context.getString(circuitRes));
            }

            for (int i = 0; i < ROW.length; i++) {
                if (i >= s.sessions.size()) {
                    v.setViewVisibility(ROW[i], View.GONE);
                    continue;
                }

                widgetSnapshot.Session x = s.sessions.get(i);
                boolean selected = x.key.equals(shown.key);
                boolean done = now >= x.end;
                int labelRes = getStringByName("session_short_" + x.key);

                v.setViewVisibility(ROW[i], View.VISIBLE);
                v.setTextViewText(RL[i], labelRes == 0 ? x.key : context.getString(labelRes));
                v.setTextViewText(RT[i], dayTime.format(Instant.ofEpochMilli(x.start)));
                v.setInt(ROW[i], "setBackgroundResource",
                        selected ? R.drawable.widget_chip_selected : R.drawable.widget_chip);
                dim(context, v, ROW[i], done && !selected, doneAlpha,
                        new int[]{RL[i], RT[i]},
                        new int[]{R.color.widget_text, R.color.widget_text_secondary});
            }

            return v;
        }

        // medium: the strip of the weekend under the time
        boolean timeline = heightDp >= TIMELINE_MIN_DP;
        v.setViewVisibility(R.id.timeline, timeline ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.spacer_bottom, timeline ? View.VISIBLE : View.GONE);

        if (timeline) {
            DateTimeFormatter day = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
                    .withZone(zone);
            DateTimeFormatter time = DateTimeFormatter.ofPattern("HH:mm").withZone(zone);

            for (int i = 0; i < COL.length; i++) {
                if (i >= s.sessions.size()) {
                    v.setViewVisibility(COL[i], View.GONE);
                    continue;
                }

                widgetSnapshot.Session x = s.sessions.get(i);
                boolean selected = x.key.equals(shown.key);
                boolean done = now >= x.end;
                int labelRes = getStringByName("session_short_" + x.key);

                v.setViewVisibility(COL[i], View.VISIBLE);
                v.setTextViewText(LBL[i], labelRes == 0 ? x.key : context.getString(labelRes));
                v.setTextViewText(DY[i], day.format(Instant.ofEpochMilli(x.start)));
                v.setTextViewText(TM[i], time.format(Instant.ofEpochMilli(x.start)));
                v.setInt(COL[i], "setBackgroundResource",
                        selected ? R.drawable.widget_chip_selected : R.drawable.widget_chip);
                dim(context, v, COL[i], done && !selected, doneAlpha,
                        new int[]{LBL[i], DY[i], TM[i]},
                        new int[]{R.color.widget_text, R.color.widget_text_secondary, R.color.widget_text});
            }
        }

        return v;
    }

    // ---------- the time ----------

    /** {numbers, units}: "3 d 04 h", "4 h 42 min", "42 min" or "<1 min". Rounded down like the countdown of the app. */
    private static String[][] timeParts(Context context, long left, boolean live) {
        String day = unit(context, R.string.widget_unit_day);
        String hour = unit(context, R.string.widget_unit_hour);
        String minute = unit(context, R.string.widget_unit_minute);

        if (!live && left > DAY_MS) {
            long hours = left / HOUR_MS;
            return new String[][]{{String.valueOf(hours / 24), two(hours % 24)}, {day, hour}};
        }

        long minutes = Math.max(0, left / MINUTE_MS);

        if (minutes >= 60) {
            return new String[][]{{String.valueOf(minutes / 60), two(minutes % 60)}, {hour, minute}};
        }

        return new String[][]{{minutes == 0 ? "<1" : String.valueOf(minutes)}, {minute}};
    }

    private static String two(long value) {
        return String.format(Locale.US, "%02d", value);
    }

    /** The units are shown without the trailing dot in every size and language. */
    private static String unit(Context context, int res) {
        return context.getString(res).replaceAll("[.\\s]+$", "");
    }

    private static String describe(String[][] parts) {
        StringBuilder text = new StringBuilder();

        for (int i = 0; i < parts[0].length; i++) {
            text.append(i == 0 ? "" : " ").append(parts[0][i]).append(" ").append(parts[1][i]);
        }

        return text.toString();
    }

    /** The next moment at which what the widget shows changes, or 0 when nothing is left. */
    static long nextBoundary(widgetSnapshot s, long now) {
        long best = 0;

        if (s == null) {
            return 0;
        }

        for (widgetSnapshot.Session x : s.sessions) {
            long[] moments = {x.start - DAY_MS, x.start, x.end};

            for (long t : moments) {
                if (t > now && (best == 0 || t < best)) {
                    best = t;
                }
            }
        }

        return best;
    }

    /** Milliseconds up to the moment when the shown text changes, or 0 when nothing is left. */
    private static long nextDelay(widgetSnapshot s, long now) {
        if (s == null || s.sessions.isEmpty()) {
            return 0;
        }

        widgetSnapshot.Session live = null;
        widgetSnapshot.Session next = null;

        for (widgetSnapshot.Session x : s.sessions) {
            if (now >= x.start && now < x.end) {
                live = x;
                break;
            }

            if (x.start > now && next == null) {
                next = x;
            }
        }

        long boundary = nextBoundary(s, now);
        long delay = boundary > 0 ? boundary - now + 500 : 0;

        if (live == null && next == null) {
            return delay;
        }

        long left = (live != null ? live.end : next.start) - now;
        long unit = live != null || left <= DAY_MS ? MINUTE_MS : HOUR_MS;
        long step = left % unit + 1 + 500;

        return delay > 0 ? Math.min(delay, step) : Math.max(1000, step);
    }

    /** The card for the widget picker: a fixed weekend, drawn by the same code as the real widget. */
    static RemoteViews previewViews(Context context) {
        ZoneId zone = ZoneId.systemDefault();

        widgetSnapshot s = new widgetSnapshot();
        s.season = "2026";
        s.raceName = "Qatar Grand Prix";
        s.circuitId = "lusail";
        s.round = 22;
        s.totalRounds = 24;
        s.location = "Lusail";
        s.country = "Qatar";

        String[] keys = {"first_practice_event", "second_practice_event",
                "third_practice_event", "quali_event", "race_event"};
        int[][] at = {{27, 13, 30}, {27, 17, 0}, {28, 14, 30}, {28, 18, 0}, {29, 16, 0}};
        int[] minutes = {60, 60, 60, 60, 120};

        for (int i = 0; i < keys.length; i++) {
            widgetSnapshot.Session x = new widgetSnapshot.Session();
            x.key = keys[i];
            x.start = LocalDateTime.of(2026, 11, at[i][0], at[i][1], at[i][2])
                    .atZone(zone).toInstant().toEpochMilli();
            x.end = x.start + minutes[i] * 60_000L;
            x.temp = "24°";
            x.rain = "0%";
            x.icon = "ic_weather_clear";
            s.sessions.add(x);
        }

        long race = s.sessions.get(s.sessions.size() - 1).start;
        long now = race - (3 * 60 + 18) * 60_000L;

        return build(context, s, 270, 210, now);
    }

    static void scheduleTick(Context context, widgetSnapshot s, long now) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);

        if (alarms == null) {
            return;
        }

        long delay = nextDelay(s, now);

        if (delay <= 0) {
            alarms.cancel(tickIntent(context));
            return;
        }

        long triggerAt = SystemClock.elapsedRealtime() + Math.max(1000, delay);

        // exact, but not waking: a sleeping phone sleeps on, the widget catches up when it wakes
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExact(AlarmManager.ELAPSED_REALTIME, triggerAt, tickIntent(context));
        } else {
            alarms.set(AlarmManager.ELAPSED_REALTIME, triggerAt, tickIntent(context));
        }
    }

    static void cancelTick(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);

        if (alarms != null) {
            alarms.cancel(tickIntent(context));
        }
    }

    private static PendingIntent tickIntent(Context context) {
        Intent intent = new Intent(context, nextRaceWidgetProvider.class).setAction(ACTION_TICK);

        return PendingIntent.getBroadcast(context, 1, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // ---------- helpers ----------

    /** The host may draw the new actions over the old state: every view is set explicitly. */
    private static void resetViews(RemoteViews v, int kind) {
        int[] shown;

        if (kind == WIDE) {
            shown = new int[]{R.id.dates, R.id.round_pill, R.id.headline, R.id.race_name,
                    R.id.circuit_name, R.id.countdown_label, R.id.countdown_img,
                    R.id.weather_chip, R.id.weather_icon};
        } else if (kind == MEDIUM) {
            shown = new int[]{R.id.dates, R.id.round_pill, R.id.headline, R.id.countdown_label,
                    R.id.countdown_img, R.id.weather_chip, R.id.weather_icon,
                    R.id.spacer_bottom, R.id.timeline};
            v.setViewVisibility(R.id.race_name, View.GONE);
            v.setViewVisibility(R.id.circuit_name, View.GONE);
            v.setViewVisibility(R.id.footer, View.GONE);
        } else {
            shown = new int[]{R.id.round_pill, R.id.title_img, R.id.dates, R.id.countdown_label,
                    R.id.session_time, R.id.countdown_img, R.id.weather_chip, R.id.weather_icon};
        }

        for (int id : shown) {
            v.setViewVisibility(id, View.VISIBLE);
        }

        v.setViewVisibility(R.id.live_badge, View.GONE);
    }

    private static void message(Context context, RemoteViews v, int kind, int widthDp, int text) {
        v.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_glass);
        v.setViewVisibility(R.id.live_badge, View.GONE);
        v.setViewVisibility(R.id.round_pill, View.GONE);
        v.setViewVisibility(R.id.countdown_label, View.GONE);
        v.setViewVisibility(R.id.countdown_img, View.GONE);
        v.setViewVisibility(R.id.weather_chip, View.GONE);

        String message = context.getString(text);

        if (kind == SMALL) {
            v.setViewVisibility(R.id.dates, View.GONE);
            v.setViewVisibility(R.id.session_time, View.GONE);
            v.setViewVisibility(R.id.title_img, View.VISIBLE);
            v.setImageViewBitmap(R.id.title_img, widgetGlyphs.text(context, message,
                    R.font.good_timing_bd, 15, Math.max(60, widthDp - 24), 4, false));
            widgetGlyphs.tint(context, v, R.id.title_img, R.color.widget_text);
            return;
        }

        if (kind == MEDIUM) {
            v.setViewVisibility(R.id.spacer_bottom, View.GONE);
            v.setViewVisibility(R.id.timeline, View.GONE);
        } else {
            v.setViewVisibility(R.id.race_name, View.GONE);
            v.setViewVisibility(R.id.circuit_name, View.GONE);
        }

        v.setImageViewBitmap(R.id.headline, widgetGlyphs.text(context, message,
                R.font.good_timing_bd, 20, kind == WIDE ? widthDp - 194 : widthDp - 32, 2, false));
        widgetGlyphs.tint(context, v, R.id.headline, R.color.widget_text);
    }

    /** setAlpha is not remotable before Android 12, so older versions dim the texts instead. */
    private static void dim(Context context, RemoteViews v, int container, boolean dimmed,
                            float alpha, int[] texts, int[] colors) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            v.setFloat(container, "setAlpha", dimmed ? alpha : 1f);
            return;
        }

        for (int i = 0; i < texts.length; i++) {
            widgetGlyphs.textColorAlpha(context, v, texts[i], colors[i],
                    dimmed ? 0.62f : 1f, dimmed ? 0.45f : 1f);
        }
    }

    /** The same rule as the schedule lists: the city and the country, no city for Monaco and Singapore. */
    private static String place(Context context, String city, String country) {
        if (country.isEmpty()) {
            return city;
        }

        if (Locale.getDefault().getLanguage().equals("ru")) {
            try {
                ArrayList<String> localized =
                        teamsStandingsActivity.localizeLocality(city, country, context);

                if (localized.size() > 2) {
                    return localized.get(2);
                }
            } catch (RuntimeException ignored) {
                // fall through to the plain text
            }
        }

        if ("Monaco".equals(city) || "Singapore".equals(city) || city.isEmpty()) {
            return country;
        }

        return city + ", " + country;
    }

    private static PendingIntent openApp(Context context) {
        Intent intent = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());

        if (intent == null) {
            return null;
        }

        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** The tap opens the screen of the race, with the same parameters as the notifications and the home card. */
    private static PendingIntent openRace(Context context, widgetSnapshot s) {
        if (s == null || s.raceName.isEmpty() || s.sessions.isEmpty()) {
            return openApp(context);
        }

        LocalDate start = Instant.ofEpochMilli(s.sessions.get(0).start)
                .atZone(ZoneOffset.UTC).toLocalDate();
        LocalDate end = Instant.ofEpochMilli(s.sessions.get(s.sessions.size() - 1).start)
                .atZone(ZoneOffset.UTC).toLocalDate();
        DateTimeFormatter full = DateTimeFormatter.ofPattern("yyyy-M-d");
        DateTimeFormatter day = DateTimeFormatter.ofPattern("dd");
        DateTimeFormatter month = DateTimeFormatter.ofPattern("MMM");

        Bundle extras = new Bundle();
        extras.putString("raceName", s.raceName);
        extras.putString("circuitId", s.circuitId);
        extras.putString("roundCount", String.valueOf(s.round));
        extras.putString("raceCountry", s.country);
        extras.putString("dateStart", start.format(full));
        extras.putString("dateEnd", end.format(full));
        extras.putString("futureRaceStartDay", start.format(day));
        extras.putString("futureRaceEndDay", end.format(day));
        extras.putString("futureRaceStartMonth", start.format(month));
        extras.putString("futureRaceEndMonth", end.format(month));
        extras.putBoolean("isCanceled", false);
        extras.putBoolean("fromNotify", true);

        Intent intent = new Intent(context, futureRaceActivity.class);
        intent.putExtras(extras);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        return PendingIntent.getActivity(context, 2, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static boolean isNight(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }
}