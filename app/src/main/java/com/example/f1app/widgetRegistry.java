package com.example.f1app;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;

/** All widgets of the app in one place: who exists, who is redrawn. */
final class widgetRegistry {

    private widgetRegistry() {
    }

    static boolean hasAny(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);

        return manager.getAppWidgetIds(
                new ComponentName(app, nextRaceWidgetProvider.class)).length > 0
                || manager.getAppWidgetIds(
                new ComponentName(app, driversStandingsWidgetProvider.class)).length > 0
                || manager.getAppWidgetIds(
                new ComponentName(app, teamsStandingsWidgetProvider.class)).length > 0
                || hasFavorite(app)
                || widgetUserPredictions.exists(app);
    }


    static boolean hasFavorite(Context context) {
        Context app = context.getApplicationContext();
        return widgetFavoriteDriver.exists(app) || widgetFavoriteTeam.exists(app);
    }

    static void updateAll(Context context) {
        widgetNextRace.updateAll(context);
        widgetFavoriteDriver.updateAll(context);
        widgetFavoriteTeam.updateAll(context);
        widgetUserPredictions.updateAll(context);
        widgetStandings.updateAll(context);
    }

    /** One read of the profile for both favorite widgets. */
    static void refreshFavorites(Context context, Runnable done) {
        Context app = context.getApplicationContext();
        Runnable predictions = () -> widgetUserPredictions.refresh(app, done);

        if (!hasFavorite(app)) {
            predictions.run();
            return;
        }

        widgetFavoritesLoader.load(favorites ->
                widgetFavoriteDriver.refresh(app, favorites, () ->
                        widgetFavoriteTeam.refresh(app, favorites, predictions)));
    }

    /** Called by the app: does nothing when there is no widget on the screen. */
    static void refreshFromApp(Context context, String season) {
        if (!hasAny(context)) {
            return;
        }

        Context app = context.getApplicationContext();
        widgetSnapshotBuilder.refresh(app, season, false, () ->
                refreshFavorites(app, () -> updateAll(app)));
    }

    /** Called by every provider when its last widget is removed. */
    static void onProviderDisabled(Context context) {
        if (hasAny(context)) {
            return;
        }

        widgetRefreshWorker.cancel(context);
        widgetTeamLogo.clearAll(context);
    }
}