package com.example.f1app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;

import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import android.graphics.RectF;

import java.util.HashSet;
import java.util.Set;

import java.util.Arrays;
import android.graphics.Path;

import android.appwidget.AppWidgetProviderInfo;
import android.widget.FrameLayout;
import androidx.annotation.RequiresApi;
import java.io.File;
import java.io.FileOutputStream;

final class widgetStandings {

    static final int DRIVERS = 0;
    static final int TEAMS = 1;
    private static final int MAX_ROWS = 10;

    // every entry is the smallest size at which the next row (or the footer) fits;
    // the launcher takes the biggest entry that fits into the widget. 16 is the limit of RemoteViews
    private static final int[][] SIZES = {
            {170, 162}, {170, 202}, {170, 242}, {170, 282}, {170, 322}, {170, 362},
            {240, 146}, {240, 198}, {240, 250}, {240, 302}, {240, 354},
            {360, 146}, {360, 198}, {360, 232}, {360, 284}, {360, 336}
    };

    private static final int SMALL_ROWS = 8;
    private static final int MEDIUM_ROWS = 6;

    private static final int CARD_DP = 48;
    private static final int COMPACT_DP = 36;
    private static final int GAP_DP = 4;
    // padding 24 + the title line and its margin 22
    private static final int CHROME_DP = 46;
    private static final int PHOTO_DP = 44;
    private static final int CAR_MEDIUM_DP = 56;
    // the logo box 22 + its end margin 10
    private static final int LOGO_BLOCK_DP = 32;
    private static final int RIGHT_DP = 58;
    private static final int FOOTER_DP = 28;
    private static final int FOOTER_GAP_DP = 6;

    // light and dark: the plate, its hairline, the texts, the strength of the glow of the team
    private static final int PLATE_LIGHT = 0xFFFFFFFF;
    private static final int PLATE_DARK = 0xFF1C1C21;
    private static final int EDGE_LIGHT = 0x1F000000;
    private static final int EDGE_DARK = 0x24FFFFFF;
    private static final int INK_LIGHT = 0xFF1C1C1E;
    private static final int INK_DARK = 0xFFFFFFFF;
    private static final int INK2_LIGHT = 0xFF6E6E73;
    private static final int INK2_DARK = 0x99FFFFFF;
    private static final int GLOW_LIGHT = 0x2B;
    private static final int GLOW_DARK = 0xD9;
    private static final int FOOTER_LIGHT = 0x1F0F172A;
    private static final int FOOTER_DARK = 0x1FFFFFFF;
    private static final int LIVE_LIGHT = 0xFFD50A00;
    private static final int LIVE_DARK = 0xFFFF3B30;

    // the left mark of a narrow plate: 4dp wide, the corner is the corner of the plate
    private static final int ACCENT_DP = 4;
    private static final int PLATE_RADIUS_DP = 12;
    private static final int CAR_INSET_DP = 5;
    private static final int EDGE_DP = 1;

