package com.example.f1app;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.crashlytics.FirebaseCrashlytics;

/** Only keeps the application context for the on-disk API cache (see cachedJsonRequest). */
public class ApexApp extends Application {

    private static Context appContext;

    @Override
    public void onCreate() {
        super.onCreate();
        appContext = getApplicationContext();
        themeStore.apply(this);

        // The ":remote" process (NotifyReceiver) has no default FirebaseApp.
        if (FirebaseApp.getApps(this).isEmpty()) {
            return;
        }

        // crash reports come from release builds only: debug crashes stay out of the statistics
        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(!BuildConfig.DEBUG);

        FirebaseAuth.getInstance().addAuthStateListener(auth -> {
            widgetFavoriteDriver.updateAll(getApplicationContext());
            widgetUserPredictions.updateAll(getApplicationContext());

            if (widgetRegistry.hasAny(getApplicationContext())) {
                widgetRefreshWorker.runNow(getApplicationContext());
            }

            widgetFavoriteWatcher.attach(getApplicationContext());
        });
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        if (widgetRegistry.hasAny(this)) {
            widgetRegistry.updateAll(this);
        }
    }

    static Context context() {
        return appContext;
    }
}