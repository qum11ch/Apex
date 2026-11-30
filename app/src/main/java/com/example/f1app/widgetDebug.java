package com.example.f1app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.util.SizeF;

import java.util.ArrayList;

/** Debug only: writes the size of every widget of the app to logcat. */
final class widgetDebug {

    private widgetDebug() {
    }

    @SuppressWarnings("deprecation")
    static void logSizes(Context context) {
        if (!BuildConfig.DEBUG) {
            return;
        }

        AppWidgetManager manager = AppWidgetManager.getInstance(context);

        for (AppWidgetProviderInfo info
                : manager.getInstalledProvidersForPackage(context.getPackageName(), null)) {
            for (int id : manager.getAppWidgetIds(info.provider)) {
                Bundle o = manager.getAppWidgetOptions(id);
                ArrayList<SizeF> sizes = o.getParcelableArrayList(
                        AppWidgetManager.OPTION_APPWIDGET_SIZES);

                Log.d("WidgetSize", info.provider.getShortClassName() + " id=" + id
                        + " min=" + o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                        + "x" + o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                        + " max=" + o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
                        + "x" + o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                        + " sizes=" + sizes);
            }
        }
    }
}