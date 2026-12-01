package com.example.f1app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.ViewGroup;
import android.view.Window;

import com.google.firebase.FirebaseApp;
import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.firebase.crashlytics.FirebaseCrashlytics;

/**
 * The user's choice about usage statistics (Firebase Analytics) and crash reports
 * (Firebase Crashlytics). Both are off in the manifest and switched on here only after consent.
 */
public final class diagnosticsConsent {

    private static final String PREFS = "privacy_consent";
    private static final String KEY_ASKED = "diagnostics_asked";
    private static final String KEY_ENABLED = "diagnostics_enabled";

    private static boolean dialogShowing;

    private diagnosticsConsent() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isAsked(Context context) {
        return prefs(context).getBoolean(KEY_ASKED, false);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    /** Saves the choice and applies it at once. */
    public static void set(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_ASKED, true)
                .putBoolean(KEY_ENABLED, enabled)
                .apply();

        apply(context);

        if (!enabled && !FirebaseApp.getApps(context).isEmpty()) {
            // withdrawal: drop the analytics identifier collected so far
            FirebaseAnalytics.getInstance(context).resetAnalyticsData();
        }
    }

    /** Switches Firebase collection to match the saved choice; safe to call on every start. */
    static void apply(Context context) {
        if (FirebaseApp.getApps(context).isEmpty()) {
            return;
        }

        boolean enabled = isEnabled(context);

        FirebaseAnalytics.getInstance(context).setAnalyticsCollectionEnabled(enabled);
        // crash reports come from release builds only: debug crashes stay out of the statistics
        FirebaseCrashlytics crashlytics = FirebaseCrashlytics.getInstance();
        crashlytics.setCrashlyticsCollectionEnabled(enabled && !BuildConfig.DEBUG);

        if (!enabled) {
            // a crash that happened without consent must not be sent after a later "allow"
            crashlytics.deleteUnsentReports();
        }
    }

    /** Shows the question once, on the first visit to the main screen after this version. */
    static void askIfNeeded(Activity activity) {
        if (dialogShowing
                || isAsked(activity)
                || activity.isFinishing()
                || activity.isDestroyed()) {
            return;
        }

        dialogShowing = true;

        Dialog dialog = new Dialog(activity);
        dialog.setContentView(R.layout.dialog_diagnostics_consent);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        dialog.findViewById(R.id.diagAllowButton).setOnClickListener(v -> {
            dialog.dismiss();
            set(activity, true);
        });

        dialog.findViewById(R.id.diagDenyButton).setOnClickListener(v -> {
            dialog.dismiss();
            set(activity, false);
        });

        // also resets the flag if the activity is recreated before the user answers
        dialog.setOnDismissListener(d -> dialogShowing = false);

        dialog.show();

        if (window != null) {
            int width = (int) (activity.getResources()
                    .getDisplayMetrics().widthPixels * 0.92f);

            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }
}
