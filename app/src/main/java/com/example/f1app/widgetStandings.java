package com.example.f1app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import android.graphics.Canvas;
import android.graphics.Paint;
import androidx.core.graphics.ColorUtils;

final class widgetStandings {

    static final int DRIVERS = 0;
    static final int TEAMS = 1;

    // 3 widths * 5 heights = 15 (RemoteViews accepts at most 16)
    private static final int[] WIDTHS = {170, 240, 360};
    private static final int[] HEIGHTS = {110, 150, 190, 230, 270};

    private static final int CARD_DP = 48;
    private static final int COMPACT_DP = 36;
    private static final int GAP_DP = 4;
    // padding 24 + the title line and its margin 22
    private static final int CHROME_DP = 46;
    private static final int PHOTO_DP = 44;
    private static final int CAR_DP = 64;
    private static final int MAX_ROWS = 6;
    private static final int FILL_ALPHA = 0xCC;

    private widgetStandings() {
    }

    /** Pictures and taps are made once and shared by every size: the same Bitmap is counted once. */
    private static final class Prepared {
        final Map<String, Bitmap> media = new HashMap<>();
        final Map<String, PendingIntent> taps = new HashMap<>();
        private final Map<String, Bitmap> bars = new HashMap<>();

        /** The thin strip: the share of the points of the leader in the colour of the team; one Bitmap per colour and percent. */
        Bitmap bar(int color, int percent) {
            String key = color + ":" + percent;
            Bitmap bar = bars.get(key);

            if (bar == null) {
                bar = Bitmap.createBitmap(200, 4, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bar);
                Paint paint = new Paint();

                paint.setColor(0x33FFFFFF);
                canvas.drawRect(0, 0, 200, 4, paint);
                paint.setColor(color);
                canvas.drawRect(0, 0, 200f * percent / 100f, 4, paint);
                bars.put(key, bar);
            }

            return bar;
        }
    }

    static void updateAll(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);

        for (int id : manager.getAppWidgetIds(
                new ComponentName(app, driversStandingsWidgetProvider.class))) {
            update(app, manager, id, DRIVERS);
        }

