package com.example.f1app;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;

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

        // analytics and crash reports run only when the user agreed (off by default in the manifest);
        // debug builds never send crash reports
        diagnosticsConsent.apply(this);

        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(@NonNull Activity activity) {
                if (activity instanceof MainActivity) {
                    diagnosticsConsent.askIfNeeded(activity);
                    // the championship button follows the standings
                    wdcMainButton.refresh(activity);
                }

                // a signed-in user accepts the current terms and privacy policy (see termsGate)
                termsGate.check(activity);
            }

            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
            }

            @Override
            public void onActivityStarted(@NonNull Activity activity) {
            }

            @Override
            public void onActivityPaused(@NonNull Activity activity) {
                termsGate.release(activity);
            }

            @Override
            public void onActivityStopped(@NonNull Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {
            }

            @Override
            public void onActivityDestroyed(@NonNull Activity activity) {
            }
        });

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
