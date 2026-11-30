package com.example.f1app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

/** Draws from the stored snapshot only; the network is the business of the refresh worker. */
public class nextRaceWidgetProvider extends AppWidgetProvider {

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);

        String action = intent.getAction();

        if (widgetNextRace.ACTION_TICK.equals(action)) {
            widgetNextRace.updateAll(context);
        } else if (Intent.ACTION_LOCALE_CHANGED.equals(action)) {
            // only the weather depends on the language: it is asked again, the rest stays on the screen
            widgetSnapshot s = widgetSnapshotStore.load(context);

            if (s != null) {
                s.weatherAt = 0;
                widgetSnapshotStore.save(context, s);
            }

            widgetNextRace.updateAll(context);
            widgetRefreshWorker.runFresh(context);
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            widgetNextRace.updateAll(context);
            widgetRefreshWorker.schedule(context);
        }
    }

    @Override
    public void onEnabled(Context context) {
        widgetRefreshWorker.schedule(context);
        widgetRefreshWorker.runNow(context);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            widgetNextRace.update(context, manager, id);
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id,
                                          Bundle options) {
        // from Android 12 the launcher picks the size variant itself
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            widgetNextRace.update(context, manager, id);
        }
    }

    @Override
    public void onDisabled(Context context) {
        widgetNextRace.cancelTick(context);
        widgetRegistry.onProviderDisabled(context);
    }
}