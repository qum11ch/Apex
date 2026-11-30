package com.example.f1app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

public class userPredictionsWidgetProvider extends AppWidgetProvider {

    @Override
    public void onEnabled(Context context) {
        widgetRefreshWorker.schedule(context);
        widgetRefreshWorker.runNow(context);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            widgetUserPredictions.update(context, manager, id);
        }

        widgetRefreshWorker.schedule(context);
        widgetRefreshWorker.runNow(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int id, Bundle options) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            widgetUserPredictions.update(context, manager, id);
        }
    }

    @Override
    public void onDisabled(Context context) {
        widgetUserPredictions.clearStored(context);
        widgetRegistry.onProviderDisabled(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);

        String action = intent == null ? null : intent.getAction();

        if (widgetUserPredictions.ACTION_TICK.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            widgetUserPredictions.updateAll(context);
        }
    }
}