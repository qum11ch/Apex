package com.example.f1app;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import android.view.Gravity;

final class widgetFavoriteTeam {
    private static int generation;
    private static final String PREFS = "widget_favorite_team";
    private static final String KEY = "state";
    private static final int[] WIDTHS = {170, 240, 360};
    // RemoteViews accepts at most 16 size variants: keep WIDTHS * HEIGHTS <= 16
    private static final int[] HEIGHTS = {140, 190, 210, 230, 245};

    private widgetFavoriteTeam() {
    }

    static boolean exists(Context context) {
        return ids(context).length > 0;
    }

    private static int[] ids(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
                new ComponentName(context, favoriteTeamWidgetProvider.class));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String uid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? "" : user.getUid();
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

        if (favorites.state != widgetFavoritesLoader.State.LOADED
                || !favorites.uid.equals(uid())) {
            updateAll(app);
            done.run();
            return;
        }

        String owner = favorites.uid;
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

        if (!favorites.hasTeam()) {
            save(app, owner, "", season, "choose", null, false);
            updateAll(app);
            done.run();
            return;
        }

        final int requestedSeason = season;

        // remove statistics of the previous choice at once
        JSONObject previous = read(app);
        boolean same = previous != null
                && owner.equals(previous.optString("uid"))
                && favorites.team.equals(previous.optString("team"))
                && requestedSeason == previous.optInt("season");

        if (!same) {
            save(app, owner, favorites.team, requestedSeason, "loading", null, false);
            updateAll(app);
        }

        widgetTeamSeasonLoader.load(app, requestedSeason, favorites.team, false,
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

                        save(app, owner, favorites.team, requestedSeason,
                                status, snapshot, stale);
                    }

                    updateAll(app);

                    if (!"ready".equals(status) || snapshot == null) {
                        done.run();
                        return;
                    }

                    String teamId = snapshot.optString("teamId");

