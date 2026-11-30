package com.example.f1app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

public class driversStandingsWidgetProvider extends AppWidgetProvider {

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);

        String action = intent.getAction();

        if (Intent.ACTION_LOCALE_CHANGED.equals(action)) {
            widgetStandings.updateAll(context);
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            widgetStandings.updateAll(context);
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
            widgetStandings.update(context, manager, id, widgetStandings.DRIVERS);
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int id, Bundle options) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            widgetStandings.update(context, manager, id, widgetStandings.DRIVERS);
        }
    }

    @Override
    public void onDisabled(Context context) {
        widgetRegistry.onProviderDisabled(context);
    }
}