        for (int id : manager.getAppWidgetIds(
                new ComponentName(app, teamsStandingsWidgetProvider.class))) {
            update(app, manager, id, TEAMS);
        }
    }

    static void update(Context context, AppWidgetManager manager, int id, int mode) {
        widgetSnapshot s = widgetSnapshotStore.load(context);
        Prepared prepared = prepare(context, s, mode);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Map<SizeF, RemoteViews> views = new LinkedHashMap<>();

            for (int w : WIDTHS) {
                for (int h : HEIGHTS) {
                    views.put(new SizeF(w, h), build(context, s, w, h, mode, prepared));
                }
            }

            manager.updateAppWidget(id, new RemoteViews(views));
            return;
        }

        Bundle options = manager.getAppWidgetOptions(id);
        boolean landscape = context.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        int width = options.getInt(landscape
                ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 190);
        int height = options.getInt(landscape
                ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 210);

        manager.updateAppWidget(id, build(context, s, width, height, mode, prepared));
    }

    static RemoteViews previewViews(Context context, int mode) {
        widgetSnapshot s = widgetSnapshotStore.load(context);
        return build(context, s, 240, 230, mode, prepare(context, s, mode));
    }

    private static Prepared prepare(Context context, widgetSnapshot s, int mode) {
        Prepared p = new Prepared();

        if (s == null) {
            return p;
        }

        List<widgetSnapshot.Standing> list = mode == DRIVERS ? s.drivers : s.teams;
        int season = widgetStandingsMedia.seasonOf(s);

        for (int i = 0; i < Math.min(MAX_ROWS, list.size()); i++) {
            widgetSnapshot.Standing x = list.get(i);

            if (mode == DRIVERS) {
                Bitmap photo = widgetStandingsMedia.photo(context, x.label, season);

                if (photo != null) {
                    p.media.put("p:" + x.label, photo);
                }

                if (!x.familyName.isEmpty()) {
                    Intent open = new Intent(context, driverPageActivity.class)
                            .putExtra("driverName", x.givenName)
                            .putExtra("driverFamilyName", x.familyName)
                            .putExtra("driverCode", x.label)
                            .putExtra("currentSeason", s.season);

                    p.taps.put(x.label, widgetNavigation.open(context, open,
                            "driver/" + x.label, s.season));
                }
            } else {
                Bitmap car = widgetStandingsMedia.car(context, x.constructorId, season);

                if (car != null) {
                    p.media.put("c:" + x.constructorId, car);
                }
            }
        }

        return p;
    }

    private static RemoteViews build(Context context, widgetSnapshot s, int widthDp,
                                     int heightDp, int mode, Prepared p) {
        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_standings);
        boolean wide = widthDp >= 360;
        boolean small = widthDp < 240;
        String season = s == null ? "" : s.season;

        String after = s == null || s.standingsRound <= 0 ? season
                : context.getString(R.string.wsd_after_round, s.standingsRound);
        String title = context.getString(mode == DRIVERS
                ? R.string.wsd_label : R.string.wst_label)
                + (after.isEmpty() ? "" : " · " + after);

        v.setImageViewBitmap(R.id.ws_title, widgetGlyphs.fit(context, title,
                R.font.audiowide, 11, widthDp - 24));
        widgetGlyphs.tint(context, v, R.id.ws_title, R.color.widget_text_secondary);
        v.setContentDescription(R.id.ws_title, title);

        v.removeAllViews(R.id.ws_list);
        v.removeAllViews(R.id.ws_list_2);
        v.setViewVisibility(R.id.ws_list_2, View.GONE);

        List<widgetSnapshot.Standing> list = s == null ? null
                : mode == DRIVERS ? s.drivers : s.teams;

        if (list == null || list.isEmpty()) {
            v.setViewVisibility(R.id.ws_message, View.VISIBLE);
            v.setImageViewBitmap(R.id.ws_message, widgetGlyphs.text(context,
                    context.getString(s == null ? R.string.widget_loading : R.string.widget_no_data),
                    R.font.good_timing_bd, 14, widthDp - 24, 2, false));
            widgetGlyphs.tint(context, v, R.id.ws_message, R.color.widget_text);
            return v;
        }

        v.setViewVisibility(R.id.ws_message, View.GONE);

        int rowDp = small ? COMPACT_DP : CARD_DP;
        int fit = Math.max(1, (heightDp - CHROME_DP + GAP_DP) / (rowDp + GAP_DP));
        int columns = wide ? 2 : 1;
        int rows = Math.min(small ? 3 : wide ? MAX_ROWS : 5,
                Math.min(fit * columns, list.size()));
        int perColumn = wide ? (rows + 1) / 2 : rows;
        int columnDp = wide ? (widthDp - 24 - 6) / 2 : widthDp - 24;
        double leader = number(list.get(0).points);

        v.setViewVisibility(R.id.ws_list_2, wide && rows > perColumn ? View.VISIBLE : View.GONE);

        boolean medium = !small && !wide;

        for (int i = 0; i < rows; i++) {
            widgetSnapshot.Standing x = list.get(i);
            RemoteViews row = small
                    ? compact(context, x, i, mode, columnDp, leader, p)
                    : card(context, x, i, mode, columnDp, medium, leader, p);

            v.addView(i < perColumn ? R.id.ws_list : R.id.ws_list_2, row);
        }

        Intent open = new Intent(context, mode == DRIVERS
                ? driversStandingsActivity.class : teamsStandingsActivity.class)
                .putExtra("currentSeason", season);

        v.setOnClickPendingIntent(R.id.ws_root, widgetNavigation.open(context, open,
                mode == DRIVERS ? "standings/drivers" : "standings/teams", season));
        return v;
    }

    private static RemoteViews card(Context context, widgetSnapshot.Standing x, int index, int mode,
                                    int columnDp, boolean medium, double leader, Prepared p) {
        boolean drivers = mode == DRIVERS;
        RemoteViews c = new RemoteViews(context.getPackageName(), drivers
                ? R.layout.widget_standings_card_driver : R.layout.widget_standings_card_team);
        float density = context.getResources().getDisplayMetrics().density;

        int glow = glow(x.color);
        c.setInt(R.id.wsc_glow, "setColorFilter", glow);
        c.setImageViewBitmap(R.id.wsc_bar, p.bar(glow, percent(x, leader)));
        c.setImageViewBitmap(R.id.wsc_pos, widgetGlyphs.fit(context,
                String.valueOf(x.position), R.font.audiowide, 20, 26));

        Bitmap picture = p.media.get(drivers ? "p:" + x.label : "c:" + x.constructorId);
        int pictureId = drivers ? R.id.wsc_photo : R.id.wsc_car;

        c.setViewVisibility(pictureId, picture == null ? View.GONE : View.VISIBLE);

        if (picture != null) {
            c.setImageViewBitmap(pictureId, picture);
        }

        // 6 start margin + 26 place + 6 gap + 8 end margin
        int used = 6 + 26 + 6 + 8 + (picture == null ? 0
                : drivers ? PHOTO_DP : CAR_DP + 4);
        int textMax = Math.max(40, columnDp - used);
        String name = drivers && !x.familyName.isEmpty() ? x.familyName : shortTeam(x.label);

        Bitmap nameBitmap = widgetGlyphs.fit(context, name, R.font.good_timing_bd, 15, textMax);
        c.setImageViewBitmap(R.id.wsc_name, nameBitmap);
        c.setContentDescription(R.id.wsc_name, drivers ? name : x.label);

        if (drivers) {
            // medium: the team next to the surname, small and pale
            int teamMax = textMax - Math.round(nameBitmap.getWidth() / density) - 5;
            boolean team = medium && !x.teamName.isEmpty() && teamMax >= 30;

            c.setViewVisibility(R.id.wsc_team, team ? View.VISIBLE : View.GONE);

            if (team) {
                c.setImageViewBitmap(R.id.wsc_team, widgetGlyphs.fit(context,
                        "· " + shortTeam(x.teamName), R.font.good_timing_bd, 11, teamMax));
            }
        }

        // medium: the gap to the leader next to the points
        boolean gap = medium && index > 0;

        c.setViewVisibility(R.id.wsc_gap, gap ? View.VISIBLE : View.GONE);

        if (gap) {
            c.setImageViewBitmap(R.id.wsc_gap, widgetGlyphs.fit(context,
                    "−" + trim(leader - number(x.points)), R.font.audiowide, 11, 40));
        }

        c.setImageViewBitmap(R.id.wsc_pts, pointsLine(context, x.points, 16, 11,
                textMax - (gap ? 46 : 0)));

        PendingIntent tap = drivers ? p.taps.get(x.label) : null;

        if (tap != null) {
            c.setOnClickPendingIntent(R.id.wsc_root, tap);
        }

        return c;
    }

    private static RemoteViews compact(Context context, widgetSnapshot.Standing x, int index,
                                       int mode, int columnDp, double leader, Prepared p) {
        boolean drivers = mode == DRIVERS;
        RemoteViews c = new RemoteViews(context.getPackageName(), R.layout.widget_standings_compact);

        int glow = glow(x.color);
        c.setInt(R.id.wsk_glow, "setColorFilter", glow);
        c.setInt(R.id.wsk_accent, "setColorFilter", glow);
        c.setImageViewBitmap(R.id.wsk_bar, p.bar(glow, percent(x, leader)));
        c.setImageViewBitmap(R.id.wsk_pos, widgetGlyphs.fit(context,
                String.valueOf(x.position), R.font.audiowide, 16, 22));

        boolean gap = drivers && index > 0;
        c.setViewVisibility(R.id.wsk_gap, gap ? View.VISIBLE : View.GONE);

        if (gap) {
            c.setImageViewBitmap(R.id.wsk_gap, widgetGlyphs.fit(context,
                    "−" + trim(leader - number(x.points)), R.font.audiowide, 9, 44));
        }

        c.setImageViewBitmap(R.id.wsk_pts, widgetGlyphs.fit(context, x.points,
                R.font.audiowide, 14, 44));

        // 12 + 22 place + 6 gap + 44 points + 8 end margin
        int textMax = Math.max(40, columnDp - 92);
        String name = drivers ? x.label : shortTeam(x.label);

        c.setImageViewBitmap(R.id.wsk_name, widgetGlyphs.fit(context, name,
                R.font.good_timing_bd, 14, textMax));
        c.setContentDescription(R.id.wsk_name, x.label);

        PendingIntent tap = drivers ? p.taps.get(x.label) : null;

        if (tap != null) {
            c.setOnClickPendingIntent(R.id.wsk_root, tap);
        }

        return c;
    }

    /** The colour of the team for the glow, the strip and the mark: a missing one is light grey, a very dark one is lightened. */
    private static int glow(String color) {
        String hex = teamColors.normalize(color);
        int opaque = 0xFF000000 | (hex == null ? 0x9E9E9E : Color.parseColor(hex) & 0xFFFFFF);

        return ColorUtils.calculateLuminance(opaque) < 0.12
                ? ColorUtils.blendARGB(opaque, Color.WHITE, 0.3f) : opaque;
    }

    /** The share of the points of the leader, 0..100; any points show at least a mark. */
    private static int percent(widgetSnapshot.Standing x, double leader) {
        if (leader <= 0) {
            return 0;
        }

        double share = number(x.points) / leader;
        int value = (int) Math.round(Math.min(1.0, share) * 100);

        return share > 0 ? Math.max(1, value) : 0;
    }

    /** "709 points": the number big, the word smaller and paler, on one baseline. */
    private static Bitmap pointsLine(Context context, String points, float numberSp,
                                     float unitSp, int maxDp) {
        String unit = context.getResources().getQuantityString(
                R.plurals.wsd_points_unit, (int) Math.floor(number(points)));

        return widgetGlyphs.time(context, new String[]{points}, new String[]{unit},
                R.font.audiowide, numberSp, unitSp, Math.max(40, maxDp));
    }

    /** "RB F1 Team" is "RB", "Alpine F1 Team" is "Alpine": the short names keep the text from shrinking. */
    private static String shortTeam(String name) {
        String shorter = name.replaceAll("(?i)\\s+(F1 Team|Formula One Team|Racing|F1)$", "").trim();
        return shorter.isEmpty() ? name : shorter;
    }

    private static double number(String text) {
        try {
            return Double.parseDouble(text.trim());
        } catch (RuntimeException error) {
            return 0;
        }
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}