                    widgetTeamCar.ensure(app, teamId, requestedSeason,
                            carChanged -> widgetTeamLogo.ensure(app, teamId,
                                    logoChanged -> {
                                        if ((carChanged || logoChanged) && mine == generation) {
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

    /** Safety net: runs when the profile choice is read by the watcher. */
    static void profileChoiceSeen(Context context, String uid, String teamOrNull) {
        Context app = context.getApplicationContext();

        if (!exists(app)) {
            return;
        }

        JSONObject state = read(app);
        String wanted = teamOrNull == null ? "" : teamOrNull;

        boolean same = state != null
                && uid.equals(state.optString("uid"))
                && wanted.equals(state.optString("team"));

        if (!same) {
            widgetRefreshWorker.runFresh(app);
        }
    }

    private static void save(Context context, String uid, String team, int season,
                             String status, JSONObject data, boolean stale) {
        try {
            JSONObject state = new JSONObject();
            state.put("uid", uid);
            state.put("team", team);
            state.put("season", season);
            state.put("status", status);
            state.put("data", data == null ? JSONObject.NULL : data);
            state.put("stale", stale);

            prefs(context).edit().putString(KEY, state.toString()).apply();
        } catch (JSONException error) {
            Log.e("FavoriteTeamWidget", "Cannot save state", error);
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
        return build(context, read(context), 240, 260);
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

    private static RemoteViews build(Context context, JSONObject state, int width, int height) {
        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_favorite_team);

        widgetGlyphs.tint(context, v, R.id.wt_heart, R.color.widget_text_secondary);

        int[] hidden = {
                R.id.wt_stats, R.id.wt_extra, R.id.wt_results_group, R.id.wt_action,
                R.id.wt_stale, R.id.wt_name, R.id.wt_season, R.id.wt_car, R.id.wt_car_side,
                R.id.wt_title, R.id.wt_wash, R.id.wt_summary_box, R.id.wt_car_wide,
                R.id.wt_logo_box, R.id.wt_lineup, R.id.wt_podiums_card, R.id.wt_poles_card
        };

        for (int id : hidden) {
            v.setViewVisibility(id, View.GONE);
        }

        v.setViewVisibility(R.id.wt_info, View.VISIBLE);
        v.setOnClickPendingIntent(R.id.wt_root, null);

        String currentUid = uid();

        if (currentUid.isEmpty()) {
            v.setViewVisibility(R.id.wt_title, View.VISIBLE);
            v.setTextViewText(R.id.wt_title, context.getString(R.string.wt_signin_title));
            v.setTextViewText(R.id.wt_message, context.getString(R.string.wt_signin_message));
            action(context, v, R.string.wd_signin, new Intent(context, logInPageActivity.class));
            return v;
        }

        if (state == null || !currentUid.equals(state.optString("uid"))) {
            v.setTextViewText(R.id.wt_message, context.getString(R.string.wt_loading));
            return v;
        }

        String status = state.optString("status");
        int season = state.optInt("season");
        String team = state.optString("team");

        if ("choose".equals(status)) {
            v.setViewVisibility(R.id.wt_title, View.VISIBLE);
            v.setTextViewText(R.id.wt_title, context.getString(R.string.wt_choose_title));
            v.setTextViewText(R.id.wt_message, context.getString(R.string.wt_choose_message));
            action(context, v, R.string.wt_choose,
                    new Intent(context, accountPageActivity.class)
                            .putExtra("currentSeason", String.valueOf(season)));
            return v;
        }

        if (!"ready".equals(status)) {
            if ("no_entry".equals(status)) {
                v.setViewVisibility(R.id.wt_title, View.VISIBLE);
                v.setTextViewText(R.id.wt_title, team);
                v.setTextViewText(R.id.wt_message, context.getString(R.string.wt_no_entry, season));
            } else {
                v.setTextViewText(R.id.wt_message, context.getString(
                        "loading".equals(status) ? R.string.wt_loading : R.string.wt_error));
            }

            return v;
        }

        JSONObject data = state.optJSONObject("data");

        if (data == null) {
            v.setTextViewText(R.id.wt_message, context.getString(R.string.wt_error));
            return v;
        }

        v.setViewVisibility(R.id.wt_info, View.GONE);
        v.setViewVisibility(R.id.wt_stats, View.VISIBLE);
        v.setViewVisibility(R.id.wt_name, View.VISIBLE);

        boolean wide = width >= 360;
        boolean medium = width >= 240 && !wide;

        JSONArray lineup = data.optJSONArray("lineup");
        JSONArray recent = data.optJSONArray("recent");
        int drivers = lineup == null ? 0 : Math.min(2, lineup.length());

        // heights in dp: 24 padding + 14 header, then the chips, then the results
        boolean showResults = wide && height >= 205 && drivers > 0
                && recent != null && recent.length() > 0;
        boolean compact = wide && height >= 190;
        boolean extras = !wide && height >= 230;

        int statsHeight = extras ? 110 : 53;
        int resultsHeight = showResults ? 14 + 26 * drivers + 3 * (drivers - 1) + 6 : 0;
        int top = height - 38 - statsHeight - resultsHeight;

        boolean showLineup = drivers > 0 && top >= 54;

        int slack = top - 36 - (showLineup ? 18 : 0);
        boolean summary = wide && showLineup && slack >= 10 && data.has("duelA");

        v.setViewVisibility(R.id.wt_summary_box, summary ? View.VISIBLE : View.GONE);

        if (summary) {
            int best = data.optInt("best");
            int retired = data.optInt("retired");
            String bestText = best > 0 ? "P" + best : "—";
            String retiredText = retired > 0 ? String.valueOf(retired) : "—";
            String text;

            if (lineup.length() >= 2) {
                text = context.getString(R.string.wt_summary,
                        lineup.optJSONObject(0).optString("code"),
                        data.optInt("duelA"),
                        data.optInt("duelB"),
                        lineup.optJSONObject(1).optString("code"),
                        bestText, retiredText);
            } else {
                text = context.getString(R.string.wt_summary_short, bestText, retiredText);
            }

            v.setTextViewText(R.id.wt_summary, text);
        }

        int band = top - 36 - (showLineup ? 18 : 0) - 6;
        boolean allowCar = !wide;
        boolean carBand = allowCar && band >= 16;
        boolean carSide = (allowCar || !showResults) && !carBand
                && width >= 240 && top >= 56;
        boolean wantCar = band >= 28;

        String teamId = data.optString("teamId");
        String hex = teamColors.normalize(data.optString("color"));
        int tint = hex == null ? 0 : Color.parseColor(hex);
        widgetGlyphs.teamWash(v, R.id.wt_wash, tint);

        String label = context.getString(R.string.wt_label);

        if (wide) {
            v.setTextViewText(R.id.wt_header, label);
            v.setViewVisibility(R.id.wt_season, View.VISIBLE);
            v.setTextViewText(R.id.wt_season, String.valueOf(season));
        } else if (medium) {
            v.setTextViewText(R.id.wt_header, label + " · " + season);
        } else {
            v.setTextViewText(R.id.wt_header, label);
        }

        boolean logo = widgetTeamLogo.bind(context, v, R.id.wt_logo, teamId);
        v.setViewVisibility(R.id.wt_logo_box, logo ? View.VISIBLE : View.GONE);
        widgetTeamLogo.plate(v, R.id.wt_logo_plate, teamId, logo);

        boolean bandShown = carBand
                && widgetTeamCar.bind(context, v, R.id.wt_car, teamId, season);

        // tall wide widget: the car stands at the right of the name and the drivers
        boolean wideShown = wide && height >= 245 && showLineup
                && widgetTeamCar.bind(context, v, R.id.wt_car_wide, teamId, season);

        boolean sideShown = !wideShown && carSide
                && widgetTeamCar.bind(context, v, R.id.wt_car_side, teamId, season);

        v.setViewVisibility(R.id.wt_car, bandShown ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.wt_car_side, sideShown ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.wt_car_wide, wideShown ? View.VISIBLE : View.GONE);

        // with the car the summary stands right under the drivers; without it the free height is
        // shared evenly above and under the summary
        v.setInt(R.id.wt_summary_box, "setGravity",
                wideShown ? Gravity.TOP : Gravity.CENTER_VERTICAL);

        v.setViewVisibility(R.id.wt_car, bandShown ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.wt_car_side, sideShown ? View.VISIBLE : View.GONE);

        String name = team.isEmpty() ? data.optString("teamName") : team;
        int nameWidth = width - 24 - (logo ? 32 : 0) - (sideShown ? 116 : 0)
                - (wideShown ? 128 : 0);

        widgetFavoriteDriver.image(context, v, R.id.wt_name, shortName(name),
                R.font.good_timing_bd, 17, Math.max(60, nameWidth), 2);

        if (showLineup) {
            StringBuilder names = new StringBuilder();

            for (int i = 0; i < drivers; i++) {
                String full = lineup.optJSONObject(i).optString("name");
                String[] parts = driverNameFormatter.split(full);
                String shown = wide || parts.length < 2
                        ? driverNameFormatter.displayName(full) : parts[1];

                if (i > 0) {
                    names.append(" · ");
                }

                names.append(shown);
            }

            v.setViewVisibility(R.id.wt_lineup, View.VISIBLE);
            v.setTextViewText(R.id.wt_lineup, names.toString());
        }

        boolean aligned = showResults;
        int statsWidth = width - (aligned ? 26 : 0);
        v.setViewVisibility(R.id.wt_stats_pad, aligned ? View.VISIBLE : View.GONE);

        int columns = compact ? 5 : 3;

        widgetFavoriteDriver.metric(context, v, R.id.wt_position,
                data.optString("position", "—"), statsWidth, columns);
        widgetFavoriteDriver.metric(context, v, R.id.wt_points,
                data.optString("points", "—"), statsWidth, columns);
        widgetFavoriteDriver.metric(context, v, R.id.wt_wins,
                data.optString("wins", "—"), statsWidth, columns);

        v.setViewVisibility(R.id.wt_podiums_card, compact ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.wt_poles_card, compact ? View.VISIBLE : View.GONE);

        if (compact) {
            widgetFavoriteDriver.metric(context, v, R.id.wt_podiums_c,
                    data.optString("podiums", "—"), statsWidth, 5);
            widgetFavoriteDriver.metric(context, v, R.id.wt_poles_c,
                    data.optString("poles", "—"), statsWidth, 5);
        }

        v.setViewVisibility(R.id.wt_extra, extras ? View.VISIBLE : View.GONE);

        if (extras) {
            widgetFavoriteDriver.metric(context, v, R.id.wt_podiums,
                    data.optString("podiums", "—"), width, 2);
            widgetFavoriteDriver.metric(context, v, R.id.wt_poles,
                    data.optString("poles", "—"), width, 2);
        }

        v.setViewVisibility(R.id.wt_results_group, showResults ? View.VISIBLE : View.GONE);

        // always clear children: the host may reuse the previous layout
        v.removeAllViews(R.id.wt_row_a);
        v.removeAllViews(R.id.wt_row_b);
        v.removeAllViews(R.id.wt_race_codes);

        if (showResults) {
            drawResults(context, v, lineup, recent, drivers, width, tint);
        }

        v.setViewVisibility(R.id.wt_stale,
                state.optBoolean("stale") ? View.VISIBLE : View.GONE);

        Intent open = new Intent(context, teamPageActivity.class)
                .putExtra("teamId", teamId)
                .putExtra("teamName", name)
                .putExtra("currentSeason", String.valueOf(season));

        v.setOnClickPendingIntent(R.id.wt_root, widgetNavigation.open(
                context, open, "favorite-team/team/" + teamId, String.valueOf(season)));

        Log.d("WidgetTeam", width + "x" + height + " lineup=" + showLineup + " summary=" + summary
                + " car=" + (bandShown || sideShown || wideShown) + " results=" + showResults);

        return v;
    }

    private static void drawResults(Context context, RemoteViews v, JSONArray lineup,
                                    JSONArray recent, int drivers, int width, int tint) {
        int[] codes = {R.id.wt_code_a, R.id.wt_code_b};
        int[] rows = {R.id.wt_row_a, R.id.wt_row_b};

        int first = Math.max(0, recent.length() - 5);
        int count = recent.length() - first;
        int textWidth = Math.max(20, (width - 24 - 26) / Math.max(1, count) - 12);

        for (int i = first; i < recent.length(); i++) {
            JSONObject race = recent.optJSONObject(i);

            if (race == null) {
                continue;
            }

            RemoteViews cell = new RemoteViews(
                    context.getPackageName(), R.layout.widget_team_race_code);
            cell.setTextViewText(R.id.wtc_code,
                    widgetFavoriteDriver.raceCode(race.optString("raceName")));
            v.addView(R.id.wt_race_codes, cell);
        }

        for (int d = 0; d < drivers; d++) {
            JSONObject driver = lineup.optJSONObject(d);

            if (driver == null) {
                continue;
            }

            v.setTextViewText(codes[d], driver.optString("code"));

            for (int i = first; i < recent.length(); i++) {
                JSONObject race = recent.optJSONObject(i);

                if (race != null) {
                    v.addView(rows[d],
                            chip(context, race, carOf(race, driver), textWidth, tint));
                }
            }
        }
    }

    private static String shortName(String name) {
        return name.replaceAll("(?i)\\s+(f1|formula 1|formula one)\\s+team$", "").trim();
    }

    private static JSONObject carOf(JSONObject race, JSONObject driver) {
        JSONArray cars = race.optJSONArray("drivers");
        String code = driver.optString("code");
        String name = plain(driver.optString("name"));

        for (int i = 0; cars != null && i < cars.length(); i++) {
            JSONObject car = cars.optJSONObject(i);

            if (car != null && ((!code.isEmpty() && code.equals(car.optString("code")))
                    || plain(car.optString("name")).equals(name))) {
                return car;
            }
        }

        return null;
    }

    private static String plain(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private static RemoteViews chip(Context context, JSONObject race, JSONObject car,
                                    int textWidth, int tint) {
        RemoteViews chip = new RemoteViews(context.getPackageName(), R.layout.widget_team_result);

        int position = car == null ? 0 : car.optInt("position", 0);
        String positionText = car == null ? "" : car.optString("positionText", "—");
        String result = car == null ? "—" : widgetFavoriteDriver.resultLabel(positionText, position);

        boolean classified = car != null && String.valueOf(position).equals(positionText.trim());
        boolean issue = "DNF".equals(result) || "DSQ".equals(result) || "DNS".equals(result);

        int background = 0;
        int main = R.color.widget_text;

        if (classified && position == 1) {
            background = R.drawable.widget_chip_gold;
        } else if (classified && position == 2) {
            background = R.drawable.widget_chip_silver;
        } else if (classified && position == 3) {
            background = R.drawable.widget_chip_bronze;
        }

        if (background != 0) {
            main = R.color.widget_on_result;
        } else if (issue) {
            background = R.drawable.widget_chip_issue;
            main = R.color.widget_on_issue;
        }



        if (background == 0 && classified && position > 10) {
            chip.setFloat(R.id.wtr_root, "setAlpha", 0.65f);
        }

        if (background != 0) {
            chip.setInt(R.id.wtr_root, "setBackgroundResource", background);
        }

        String raceName = predictionRaceNameFormatter.getName(
                context, race.optString("raceName"));

        chip.setImageViewBitmap(R.id.wtr_result,
                widgetGlyphs.fit(context, result, R.font.audiowide, 16, textWidth));
        widgetGlyphs.tint(context, chip, R.id.wtr_result, main);

        chip.setContentDescription(R.id.wtr_root, context.getString(
                R.string.wd_result_accessibility, raceName, result,
                car == null ? "" : car.optString("status", "")));

        return chip;
    }

    private static void action(Context context, RemoteViews v, int label, Intent intent) {
        v.setViewVisibility(R.id.wt_action, View.VISIBLE);
        v.setTextViewText(R.id.wt_action, context.getString(label));
        v.setOnClickPendingIntent(R.id.wt_action, widgetNavigation.open(
                context, intent, "favorite-team/action/" + label,
                intent.getStringExtra("currentSeason")));
    }

    static void clearStored(Context context) {
        Context app = context.getApplicationContext();
        prefs(app).edit().clear().apply();

        File[] files = app.getFilesDir().listFiles();

        if (files == null) {
            return;
        }

        for (File file : files) {
            if (file.getName().startsWith("widget_car_")) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}