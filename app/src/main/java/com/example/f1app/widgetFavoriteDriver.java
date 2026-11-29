package com.example.f1app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

final class widgetFavoriteDriver {
    private static int generation;
    private static final String PREFS = "widget_favorite_driver";
    private static final String KEY = "state";
    private static final int[] WIDTHS = {180, 240, 360};
    // RemoteViews accepts at most 16 size variants: keep WIDTHS * HEIGHTS <= 16
    private static final int[] HEIGHTS = {140, 190, 210, 230, 260};

    /** The largest step that still fits, like the variant the system picks on Android 12+. */
    private static int snap(int value, int[] steps) {
        int best = steps[0];

        for (int step : steps) {
            if (value >= step) {
                best = step;
            }
        }

        return best;
    }

    private widgetFavoriteDriver() {
    }

    static boolean exists(Context context) {
        return ids(context).length > 0;
    }

    private static int[] ids(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
                new ComponentName(context, favoriteDriverWidgetProvider.class));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String uid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? "" : user.getUid();
    }

    /**
     * Loads profile choice and public season statistics.
     * The completion runs after the widget has been redrawn.
     */
    static void refresh(Context context, Runnable done) {
        Context app = context.getApplicationContext();

        if (!exists(app)) {
            done.run();
            return;
        }

        widgetFavoritesLoader.load(favorites -> refresh(app, favorites, done));
    }

    static void refresh(Context context, widgetFavoritesLoader.Result favorites,
                        Runnable done) {
        Context app = context.getApplicationContext();

        if (!exists(app)) {
            done.run();
            return;
        }

        if (favorites.state == widgetFavoritesLoader.State.SIGNED_OUT) {
            prefs(app).edit().remove(KEY).apply();
            updateAll(app);
            done.run();
            return;
        }

        if (favorites.state != widgetFavoritesLoader.State.LOADED) {
            updateAll(app);
            done.run();
            return;
        }

        String owner = favorites.uid;

        if (!owner.equals(uid())) {
            updateAll(app);
            done.run();
            return;
        }

        final int mine = ++generation;

        widgetSnapshot common = widgetSnapshotStore.load(app);
        int season;

        try {
            season = common == null ? 0 : Integer.parseInt(common.season);
        } catch (NumberFormatException error) {
            season = 0;
        }

        if (season < 1950) {
            season = java.time.LocalDate.now().getYear();
        }

        if (!favorites.hasDriver()) {
            save(app, owner, "", season, "choose", null, false);
            updateAll(app);
            done.run();
            return;
        }

        final int requestedSeason = season;

        // immediately remove statistics belonging to a previous choice
        JSONObject previous = read(app);
        boolean same = previous != null
                && owner.equals(previous.optString("uid"))
                && favorites.driver.equals(previous.optString("driver"))
                && requestedSeason == previous.optInt("season");

        if (!same) {
            save(app, owner, favorites.driver, requestedSeason, "loading", null, false);
            updateAll(app);
        }

        widgetDriverSeasonLoader.load(
                app, requestedSeason, favorites.driver, false,
                (state, snapshot, stale) -> {
                    if (mine != generation) {
                        done.run();
                        return;
                    }

                    String status = "error";

                    if (owner.equals(uid())) {
                        switch (state) {
                            case READY:
                                status = "ready";
                                break;
                            case NO_SEASON_ENTRY:
                                status = "no_entry";
                                break;
                            default:
                                status = "error";
                        }

                        save(app, owner, favorites.driver, requestedSeason,
                                status, snapshot, stale);
                    }

                    updateAll(app);

                    if (!"ready".equals(status) || snapshot == null) {
                        done.run();
                        return;
                    }

                    // statistics are already drawn: now the picture, then the logo
                    widgetDriverPhoto.ensure(app,
                            snapshot.optString("driverId"),
                            snapshot.optString("code"),
                            requestedSeason,
                            photoChanged -> widgetTeamLogo.ensure(
                                    app,
                                    snapshot.optString("teamId"),
                                    logoChanged -> {
                                        if ((photoChanged || logoChanged)
                                                && mine == generation) {
                                            updateAll(app);
                                        }

                                        done.run();
                                    }));
                });
    }

    static void requestRefresh(Context context) {
        Context app = context.getApplicationContext();

        if (exists(app)) {
            widgetRefreshWorker.runFresh(app);
        }
    }

    /** Safety net: runs when any screen reads the profile choice. */
    static void profileChoiceSeen(Context context, String uid, String driverOrNull) {
        Context app = context.getApplicationContext();

        if (!exists(app)) {
            return;
        }

        JSONObject state = read(app);
        String wanted = driverOrNull == null ? "" : driverOrNull;

        boolean same = state != null
                && uid.equals(state.optString("uid"))
                && wanted.equals(state.optString("driver"));

        if (!same) {
            widgetRefreshWorker.runFresh(app);
        }
    }

    private static void save(Context context, String uid, String driver,
                             int season, String status, JSONObject data,
                             boolean stale) {
        try {
            JSONObject state = new JSONObject();
            state.put("uid", uid);
            state.put("driver", driver);
            state.put("season", season);
            state.put("status", status);
            state.put("data", data == null ? JSONObject.NULL : data);
            state.put("stale", stale);

            prefs(context).edit().putString(KEY, state.toString()).apply();
        } catch (JSONException error) {
            android.util.Log.e("FavoriteDriverWidget", "Cannot save state", error);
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

    static void updateAll(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);

        for (int id : ids(app)) {
            update(app, manager, id);
        }
    }

    static RemoteViews previewViews(Context context) {
        return build(context, read(context), 240, 230);
    }

    static void update(Context context, AppWidgetManager manager, int id) {
        JSONObject state = read(context);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Map<SizeF, RemoteViews> views = new LinkedHashMap<>();

            if (WIDTHS.length * HEIGHTS.length > 16) {
                throw new IllegalStateException("RemoteViews accepts at most 16 size variants");
            }

            for (int w : WIDTHS) {
                for (int h : HEIGHTS) {
                    views.put(new SizeF(w, h), build(context, state, w, h));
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
                : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 240);
        int height = options.getInt(landscape
                ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 230);

        if (width <= 0) width = 240;
        if (height <= 0) height = 190;

        manager.updateAppWidget(id, build(context, state, width, height));
    }

    private static RemoteViews build(Context context, JSONObject state,
                                     int width, int height) {
        RemoteViews v = new RemoteViews(
                context.getPackageName(), R.layout.widget_favorite_driver);

        widgetGlyphs.tint(context, v, R.id.wd_heart, R.color.widget_text_secondary);

        int[] hidden = {
                R.id.wd_stats, R.id.wd_extra, R.id.wd_recent_group,
                R.id.wd_action, R.id.wd_stale, R.id.wd_name, R.id.wd_season,
                R.id.wd_photo, R.id.wd_title, R.id.wd_wash, R.id.wd_summary,
                R.id.wd_team_row, R.id.wd_team_row_wide,
                R.id.wd_logo_box, R.id.wd_logo_box_wide,
                R.id.wd_podiums_card, R.id.wd_poles_card
        };

        for (int id : hidden) {
            v.setViewVisibility(id, View.GONE);
        }

        v.setViewVisibility(R.id.wd_header_row, View.VISIBLE);
        v.setViewVisibility(R.id.wd_info, View.VISIBLE);
        v.setOnClickPendingIntent(R.id.wd_root, null);

        String currentUid = uid();

        if (currentUid.isEmpty()) {
            v.setViewVisibility(R.id.wd_title, View.VISIBLE);
            v.setTextViewText(R.id.wd_title,
                    context.getString(R.string.wd_signin_title));
            v.setTextViewText(R.id.wd_message,
                    context.getString(R.string.wd_signin_message));
            action(context, v, R.string.wd_signin,
                    new Intent(context, logInPageActivity.class));
            return v;
        }

        if (state == null || !currentUid.equals(state.optString("uid"))) {
            v.setTextViewText(R.id.wd_message,
                    context.getString(R.string.wd_loading));
            return v;
        }

        String status = state.optString("status");

        if ("choose".equals(status)) {
            v.setViewVisibility(R.id.wd_title, View.VISIBLE);
            v.setTextViewText(R.id.wd_title,
                    context.getString(R.string.wd_choose_title));
            v.setTextViewText(R.id.wd_message,
                    context.getString(R.string.wd_choose_message));
            action(context, v, R.string.wd_choose,
                    new Intent(context, accountPageActivity.class)
                            .putExtra("currentSeason",
                                    String.valueOf(state.optInt("season"))));
            return v;
        }

        if (!"ready".equals(status)) {
            if ("no_entry".equals(status)) {
                v.setViewVisibility(R.id.wd_title, View.VISIBLE);
                v.setTextViewText(R.id.wd_title, state.optString("driver"));
            }

            int text = "loading".equals(status)
                    ? R.string.wd_loading : R.string.wd_error;

            v.setTextViewText(R.id.wd_message, "no_entry".equals(status)
                    ? context.getString(R.string.wd_no_entry, state.optInt("season"))
                    : context.getString(text));
            return v;
        }

        JSONObject data = state.optJSONObject("data");

        if (data == null) {
            v.setTextViewText(R.id.wd_message,
                    context.getString(R.string.wd_error));
            return v;
        }

        String washHex = teamColors.normalize(data.optString("color"));
        widgetGlyphs.teamWash(v, R.id.wd_wash,
                washHex == null ? 0 : Color.parseColor(washHex));

        v.setViewVisibility(R.id.wd_info, View.GONE);
        v.setViewVisibility(R.id.wd_stats, View.VISIBLE);
        v.setViewVisibility(R.id.wd_name, View.VISIBLE);

        boolean wide = width >= 360;
        boolean medium = width >= 240 && !wide;

        int season = state.optInt("season");
        String label = context.getString(R.string.wd_label);
        String teamName = data.optString("teamName");
        boolean hasTeam = !teamName.isEmpty();

        // 190dp is the lowest step of the grid that fits five chips plus the results
        boolean compact = wide && height >= 190 && height < 260;
        boolean extras = wide ? height >= 260 : height >= 230;

        JSONArray recentRows = data.optJSONArray("recent");
        boolean recent = wide
                && height >= 190
                && recentRows != null
                && recentRows.length() > 0;

        boolean tight = !wide && height < 150;
        v.setViewVisibility(R.id.wd_header_row, tight ? View.GONE : View.VISIBLE);
        // 24 padding + 14 header + stat rows + recent results; wide chips are 49dp, others 53dp
        int chipRow = wide ? 49 : 53;
        int rows = extras ? chipRow * 2 + 4 : chipRow;
        boolean recentLabel = height >= 210;
        int recentHeight = recentLabel ? 64 : 50;
        int used = 24 + (tight ? 0 : 14) + rows + (recent ? recentHeight : 0);
        boolean room = height - used >= 66;
        boolean roomMedium = height - used >= 60;

        v.setViewVisibility(R.id.wd_recent_label,
                recent && recentLabel ? View.VISIBLE : View.GONE);

        boolean below = hasTeam && (wide ? room : roomMedium);
        boolean inlineTeam = wide && hasTeam && !below;

        // free height under the name and the team line, in dp
        int slack = height - used - 36 - (below ? 22 : 0);
        boolean summary = wide && slack >= 14 && data.has("scored");

        v.setViewVisibility(R.id.wd_summary, summary ? View.VISIBLE : View.GONE);

        if (summary) {
            int best = data.optInt("best");
            int retired = data.optInt("retired");

            v.setTextViewText(R.id.wd_summary, context.getString(
                    R.string.wd_summary,
                    data.optInt("scored"),
                    data.optInt("raceResultsCount"),
                    best > 0 ? "P" + best : "—",
                    retired > 0 ? String.valueOf(retired) : "—"));
        }

        if (wide) {
            v.setTextViewText(R.id.wd_header, label);
            v.setViewVisibility(R.id.wd_season, View.VISIBLE);
            v.setTextViewText(R.id.wd_season, String.valueOf(season));

            // tighter vertical padding of the chips, wide only
            int pad = Math.round(5 * context.getResources().getDisplayMetrics().density);
            int[] cards = {
                    R.id.wd_card_position, R.id.wd_card_points, R.id.wd_card_wins,
                    R.id.wd_card_podiums, R.id.wd_card_poles,
                    R.id.wd_podiums_card, R.id.wd_poles_card
            };

            for (int card : cards) {
                v.setViewPadding(card, 0, pad, 0, pad);
            }
        } else {
            v.setTextViewText(R.id.wd_header, label + " · " + season);
        }

        int chipsTop = height - 12 - (extras ? 110 : 53);
        // The portrait exists only in the medium layout.
        boolean photo = medium && chipsTop >= 100 && widgetDriverPhoto.bind(
                context, v, R.id.wd_photo, data.optString("driverId"), season);

        v.setViewVisibility(R.id.wd_photo, photo ? View.VISIBLE : View.GONE);

        String fullName = state.optString("driver");
        String shownName = driverNameFormatter.displayName(fullName);

        if (photo) {
            boolean longName = shownName.length() > 17;

            image(context, v, R.id.wd_name, shownName,
                    R.font.good_timing_bd, 17,
                    longName ? width - 24 - 90 : 600,
                    longName ? 2 : 1);
        } else {
            image(context, v, R.id.wd_name, shownName,
                    R.font.good_timing_bd, 17,
                    width - 24 - (inlineTeam ? 130 : 0), 2);
        }

        int top = compact ? 5 : 3;

        metric(context, v, R.id.wd_position, data.optString("position", "—"), width, top);
        metric(context, v, R.id.wd_points, data.optString("points", "—"), width, top);
        metric(context, v, R.id.wd_wins, data.optString("wins", "—"), width, top);

        v.setViewVisibility(R.id.wd_podiums_card, compact ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.wd_poles_card, compact ? View.VISIBLE : View.GONE);

        if (compact) {
            metric(context, v, R.id.wd_podiums_c, data.optString("podiums", "—"), width, 5);
            metric(context, v, R.id.wd_poles_c, data.optString("poles", "—"), width, 5);
        }

        v.setViewVisibility(R.id.wd_extra, extras ? View.VISIBLE : View.GONE);

        if (extras) {
            metric(context, v, R.id.wd_podiums, data.optString("podiums", "—"), width, 2);
            metric(context, v, R.id.wd_poles, data.optString("poles", "—"), width, 2);
        }

        v.setViewVisibility(R.id.wd_recent_group, recent ? View.VISIBLE : View.GONE);

        // Always clear children: the host may reuse the previous layout.
        v.removeAllViews(R.id.wd_recent);

        if (recent) {
            drawRecent(context, v, recentRows, width);
        }

        v.setViewVisibility(R.id.wd_team_row, below ? View.VISIBLE : View.GONE);

        if (below) {
            v.setTextViewText(R.id.wd_team_name, teamName);

            if (medium) {
                widgetGlyphs.textColor(context, v, R.id.wd_team_name, R.color.hero_text_secondary);
            }

            String teamId = data.optString("teamId");
            boolean logo = widgetTeamLogo.bind(context, v, R.id.wd_team_logo, teamId);

            v.setViewVisibility(R.id.wd_logo_box, logo ? View.VISIBLE : View.GONE);
            widgetTeamLogo.plate(v, R.id.wd_logo_plate, teamId, logo);
        }

        int photoPad = photo
                ? Math.round(90 * context.getResources().getDisplayMetrics().density) : 0;

        v.setViewPadding(R.id.wd_name_row, 0, 0, photoPad, 0);
        v.setViewPadding(R.id.wd_team_row, 0, 0, photoPad, 0);

        v.setViewVisibility(R.id.wd_team_row_wide, inlineTeam ? View.VISIBLE : View.GONE);

        if (inlineTeam) {
            v.setTextViewText(R.id.wd_team_name_wide, teamName);

            String teamId = data.optString("teamId");
            boolean logo = widgetTeamLogo.bind(context, v, R.id.wd_team_logo_wide, teamId);

            v.setViewVisibility(R.id.wd_logo_box_wide, logo ? View.VISIBLE : View.GONE);
            widgetTeamLogo.plate(v, R.id.wd_logo_plate_wide, teamId, logo);
        }

        v.setViewVisibility(R.id.wd_stale,
                state.optBoolean("stale") ? View.VISIBLE : View.GONE);

        int split = fullName.lastIndexOf(' ');

        if (split > 0) {
            Intent open = new Intent(context, driverPageActivity.class)
                    .putExtra("driverName", fullName.substring(0, split))
                    .putExtra("driverFamilyName", fullName.substring(split + 1))
                    .putExtra("driverCode", data.optString("code"))
                    .putExtra("currentSeason", String.valueOf(season));

            v.setOnClickPendingIntent(R.id.wd_root,
                    pending(context, open, "driver/" + data.optString("driverId")));
        }

        return v;
    }

    private static void drawRecent(Context context, RemoteViews parent,
                                   JSONArray rows, int widthDp) {
        int first = Math.max(0, rows.length() - 5);
        int count = rows.length() - first;
        int textWidth = Math.max(
                24,
                (widthDp - 24) / Math.max(1, count) - 12
        );

        for (int i = first; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);

            if (row == null) {
                continue;
            }

            RemoteViews chip = new RemoteViews(
                    context.getPackageName(),
                    R.layout.widget_driver_result
            );

            int position = row.optInt("position", 0);
            String positionText = row.optString("positionText", "—");
            String result = resultLabel(positionText, position);

            boolean classified = String.valueOf(position).equals(positionText.trim());
            boolean issue = "DNF".equals(result)
                    || "DSQ".equals(result)
                    || "DNS".equals(result);

            int background = R.drawable.widget_chip;
            int main = R.color.widget_text;
            int secondary = R.color.widget_text_secondary;

            if (classified && position == 1) {
                background = R.drawable.widget_chip_gold;
            } else if (classified && position == 2) {
                background = R.drawable.widget_chip_silver;
            } else if (classified && position == 3) {
                background = R.drawable.widget_chip_bronze;
            }

            if (background != R.drawable.widget_chip) {
                main = R.color.widget_on_result;
                secondary = R.color.widget_on_result_secondary;
            } else if (issue) {
                background = R.drawable.widget_chip_issue;
                main = R.color.widget_on_issue;
                secondary = R.color.widget_on_issue_secondary;
            }

            String raceName = predictionRaceNameFormatter.getName(
                    context, row.optString("raceName"));

            if (background != R.drawable.widget_chip) {
                chip.setInt(R.id.wdr_root, "setBackgroundResource", background);
            }

            if (background == R.drawable.widget_chip && classified && position > 10) {
                chip.setFloat(R.id.wdr_root, "setAlpha", 0.65f);
            }

            chip.setTextViewText(R.id.wdr_round, raceCode(row.optString("raceName")));
            widgetGlyphs.textColor(context, chip, R.id.wdr_round, secondary);

            chip.setImageViewBitmap(
                    R.id.wdr_result,
                    widgetGlyphs.fit(context, result, R.font.audiowide, 18, textWidth)
            );

            widgetGlyphs.tint(context, chip, R.id.wdr_result, main);

            chip.setContentDescription(
                    R.id.wdr_root,
                    context.getString(
                            R.string.wd_result_accessibility,
                            raceName,
                            result,
                            row.optString("status", "")
                    )
            );

            parent.addView(R.id.wd_recent, chip);
        }
    }

    static String raceCode(String raceName) {
        if (raceName == null) {
            return "—";
        }

        String name = raceName.toLowerCase(java.util.Locale.ROOT)
                .replace(" grand prix", "")
                .trim();

        switch (name) {
            case "australian": return "AUS";
            case "chinese": return "CHN";
            case "japanese": return "JPN";
            case "bahrain": return "BHR";
            case "saudi arabian": return "SAU";
            case "miami": return "MIA";
            case "emilia romagna": return "EMI";
            case "monaco": return "MON";
            case "spanish": return "ESP";
            case "madrid": return "MAD";
            case "canadian": return "CAN";
            case "austrian": return "AUT";
            case "british": return "GBR";
            case "belgian": return "BEL";
            case "hungarian": return "HUN";
            case "dutch": return "NED";
            case "italian": return "ITA";
            case "azerbaijan": return "AZE";
            case "singapore": return "SIN";
            case "united states": return "USA";
            case "mexico city":
            case "mexican": return "MEX";
            case "são paulo":
            case "sao paulo":
            case "brazilian": return "BRA";
            case "las vegas": return "LVG";
            case "qatar": return "QAT";
            case "abu dhabi": return "ABU";
            case "french": return "FRA";
            case "portuguese": return "POR";
            case "turkish": return "TUR";
            default:
                String letters = name.replaceAll("[^\\p{L}]", "");
                return letters.length() >= 3
                        ? letters.substring(0, 3).toUpperCase(java.util.Locale.ROOT)
                        : letters.toUpperCase(java.util.Locale.ROOT);
        }
    }

    static String resultLabel(String positionText, int position) {
        String value = positionText == null ? "" : positionText.trim();

        // Keep non-numeric classifications instead of presenting them
        // as a normal finishing position.
        if ("R".equalsIgnoreCase(value)) {
            return "DNF";
        }

        if ("D".equalsIgnoreCase(value)) {
            return "DSQ";
        }

        if ("W".equalsIgnoreCase(value)) {
            return "DNS";
        }

        if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) {
            return value;
        }

        return position > 0 ? String.valueOf(position) : "—";
    }

    static void metric(Context context, RemoteViews v, int id,
                       String text, int width, int columns) {
        int room = Math.max(32, (width - 24) / columns - 8);
        String shown = "0".equals(text) ? "—" : text;

        image(context, v, id, shown, R.font.audiowide, 23, room, 1);
        v.setContentDescription(id, text);
    }

    static void image(Context context, RemoteViews v, int id,
                              String text, int font, int sp, int maxDp,
                              int lines) {
        v.setImageViewBitmap(id, lines == 1
                ? widgetGlyphs.fit(context, text, font, sp, maxDp)
                : widgetGlyphs.text(context, text, font, sp, maxDp, lines, false));
        widgetGlyphs.tint(context, v, id, R.color.widget_text);
        v.setContentDescription(id, text);
    }

    private static void action(Context context, RemoteViews v,
                               int label, Intent intent) {
        v.setViewVisibility(R.id.wd_action, View.VISIBLE);
        v.setTextViewText(R.id.wd_action, context.getString(label));
        v.setOnClickPendingIntent(R.id.wd_action,
                pending(context, intent, "action/" + label));
    }

    private static PendingIntent pending(Context context, Intent intent,
                                         String route) {
        return widgetNavigation.open(
                context,
                intent,
                "favorite-driver/" + route,
                intent.getStringExtra("currentSeason")
        );
    }

    static void clearStored(Context context) {
        Context app = context.getApplicationContext();
        prefs(app).edit().clear().apply();

        File[] files = app.getFilesDir().listFiles();

        if (files == null) {
            return;
        }

        for (File file : files) {
            String name = file.getName();

            if (name.startsWith("widget_photo_")) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}