    /** The car of the medium size: placed like centerCrop, faded on the left, cut by the right corners of the plate. */
    private static Bitmap carCard(Context context, Bitmap car) {
        float density = context.getResources().getDisplayMetrics().density;
        int w = Math.round(CAR_MEDIUM_DP * density);
        int h = Math.round(CARD_DP * density);
        int inset = Math.round(CAR_INSET_DP * density);
        float edge = EDGE_DP * density;
        float radius = PLATE_RADIUS_DP * density - edge;

        Bitmap placed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(placed);
        float areaH = h - 2f * inset;
        float scale = Math.max(w / (float) car.getWidth(), areaH / car.getHeight());
        float dw = car.getWidth() * scale;
        float dh = car.getHeight() * scale;
        float left = (w - dw) / 2f;
        float top = inset + (areaH - dh) / 2f;

        canvas.save();
        canvas.clipRect(0, inset, w, h - inset);
        canvas.drawBitmap(car, null, new RectF(left, top, left + dw, top + dh),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        canvas.restore();

        Bitmap faded = fadeLeft(placed, 0.35f);
        Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas out = new Canvas(result);
        out.drawBitmap(faded, 0, 0, null);

        // only the right corners are round: top-left, top-right, bottom-right, bottom-left
        Path path = new Path();
        path.addRoundRect(new RectF(0, edge, w - edge, h - edge),
                new float[]{0, 0, radius, radius, radius, radius, 0, 0}, Path.Direction.CW);

        Bitmap mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(Color.WHITE);
        new Canvas(mask).drawPath(path, fill);

        Paint dstIn = new Paint();
        dstIn.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        out.drawBitmap(mask, 0, 0, dstIn);
        mask.recycle();
        return result;
    }

    private static final int PHOTO_TOP_DP = 4;
    private static final int PHOTO_LIFT_DP = 3;
    private static final int PHOTO_FADE_DP = 8;

    /** The portrait of the medium size: starts 4dp from the top, melts into the plate at the bottom. */
    private static Bitmap photoCard(Context context, Bitmap photo) {
        float density = context.getResources().getDisplayMetrics().density;
        int w = Math.round(PHOTO_DP * density);
        int h = Math.round((CARD_DP - PHOTO_LIFT_DP) * density);
        int top = Math.round(PHOTO_TOP_DP * density);
        int fade = Math.round(PHOTO_FADE_DP * density);

        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        float scale = w / (float) photo.getWidth();

        canvas.drawBitmap(photo, null, new RectF(0, top, w, top + photo.getHeight() * scale),
                new Paint(Paint.FILTER_BITMAP_FLAG));

        Paint melt = new Paint();
        melt.setShader(new LinearGradient(0, h - fade, 0, h, 0xFF000000, 0x00000000,
                Shader.TileMode.CLAMP));
        melt.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        canvas.drawRect(0, 0, w, h, melt);
        return out;
    }


    private static final Map<String, Integer> BRAND = new HashMap<>();

    static {
        BRAND.put("mercedes", 0xFF27F4D2);
        BRAND.put("ferrari", 0xFFE80020);
        BRAND.put("red_bull", 0xFF3671C6);
        BRAND.put("mclaren", 0xFFFF8000);
        BRAND.put("aston_martin", 0xFF229971);
        BRAND.put("alpine", 0xFF0093CC);
        BRAND.put("williams", 0xFF64C4FF);
        BRAND.put("rb", 0xFF6692FF);
        BRAND.put("haas", 0xFFB6BABD);
        BRAND.put("sauber", 0xFF52E252);
    }

    // a plate is dark: a colour that is darker than this does not read as a gradient
    private static final float MIN_GLOW_LUMINANCE = 0.16f;

    /** The colour the gradient of a plate starts with, for the teams whose own colour is too dark to read. */
    private static final Map<String, Integer> GRADIENT = new HashMap<>();

    static {
        GRADIENT.put("red_bull", 0xFF3A6BF0);
        GRADIENT.put("rb", 0xFF2B64E8);
        GRADIENT.put("racing_bulls", 0xFF2B64E8);
        GRADIENT.put("alpine", 0xFF009CE0);
    }
    /** Teams whose logo file brings its own square background: a rounded badge, no plate. */
    private static final Set<String> BADGE = new HashSet<>(
            Arrays.asList("rb", "racing_bulls", "aston_martin"));


    private widgetStandings() {
    }

    /**
     * Everything the sizes share: the pictures, the taps and the texts. The same Bitmap
     * goes to every size and is counted once by the limit of the memory of RemoteViews.
     */
    private static final class Prepared {
        final Map<String, Bitmap> media = new HashMap<>();
        final Map<String, PendingIntent> taps = new HashMap<>();
        private final Map<String, Bitmap> texts = new HashMap<>();
        /** Logos that already have their own background: they get no plate behind them. */
        final Set<String> boxed = new HashSet<>();

        /** The mark on the left of a narrow plate: one white Bitmap, painted by the colour of the team. */
        Bitmap accent;

        private final Map<String, Bitmap> positions = new HashMap<>();

        /** The place of a row: tabular digits, so that 1 is as wide as 2. */
        Bitmap position(Context context, int value, float sp, int columnDp) {
            String key = value + "|" + sp + "|" + columnDp;
            Bitmap bitmap = positions.get(key);

            if (bitmap == null) {
                bitmap = tabularDigits(context, String.valueOf(value), R.font.audiowide, sp, columnDp);
                positions.put(key, bitmap);
            }

            return bitmap;
        }


        Bitmap fit(Context context, String text, int font, float sp, int maxDp) {
            String key = font + "|" + sp + "|" + maxDp + "|" + text;
            Bitmap bitmap = texts.get(key);

            if (bitmap == null) {
                bitmap = widgetGlyphs.fit(context, text, font, sp, maxDp);
                texts.put(key, bitmap);
            }

            return bitmap;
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
        boolean night = isNight(context, false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (SIZES.length > 16) {
                throw new IllegalStateException("RemoteViews accepts at most 16 size variants");
            }

            Map<SizeF, RemoteViews> views = new LinkedHashMap<>();

            for (int[] size : SIZES) {
                views.put(new SizeF(size[0], size[1]),
                        build(context, s, size[0], size[1], mode, prepared, night));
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

        manager.updateAppWidget(id, build(context, s, width, height, mode, prepared, night));
    }

    static RemoteViews previewViews(Context context, int mode) {
        widgetSnapshot s = widgetSnapshotStore.load(context);
        return build(context, s, 275, 250, mode, prepare(context, s, mode),
                isNight(context, true));
    }

    /** The widget is drawn by the launcher: the theme of the system decides, not the one of the app. */
    private static boolean isNight(Context context, boolean preview) {
        int mode = preview
                ? context.getResources().getConfiguration().uiMode
                : Resources.getSystem().getConfiguration().uiMode;

        return (mode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static Prepared prepare(Context context, widgetSnapshot s, int mode) {
        Prepared p = new Prepared();
        p.accent = accentBitmap(context);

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
                    p.media.put("pm:" + x.label, photoCard(context, photo));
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
                    // the nose of the car melts away into the plate
                    p.media.put("c:" + x.constructorId, carCard(context, car));
                }

                Bitmap logo = widgetTeamLogo.load(context, x.constructorId);

                if (logo != null) {
                    if (BADGE.contains(x.constructorId.toLowerCase(Locale.ROOT))) {
                        logo = rounded(logo);
                        p.boxed.add(x.constructorId);
                    }
                } else if (!x.constructorId.isEmpty()) {
                    logo = initialsBadge(context, x);
                    p.boxed.add(x.constructorId);
                }

                if (logo != null) {
                    p.media.put("l:" + x.constructorId, logo);
                }

                if (!x.constructorId.isEmpty()) {
                    Intent open = new Intent(context, teamPageActivity.class)
                            .putExtra("teamId", x.constructorId)
                            .putExtra("teamName", x.label)
                            .putExtra("currentSeason", s.season);

                    p.taps.put("t:" + x.constructorId, widgetNavigation.open(context, open,
                            "team/" + x.constructorId, s.season));
                }
            }
        }

        return p;
    }

    /** A rounded badge of the team colour with two letters: shown while the logo is missing. */
    private static Bitmap initialsBadge(Context context, widgetSnapshot.Standing x) {
        float density = context.getResources().getDisplayMetrics().density;
        int size = Math.round(22 * density);
        String letters = x.label.replaceAll("[^\\p{L}]", "");
        letters = letters.length() > 2 ? letters.substring(0, 2) : letters;

        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(0xFF000000 | teamColor(x));
        canvas.drawRoundRect(new RectF(0, 0, size, size), 6 * density, 6 * density, fill);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(10 * density);
        text.setFakeBoldText(true);
        canvas.drawText(letters.toUpperCase(Locale.ROOT), size / 2f,
                size / 2f - (text.ascent() + text.descent()) / 2f, text);
        return bitmap;
    }

    /**
     * The left slice of the rounded plate: the corners on the left follow the plate, the right side is
     * straight. The rounded rectangle is wider than the Bitmap, so the Bitmap cuts it by a straight line.
     */
    private static Bitmap accentBitmap(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.max(1, Math.round(ACCENT_DP * density));
        int height = Math.round(COMPACT_DP * density);
        float radius = PLATE_RADIUS_DP * density;

        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Path path = new Path();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        path.addRoundRect(new RectF(0, 0, width + 2 * radius, height), radius, radius,
                Path.Direction.CW);
        paint.setColor(Color.WHITE);
        new Canvas(bitmap).drawPath(path, paint);
        return bitmap;
    }

    /** The lineup of the team: two drivers. */
    private static String actualLineup(String lineup) {
        if (lineup == null || lineup.isEmpty()) {
            return "";
        }

        String[] names = lineup.split("\\s*·\\s*");
        return names.length <= 2 ? lineup : names[0] + " · " + names[1];
    }

    /** The biggest size from maxSp down to minSp at which every text fits. */
    private static float fitSize(Context context, List<String> texts, int fontRes, float maxSp,
                                 float minSp, int maxDp) {
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Typeface typeface = null;

        try {
            typeface = ResourcesCompat.getFont(context, fontRes);
        } catch (RuntimeException ignored) {
            // the system font stays
        }

        if (typeface != null) {
            paint.setTypeface(typeface);
        }

        float maxPx = maxDp * metrics.density;

        for (float sp = maxSp; sp >= minSp; sp -= 0.5f) {
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics));
            boolean fits = true;

            for (String text : texts) {
                if (paint.measureText(text) > maxPx) {
                    fits = false;
                    break;
                }
            }

            if (fits) {
                return sp;
            }
        }

        return minSp;
    }



    private static RemoteViews build(Context context, widgetSnapshot s, int widthDp,
                                     int heightDp, int mode, Prepared p, boolean night) {
        long now = System.currentTimeMillis();
        boolean wide = widthDp >= 360;
        boolean small = widthDp < 240;
        boolean drivers = mode == DRIVERS;
        RemoteViews v = new RemoteViews(context.getPackageName(),
                wide ? R.layout.widget_standings_wide : R.layout.widget_standings);
        String season = s == null ? "" : s.season;

        String after = s == null || s.standingsRound <= 0 ? season
                : context.getString(R.string.wsd_after_round, s.standingsRound);
        String title = context.getString(drivers ? R.string.wsd_label : R.string.wst_label)
                + (after.isEmpty() ? "" : " · " + after);

        v.setImageViewBitmap(R.id.ws_title, widgetGlyphs.fit(context, title,
                R.font.audiowide, 11, widthDp - 24));
        widgetGlyphs.tint(context, v, R.id.ws_title, R.color.widget_text_secondary);
        v.setContentDescription(R.id.ws_title, title);

        v.removeAllViews(R.id.ws_list);
        v.removeAllViews(R.id.ws_list_2);
        v.setViewVisibility(R.id.ws_list_2, View.GONE);

        if (wide) {
            v.setViewVisibility(R.id.ws_footer, View.GONE);
        }

        List<widgetSnapshot.Standing> list = s == null ? null : drivers ? s.drivers : s.teams;

        if (list == null || list.isEmpty()) {
            v.setViewVisibility(R.id.ws_message, View.VISIBLE);
            v.setImageViewBitmap(R.id.ws_message, widgetGlyphs.text(context,
                    context.getString(s == null ? R.string.wsd_loading : R.string.widget_no_data),
                    R.font.good_timing_bd, 14, widthDp - 24, 2, false));
            widgetGlyphs.tint(context, v, R.id.ws_message, R.color.widget_text);
            return v;
        }

        v.setViewVisibility(R.id.ws_message, View.GONE);

        // as many rows as the height gives: no empty hole under the last place
        int rowDp = small ? COMPACT_DP : CARD_DP;
        int step = rowDp + GAP_DP;
        // the height the rows may take; a row costs its height and the gap under it
        int free = heightDp - CHROME_DP + GAP_DP;
        int rows;
        int perColumn;
        boolean footer = false;

        if (wide) {
            boolean race = hasRace(s, now);
            int byHeight = Math.max(1, free / step);
            int withFooter = (free - FOOTER_DP - FOOTER_GAP_DP) / step;
            // the footer wins when it leaves at least three rows in a column
            int per = race && withFooter >= 3 ? withFooter : byHeight;

            rows = Math.min(MAX_ROWS, Math.min(per * 2, list.size()));
            perColumn = (rows + 1) / 2;
            footer = race && free - perColumn * step >= FOOTER_DP + FOOTER_GAP_DP;
        } else {
            int fit = Math.max(1, free / step);

            rows = Math.min(small ? SMALL_ROWS : MEDIUM_ROWS, Math.min(fit, list.size()));
            perColumn = rows;
        }

        android.util.Log.d("WidgetRows", (drivers ? "drivers " : "teams ") + widthDp + "x" + heightDp
                + " rows=" + rows + " perColumn=" + perColumn + " footer=" + footer);

        int columnDp = wide ? (widthDp - 24 - 6) / 2 : widthDp - 24;
        double leader = number(list.get(0).points);

        v.setViewVisibility(R.id.ws_list_2, wide && rows > perColumn ? View.VISIBLE : View.GONE);

        // one size of the names for the whole column: the longest name decides
        List<String> names = new ArrayList<>();

        for (int i = 0; i < rows; i++) {
            names.add(nameOf(list.get(i), drivers, small));
        }

        // the narrow names are as big as the codes of the drivers
        float maxSp = small ? 14f : wide ? 15f : 16f;
        float nameSp = commonSize(context, names, R.font.good_timing_bd, maxSp,
                nameBudget(small, wide, drivers, columnDp));

        float subSp = 11f;

        if (!small && !wide && !drivers) {
            List<String> lines = new ArrayList<>();

            for (int i = 0; i < rows; i++) {
                lines.add(lineupCodes(s, list.get(i).lineup));
            }

            subSp = fitSize(context, lines, R.font.good_timing_bd, 13f, 10f,
                    nameBudget(false, false, false, columnDp));
        }


        for (int i = 0; i < rows; i++) {
            widgetSnapshot.Standing x = list.get(i);
            RemoteViews row = small
                    ? compact(context, x, i, mode, columnDp, leader, nameSp, p, night)
                    : wide
                    ? wideCard(context, x, mode, columnDp, nameSp, p, night)
                    : medium(context, s, x, i, mode, columnDp, leader, nameSp, subSp, p, night);
            int target = i < perColumn ? R.id.ws_list : R.id.ws_list_2;

            v.addView(target, row);
        }

        if (wide && footer) {
            drawFooter(context, v, s, widthDp, p, night);
        }

        Intent open = new Intent(context, drivers
                ? driversStandingsActivity.class : teamsStandingsActivity.class)
                .putExtra("currentSeason", season);

        v.setOnClickPendingIntent(R.id.ws_root, widgetNavigation.open(context, open,
                drivers ? "standings/drivers" : "standings/teams", season));
        return v;
    }

    /** The race of the snapshot is known and is not over yet. */
    private static boolean hasRace(widgetSnapshot s, long now) {
        return s != null && !s.raceName.isEmpty() && !s.sessions.isEmpty()
                && s.sessions.get(s.sessions.size() - 1).end > now;
    }

    /** The footer of the wide size: "Next: Abu Dhabi Grand Prix" on the left, "6 Dec ›" on the right. */
    private static void drawFooter(Context context, RemoteViews v, widgetSnapshot s, int widthDp,
                                   Prepared p, boolean night) {
        float density = context.getResources().getDisplayMetrics().density;
        String race = predictionRaceNameFormatter.getName(context, s.raceName);
        String text = context.getString(R.string.wsd_next_race, race);
        long start = s.sessions.get(s.sessions.size() - 1).start;
        String date = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(start)).replace(".", "") + "  ›";

        v.setViewVisibility(R.id.ws_footer, View.VISIBLE);
        ink(v, R.id.ws_footer_bg, FOOTER_LIGHT, FOOTER_DARK, night);
        ink(v, R.id.ws_footer_dot, LIVE_LIGHT, LIVE_DARK, night);

        Bitmap dateBitmap = p.fit(context, date, R.font.good_timing_bd, 11, 90);
        int dateDp = Math.round(dateBitmap.getWidth() / density);

        // 24 padding of the widget + 20 padding of the footer + 13 dot + 8 gap before the date
        int textMax = Math.max(60, widthDp - 24 - 20 - 13 - 8 - dateDp);

        v.setImageViewBitmap(R.id.ws_footer_date, dateBitmap);
        ink(v, R.id.ws_footer_date, INK2_LIGHT, INK2_DARK, night);
        v.setImageViewBitmap(R.id.ws_footer_text,
                p.fit(context, text, R.font.good_timing_bd, 11, textMax));
        ink(v, R.id.ws_footer_text, INK_LIGHT, INK_DARK, night);
        v.setContentDescription(R.id.ws_footer, text + ", " + date);

        PendingIntent open = widgetNextRace.openRace(context, s);

        if (open != null) {
            v.setOnClickPendingIntent(R.id.ws_footer, open);
        }
    }

