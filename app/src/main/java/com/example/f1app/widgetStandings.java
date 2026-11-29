package com.example.f1app;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class widgetStandings {

    static final int DRIVERS = 0;
    static final int TEAMS = 1;

    // 3 widths * 4 heights = 12 (RemoteViews accepts at most 16); the smallest width is below 179
    private static final int[] WIDTHS = {170, 240, 360};
    private static final int[] HEIGHTS = {110, 150, 190, 230};
    private static final int ROW_DP = 28;

    private widgetStandings() {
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Map<SizeF, RemoteViews> views = new LinkedHashMap<>();

            for (int w : WIDTHS) {
                for (int h : HEIGHTS) {
                    views.put(new SizeF(w, h), build(context, s, w, h, mode));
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

        manager.updateAppWidget(id, build(context, s, width, height, mode));
    }

    static RemoteViews previewViews(Context context, int mode) {
        return build(context, widgetSnapshotStore.load(context), 240, 230, mode);
    }

    private static RemoteViews build(Context context, widgetSnapshot s, int widthDp,
                                     int heightDp, int mode) {
        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_standings);
        boolean wide = widthDp >= 360;
        boolean small = widthDp < 240;
        String season = s == null ? "" : s.season;

        String title = context.getString(mode == DRIVERS
                ? R.string.ws_drivers_title : R.string.ws_teams_title)
                + (season.isEmpty() ? "" : " · " + season);

        v.setImageViewBitmap(R.id.ws_title, widgetGlyphs.fit(context, title,
                R.font.audiowide, 11, widthDp - 24));
        widgetGlyphs.tint(context, v, R.id.ws_title, R.color.widget_text_secondary);
        v.setContentDescription(R.id.ws_title, title);

        v.removeAllViews(R.id.ws_list);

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

        // padding 24 + the title 22; every row is 28dp
        int fits = Math.max(1, (heightDp - 24 - 22) / ROW_DP);
        int rows = Math.min(small ? 3 : 5, Math.min(fits, list.size()));
        double leader = number(list.get(0).points);

        for (int i = 0; i < rows; i++) {
            widgetSnapshot.Standing x = list.get(i);
            RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_standings_row);
            int nameMax = widthDp - 24 - 24 - 11 - 56 - (wide ? 52 : 0);

            row.setImageViewBitmap(R.id.wsr_pos, widgetGlyphs.fit(context,
                    String.valueOf(x.position), R.font.audiowide, 12, 24));
            widgetGlyphs.tint(context, row, R.id.wsr_pos, R.color.widget_text_secondary);

            row.setImageViewBitmap(R.id.wsr_name, widgetGlyphs.fit(context, x.label,
                    R.font.good_timing_bd, 14, Math.max(40, nameMax)));
            widgetGlyphs.tint(context, row, R.id.wsr_name, R.color.widget_text);
            row.setContentDescription(R.id.wsr_name, x.label);

            row.setImageViewBitmap(R.id.wsr_pts, widgetGlyphs.fit(context, x.points,
                    R.font.audiowide, 13, 56));
            widgetGlyphs.tint(context, row, R.id.wsr_pts, R.color.widget_text);

            String hex = teamColors.normalize(x.color);
            row.setInt(R.id.wsr_bar, "setBackgroundColor",
                    hex == null ? Color.GRAY : Color.parseColor(hex));

            boolean gap = wide && i > 0;
            row.setViewVisibility(R.id.wsr_gap, gap ? View.VISIBLE : View.GONE);

            if (gap) {
                String text = "−" + trim(leader - number(x.points));
                row.setImageViewBitmap(R.id.wsr_gap, widgetGlyphs.fit(context, text,
                        R.font.audiowide, 11, 48));
                widgetGlyphs.tint(context, row, R.id.wsr_gap, R.color.widget_text_secondary);
            }

            v.addView(R.id.ws_list, row);
        }

        Intent open = new Intent(context, mode == DRIVERS
                ? driversStandingsActivity.class : teamsStandingsActivity.class)
                .putExtra("currentSeason", season);

        v.setOnClickPendingIntent(R.id.ws_root, widgetNavigation.open(context, open,
                mode == DRIVERS ? "standings/drivers" : "standings/teams", season));
        return v;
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