    /** Every digit stands in a cell as wide as the widest digit of the font; the whole number shrinks to fit. */
    private static Bitmap tabularDigits(Context context, String digits, int fontRes, float sp,
                                        int maxDp) {
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Typeface typeface = null;

        try {
            typeface = ResourcesCompat.getFont(context, fontRes);
        } catch (RuntimeException ignored) {
            // the system font stays
        }

        if (typeface != null) {
            paint.setTypeface(typeface);
        }

        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);

        if (digits.length() > 1) {
            // two digits: the natural spacing of the font, centred; the size shrinks to the column
            float natural = sp;
            float maxWidth = maxDp * metrics.density;

            while (natural > sp * 0.6f) {
                paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, natural, metrics));

                if (paint.measureText(digits) <= maxWidth) {
                    break;
                }

                natural -= 1f;
            }

            Paint.FontMetrics fm = paint.getFontMetrics();
            int w = Math.max(1, (int) Math.ceil(paint.measureText(digits)));
            int h = (int) Math.ceil(fm.descent - fm.ascent) + 2;
            Bitmap single = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            new Canvas(single).drawText(digits, w / 2f, -fm.ascent + 1, paint);
            return single;
        }

        float maxPx = maxDp * metrics.density;
        float size = sp;
        float cell;

        while (true) {
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, metrics));
            cell = 0;

            for (char digit = '0'; digit <= '9'; digit++) {
                cell = Math.max(cell, paint.measureText(String.valueOf(digit)));
            }

            if (cell * digits.length() <= maxPx || size <= sp * 0.6f) {
                break;
            }

            size -= 1f;
        }

        Paint.FontMetrics m = paint.getFontMetrics();
        int width = (int) Math.ceil(cell * digits.length());
        int height = (int) Math.ceil(m.descent - m.ascent) + 2;
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, width), height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float baseline = -m.ascent + 1;

        for (int i = 0; i < digits.length(); i++) {
            canvas.drawText(String.valueOf(digits.charAt(i)), cell * i + cell / 2, baseline, paint);
        }

        return bitmap;
    }

    private static String nameOf(widgetSnapshot.Standing x, boolean drivers, boolean small) {
        if (small) {
            return drivers ? x.label : compactTeam(x.label);
        }

        return drivers && !x.familyName.isEmpty() ? x.familyName : shortTeam(x.label);
    }

    /** The shortest honest name of a team for the narrow widget. */
    private static String compactTeam(String name) {
        String shorter = shortTeam(name);

        switch (shorter.toLowerCase(Locale.ROOT)) {
            case "aston martin":
                return "Aston";
            case "racing bulls":
            case "visa cash app rb":
                return "RB";
            case "red bull racing":
                return "Red Bull";
            default:
                return shorter;
        }
    }

    /** The room of a name in the size, as if the picture is always there. */
    private static int nameBudget(boolean small, boolean wide, boolean drivers, int columnDp) {
        if (small) {
            // 10 + 18 place + 4 gap + 36 points + 6 end margin
            return Math.max(40, columnDp - 74);
        }

        if (wide) {
            return Math.max(40, columnDp - (6 + 24 + 6 + 6)
                    - (drivers ? PHOTO_DP : LOGO_BLOCK_DP));
        }

        return Math.max(48, columnDp - (6 + 22 + 6 + 6 + RIGHT_DP + 10) -
                - (drivers ? PHOTO_DP : CAR_MEDIUM_DP));
    }

    /** The biggest size, not above the maximum, at which every name fits into the room. */
    private static float commonSize(Context context, List<String> names, int fontRes,
                                    float maxSp, int maxDp) {
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Typeface typeface = null;

        try {
            typeface = ResourcesCompat.getFont(context, fontRes);
        } catch (RuntimeException ignored) {
            // the system font stays
        }

        if (typeface != null) {
            paint.setTypeface(typeface);
        }

        float maxPx = maxDp * metrics.density;

        for (float sp = maxSp; sp > maxSp * 0.6f; sp -= 1f) {
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics));
            boolean fits = true;

            for (String name : names) {
                if (paint.measureText(name) > maxPx) {
                    fits = false;
                    break;
                }
            }

            if (fits) {
                return sp;
            }
        }

        return maxSp * 0.6f;
    }

    /** Medium, one column: the name and the team (or the lineup) on the left, the points and the gap on the right. */
    private static RemoteViews medium(Context context, widgetSnapshot s,
                                      widgetSnapshot.Standing x, int index,
                                      int mode, int columnDp, double leader, float nameSp,
                                      float subSp, Prepared p, boolean night) {
        boolean drivers = mode == DRIVERS;
        RemoteViews c = new RemoteViews(context.getPackageName(), drivers
                ? R.layout.widget_standings_driver_medium : R.layout.widget_standings_team_medium);

        plate(c, R.id.wsc_base, R.id.wsc_glow, R.id.wsc_edge, glow(x), night);
        c.setImageViewBitmap(R.id.wsc_pos, p.position(context, x.position, 20, 22));
        ink(c, R.id.wsc_pos, INK_LIGHT, INK_DARK, night);

        Bitmap picture = p.media.get(drivers ? "pm:" + x.label : "c:" + x.constructorId);
        int pictureId = drivers ? R.id.wsc_photo : R.id.wsc_car;

        c.setViewVisibility(pictureId, picture == null ? View.GONE : View.VISIBLE);

        if (picture != null) {
            c.setImageViewBitmap(pictureId, picture);
        }

        // 6 + 26 + 6 left, 6 between the columns, the right column, 10 end margin, the picture
        int used = 6 + 22 + 6 + 6 + RIGHT_DP + 10
                + (picture == null ? 0 : drivers ? PHOTO_DP : CAR_MEDIUM_DP);
        int leftMax = Math.max(48, columnDp - used);

        String name = nameOf(x, drivers, false);
        String sub = drivers ? shortTeam(x.teamName) : lineupCodes(s, x.lineup);

        c.setImageViewBitmap(R.id.wsc_name, p.fit(context, name, R.font.good_timing_bd, nameSp, leftMax));
        ink(c, R.id.wsc_name, INK_LIGHT, INK_DARK, night);
        c.setContentDescription(R.id.wsc_root, x.position + ". " + name + ", " + x.points);

        c.setViewVisibility(R.id.wsc_sub, sub.isEmpty() ? View.GONE : View.VISIBLE);

        if (!sub.isEmpty()) {
            c.setImageViewBitmap(R.id.wsc_sub, p.fit(context, sub, R.font.good_timing_bd,
                    drivers ? 11 : subSp, leftMax));
            ink(c, R.id.wsc_sub, drivers ? INK2_LIGHT : INK_LIGHT, drivers ? INK2_DARK : INK_DARK, night);
        }

        c.setImageViewBitmap(R.id.wsc_num, p.fit(context, x.points, R.font.audiowide, 20, RIGHT_DP));
        ink(c, R.id.wsc_num, INK_LIGHT, INK_DARK, night);

        String note = note(context, x, index, leader);

        c.setViewVisibility(R.id.wsc_note, note.isEmpty() ? View.GONE : View.VISIBLE);

        if (!note.isEmpty()) {
            c.setImageViewBitmap(R.id.wsc_note, p.fit(context, note, R.font.good_timing_bd, 11, RIGHT_DP));
            ink(c, R.id.wsc_note, INK2_LIGHT, INK2_DARK, night);
        }

        tap(c, R.id.wsc_root, drivers ? p.taps.get(x.label) : p.taps.get("t:" + x.constructorId));
        return c;
    }

    /** Wide, two columns: the name over the big number; a driver has the photo, a team has the logo. */
    private static RemoteViews wideCard(Context context, widgetSnapshot.Standing x, int mode,
                                        int columnDp, float nameSp, Prepared p, boolean night) {
        boolean drivers = mode == DRIVERS;
        RemoteViews c = new RemoteViews(context.getPackageName(), drivers
                ? R.layout.widget_standings_driver_wide : R.layout.widget_standings_team_wide);

        plate(c, R.id.wsc_base, R.id.wsc_glow, R.id.wsc_edge, glow(x), night);

        c.setImageViewBitmap(R.id.wsc_pos, p.position(context, x.position, 20, 24));
        ink(c, R.id.wsc_pos, INK_LIGHT, INK_DARK, night);

        int pictureDp = 0;

        if (drivers) {
            Bitmap photo = p.media.get("pm:" + x.label);

            c.setViewVisibility(R.id.wsc_photo, photo == null ? View.GONE : View.VISIBLE);

            if (photo != null) {
                c.setImageViewBitmap(R.id.wsc_photo, photo);
                pictureDp = PHOTO_DP;
            }
        } else {
            Bitmap logo = p.media.get("l:" + x.constructorId);

            c.setViewVisibility(R.id.wsc_logo_box, logo == null ? View.GONE : View.VISIBLE);

            if (logo != null) {
                boolean boxed = p.boxed.contains(x.constructorId);

                c.setViewVisibility(R.id.wsc_logo, boxed ? View.GONE : View.VISIBLE);
                c.setViewVisibility(R.id.wsc_logo_full, boxed ? View.VISIBLE : View.GONE);
                c.setImageViewBitmap(boxed ? R.id.wsc_logo_full : R.id.wsc_logo, logo);
                logoPlate(c, R.id.wsc_logo_plate, x.constructorId, teamColor(x), boxed, night);
                pictureDp = LOGO_BLOCK_DP;
            }
        }

        // 6 + 26 + 6 left, 6 between the text and the picture
        int textMax = Math.max(40, columnDp - (6 + 24 + 6 + 6) - pictureDp);
        String name = nameOf(x, drivers, false);

        c.setImageViewBitmap(R.id.wsc_name, p.fit(context, name, R.font.good_timing_bd, nameSp, textMax));
        ink(c, R.id.wsc_name, INK_LIGHT, INK_DARK, night);
        c.setContentDescription(R.id.wsc_root, x.position + ". " + name + ", " + x.points);

        c.setImageViewBitmap(R.id.wsc_num, p.fit(context, x.points, R.font.audiowide, 18, textMax));
        ink(c, R.id.wsc_num, INK_LIGHT, INK_DARK, night);

        tap(c, R.id.wsc_root, drivers ? p.taps.get(x.label) : p.taps.get("t:" + x.constructorId));
        return c;
    }

    /** Narrow: the place, the name, the points and under them the gap to the leader. */
    private static RemoteViews compact(Context context, widgetSnapshot.Standing x, int index,
                                       int mode, int columnDp, double leader, float nameSp,
                                       Prepared p, boolean night) {
        boolean drivers = mode == DRIVERS;
        RemoteViews c = new RemoteViews(context.getPackageName(), R.layout.widget_standings_compact);
        int team = glow(x);

        plate(c, R.id.wsk_base, R.id.wsk_glow, R.id.wsk_edge, team, night);
        c.setImageViewBitmap(R.id.wsk_accent, p.accent);
        c.setInt(R.id.wsk_accent, "setColorFilter", team);
        c.setImageViewBitmap(R.id.wsk_pos, p.position(context, x.position, 16, 18));
        ink(c, R.id.wsk_pos, INK_LIGHT, INK_DARK, night);

        boolean gap = drivers && index > 0;
        c.setViewVisibility(R.id.wsk_gap, gap ? View.VISIBLE : View.GONE);

        if (gap) {
            c.setImageViewBitmap(R.id.wsk_gap, p.fit(context,
                    "−" + trim(leader - number(x.points)), R.font.audiowide, 9, 36));
            ink(c, R.id.wsk_gap, INK2_LIGHT, INK2_DARK, night);
        }

        c.setImageViewBitmap(R.id.wsk_pts, p.fit(context, x.points, R.font.audiowide, 14, 36));
        ink(c, R.id.wsk_pts, INK_LIGHT, INK_DARK, night);

        String name = nameOf(x, drivers, true);

        c.setImageViewBitmap(R.id.wsk_name, p.fit(context, name, R.font.good_timing_bd, nameSp,
                Math.max(40, columnDp - 74)));
        ink(c, R.id.wsk_name, INK_LIGHT, INK_DARK, night);
        c.setContentDescription(R.id.wsk_root, x.position + ". " + name + ", " + x.points);

        tap(c, R.id.wsk_root, drivers ? p.taps.get(x.label) : p.taps.get("t:" + x.constructorId));
        return c;
    }

    private static void tap(RemoteViews v, int id, PendingIntent tap) {
        if (tap != null) {
            v.setOnClickPendingIntent(id, tap);
        }
    }

    /** "Antonelli · Russell" becomes "ANT · RUS": the codes of the table of the drivers. */
    private static String lineupCodes(widgetSnapshot s, String lineup) {
        String shown = actualLineup(lineup);

        if (shown.isEmpty()) {
            return "";
        }

        StringBuilder out = new StringBuilder();

        for (String family : shown.split("\\s*·\\s*")) {
            String code = null;

            for (widgetSnapshot.Standing d : s.drivers) {
                if (d.familyName.equalsIgnoreCase(family) && !d.label.isEmpty()) {
                    code = d.label;
                    break;
                }
            }

            if (code == null) {
                code = Normalizer.normalize(family, Normalizer.Form.NFD)
                        .replaceAll("\\p{M}+", "").replaceAll("[^A-Za-z]", "")
                        .toUpperCase(Locale.ROOT);
                code = code.length() > 3 ? code.substring(0, 3) : code;
            }

            if (out.length() > 0) {
                out.append(" · ");
            }

            out.append(code);
        }

        return out.toString();
    }

    /** Colours the plate by the theme: white or graphite, a hairline and the glow of the team, equal for all places. */
    private static void plate(RemoteViews v, int base, int glow, int edge, int team,
                              boolean night) {
        ink(v, base, PLATE_LIGHT, PLATE_DARK, night);
        ink(v, edge, EDGE_LIGHT, EDGE_DARK, night);
        ink(v, glow, withAlpha(team, GLOW_LIGHT), withAlpha(team, GLOW_DARK), night);
    }

    /**
     * The plate behind a logo. The light logos of some teams are made for a dark background and get
     * the colour of the team; the others get nothing on a light plate and a pale wash on a graphite one.
     * A logo with its own background has no plate.
     */
    private static void logoPlate(RemoteViews v, int id, String teamId, int team, boolean boxed,
                                  boolean night) {
        if (boxed) {
            v.setViewVisibility(id, View.GONE);
            return;
        }

        v.setViewVisibility(id, View.VISIBLE);

        if (widgetTeamLogo.needsPlate(teamId)) {
            ink(v, id, 0xFF000000 | team, 0xFF000000 | team, night);
        } else {
            ink(v, id, widgetTeamLogo.TILE_LIGHT, widgetTeamLogo.TILE_DARK, night);
        }
    }

    /** The corner is 6dp of the 22dp badge: 0.27 of the side. */
    private static Bitmap rounded(Bitmap source) {
        int w = source.getWidth();
        int h = source.getHeight();
        float radius = Math.min(w, h) * 0.27f;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        canvas.drawRoundRect(new RectF(0, 0, w, h), radius, radius, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(source, 0, 0, paint);
        return out;
    }

    /**
     * Colours a white picture with its own alpha. Android 12 and newer keep both values and switch
     * them by the theme; the older ones get the value of the theme that is on now.
     */
    private static void ink(RemoteViews v, int id, int light, int dark, boolean night) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            v.setColorStateList(id, "setImageTintList",
                    ColorStateList.valueOf(light), ColorStateList.valueOf(dark));
            return;
        }

        int color = night ? dark : light;

        v.setInt(id, "setColorFilter", color | 0xFF000000);
        v.setInt(id, "setImageAlpha", Color.alpha(color));
    }

    private static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0xFFFFFF);
    }

    /** The right column of the medium plate: the wins of the leader, the gap to the leader for the others. */
    private static String note(Context context, widgetSnapshot.Standing x, int index, double leader) {
        if (index == 0) {
            int wins = (int) number(x.wins);

            return wins > 0
                    ? context.getResources().getQuantityString(R.plurals.wsd_wins, wins, wins) : "";
        }

        return context.getString(R.string.wsd_gap, trim(leader - number(x.points)));
    }

    /**
     * The colour of the team. A missing or almost colourless one is replaced by the colour
     * of the brand; a very dark one is lightened.
     */
    private static int teamColor(widgetSnapshot.Standing x) {
        Integer brand = BRAND.get(x.constructorId.toLowerCase(Locale.ROOT));
        String hex = teamColors.normalize(x.color);

        if (hex == null) {
            return brand != null ? brand : 0xFF9E9E9E;
        }

        int opaque = 0xFF000000 | (Color.parseColor(hex) & 0xFFFFFF);
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(opaque, hsl);

        if (brand != null && hsl[1] < 0.2f) {
            return brand;
        }

        return ColorUtils.calculateLuminance(opaque) < 0.12
                ? ColorUtils.blendARGB(opaque, Color.WHITE, 0.3f) : opaque;
    }

    /** The colour of the gradient of a plate: the colour of the team, lifted until it reads. */
    private static int glow(widgetSnapshot.Standing x) {
        Integer own = GRADIENT.get(x.constructorId.toLowerCase(Locale.ROOT));

        return lift(own != null ? own : teamColor(x));
    }

    /** A colour that is too dark gets lighter and more saturated; its hue stays. */
    private static int lift(int color) {
        if (ColorUtils.calculateLuminance(color) >= MIN_GLOW_LUMINANCE) {
            return color;
        }

        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color, hsl);

        if (hsl[1] > 0.15f) {
            hsl[1] = Math.max(hsl[1], 0.6f);
        }

        int lifted = color;

        while (hsl[2] < 0.8f && ColorUtils.calculateLuminance(lifted) < MIN_GLOW_LUMINANCE) {
            hsl[2] += 0.03f;
            lifted = ColorUtils.HSLToColor(hsl);
        }

        return lifted;
    }

    /** The left part of the picture melts into the plate. */
    private static Bitmap fadeLeft(Bitmap source, float share) {
        Bitmap out = Bitmap.createBitmap(source.getWidth(), source.getHeight(),
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);

        canvas.drawBitmap(source, 0, 0, null);

        Paint mask = new Paint();
        mask.setShader(new LinearGradient(0, 0, source.getWidth() * share, 0,
                Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP));
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        canvas.drawRect(0, 0, source.getWidth(), source.getHeight(), mask);
        return out;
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

    private static widgetSnapshot previewSnapshot(Context context) {
        widgetSnapshot s = widgetSnapshotStore.load(context);

        return s != null && !s.drivers.isEmpty() && !s.teams.isEmpty() ? s : demoSnapshot();
    }

    /** Placeholder numbers for a phone that has not loaded the data yet. */
    private static widgetSnapshot demoSnapshot() {
        widgetSnapshot s = new widgetSnapshot();
        s.season = "2026";
        s.standingsRound = 10;

        Object[][] drivers = {
                {"ANT", "Antonelli", "mercedes", "Mercedes", "#27F4D2", "156"},
                {"RUS", "Russell", "mercedes", "Mercedes", "#27F4D2", "141"},
                {"VER", "Verstappen", "red_bull", "Red Bull", "#3671C6", "128"},
                {"NOR", "Norris", "mclaren", "McLaren", "#FF8000", "117"},
                {"LEC", "Leclerc", "ferrari", "Ferrari", "#E80020", "104"}
        };

        for (int i = 0; i < drivers.length; i++) {
            widgetSnapshot.Standing x = new widgetSnapshot.Standing();
            x.position = i + 1;
            x.label = (String) drivers[i][0];
            x.familyName = (String) drivers[i][1];
            x.constructorId = (String) drivers[i][2];
            x.teamName = (String) drivers[i][3];
            x.color = (String) drivers[i][4];
            x.points = (String) drivers[i][5];
            s.drivers.add(x);
        }

        Object[][] teams = {
                {"Mercedes", "mercedes", "#27F4D2", "297", "Antonelli · Russell"},
                {"Ferrari", "ferrari", "#E80020", "214", "Leclerc · Hamilton"},
                {"McLaren", "mclaren", "#FF8000", "201", "Norris · Piastri"},
                {"Red Bull", "red_bull", "#3671C6", "168", "Verstappen · Hadjar"},
                {"Williams", "williams", "#64C4FF", "92", "Albon · Sainz"}
        };

        for (int i = 0; i < teams.length; i++) {
            widgetSnapshot.Standing x = new widgetSnapshot.Standing();
            x.position = i + 1;
            x.label = (String) teams[i][0];
            x.constructorId = (String) teams[i][1];
            x.color = (String) teams[i][2];
            x.points = (String) teams[i][3];
            x.lineup = (String) teams[i][4];
            s.teams.add(x);
        }

        return s;
    }

    /** Debug: draws the real widget into a PNG for previewImage. */
    static File exportPreview(Context context, int mode, int widthDp, int heightDp) {
        widgetSnapshot s = previewSnapshot(context);
        RemoteViews views = build(context, s, widthDp, heightDp, mode,
                prepare(context, s, mode), isNight(context, false));

        float density = context.getResources().getDisplayMetrics().density;
        int w = Math.round(widthDp * density);
        int h = Math.round(heightDp * density);

        View view = views.apply(context, new FrameLayout(context));
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);

        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));

        File out = new File(context.getExternalFilesDir(null),
                "widget_preview_" + (mode == DRIVERS ? "drivers" : "teams") + ".png");

        try (FileOutputStream stream = new FileOutputStream(out)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
        } catch (java.io.IOException ignored) {
            return null;
        }

        return out;
    }
}