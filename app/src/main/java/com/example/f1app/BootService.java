package com.example.f1app;

import static com.example.f1app.MainActivity.APP_PREFERENCES;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;

import androidx.core.app.NotificationManagerCompat;

import org.json.JSONArray;
import org.json.JSONException;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

public class BootService extends Service {
    static final String ACTION_NOTIFY = "TAKE_THIS_NOTIFICATION_RIGHT_NOW";

    private static final String TAG = "BootService";

    // A reminder whose time has passed but is still useful goes out almost at once.
    private static final long LATE_DELAY_MS = 3_000L;

    // How long after its end a session still gets its "ended" reminder (reboot, app update, no network).
    private static final long END_GRACE_MS = 30L * 60_000L;

    private final IBinder mBinder = new LocalBinder();

    public class LocalBinder extends Binder {
        public BootService getService() {
            return BootService.this;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getBooleanExtra("disable", false)) {
            reminderSettings.save(this, false, reminderSettings.leadMinutes(this));
            reminderSettings.cancelAll(this);
            NotificationManagerCompat.from(this)
                    .cancel(intent.getIntExtra("notificationId", 0));
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        scheduleAll(this);
        stopSelf(startId);
        return START_NOT_STICKY;
    }

    static void scheduleAll(Context context) {
        Context app = context.getApplicationContext();
        reminderSettings.cancelAll(app);

        if (!reminderSettings.enabled(app)) {
            return;
        }

        SharedPreferences prefs = app.getSharedPreferences(APP_PREFERENCES, Context.MODE_PRIVATE);
        int leadMinutes = reminderSettings.leadMinutes(app);
        long leadMillis = TimeUnit.MINUTES.toMillis(leadMinutes);
        long afterEndMillis = TimeUnit.MINUTES.toMillis(5);
        long now = System.currentTimeMillis();
        int iterator = 0;

        try {
            JSONArray events = new JSONArray(prefs.getString("events_json", "[]"));
            JSONArray circuits = new JSONArray(prefs.getString("circuits_json", "[]"));

            for (int i = 0; i < events.length(); i++) {
                String circuitId = circuits.optString(i, "");
                String[] value = events.getString(i).split("%");
                String[] race = value[0].split("\\$");

                if (race.length < 2 || circuitId.isEmpty()) {
                    iterator += 2 * Math.max(0, value.length - 1);
                    continue;
                }

                for (int j = 1; j < value.length; j++) {
                    String eventKey;
                    long start;

                    // the start first: a broken end of the session must not take the start reminder away
                    try {
                        String[] event = value[j].split("\\$");
                        eventKey = event[0];
                        start = millis(event[1]);
                    } catch (RuntimeException error) {
                        Log.w(TAG, "Bad event start: " + value[j], error);
                        iterator += 2;
                        continue;
                    }

                    try {
                        scheduleStart(app, race, circuitId, eventKey, start,
                                leadMinutes, leadMillis, now, iterator);
                    } catch (RuntimeException error) {
                        Log.w(TAG, "Cannot arm the start of " + eventKey, error);
                    }

                    try {
                        long end = millis(value[j].split("\\$")[2]);

                        scheduleEnd(app, race, circuitId, eventKey, start, end,
                                leadMinutes, afterEndMillis, now, iterator);
                    } catch (RuntimeException error) {
                        Log.w(TAG, "Bad event end: " + value[j], error);
                    }

                    iterator += 2;
                }
            }
        } catch (JSONException error) {
            Log.e(TAG, "Cannot read saved events", error);
        }

        reminderSettings.saveAlarmCount(app, iterator);
    }

    private static long millis(String text) {
        return Instant.parse(text.replaceAll("\\s+", "T")).toEpochMilli();
    }

    /**
     * The reminder is armed at (start - lead). When that time has already passed but the session has
     * not started, it is armed for a moment from now instead of being dropped; the receiver does not
     * show the same reminder twice.
     */
    private static void scheduleStart(Context app, String[] race, String circuitId,
                                      String eventKey, long start, int leadMinutes,
                                      long leadMillis, long now, int iterator) {
        long at = start - leadMillis;

        if (at - now >= -100) {
            pushNotification(app, race[0], race[1], circuitId, at,
                    eventKey, true, start, leadMinutes, iterator);
            return;
        }

        if (start > now) {
            Log.i(TAG, "Lead time passed for " + race[1] + " " + eventKey
                    + ": the reminder goes out now");
            pushNotification(app, race[0], race[1], circuitId, now + LATE_DELAY_MS,
                    eventKey, true, start, leadMinutes, iterator);
        }
    }

    /**
     * The "ended" reminder is due at the deadline of the session (for a type we do not know: five
     * minutes after its end). A reminder that is not yet due is armed as before; one that became
     * due not more than END_GRACE_MS ago goes out almost at once; an older one is dropped.
     */
    private static void scheduleEnd(Context app, String[] race, String circuitId,
                                    String eventKey, long start, long end, int leadMinutes,
                                    long afterEndMillis, long now, int iterator) {
        sessionEndPolicy.Policy policy = sessionEndPolicy.of(eventKey);
        long dueAt = policy == null ? end + afterEndMillis : start + policy.deadlineMs;

        if (dueAt - now >= -100) {
            // a session type we do not know: the old timing; otherwise the early alarm,
            // NotifyReceiver checks the results and re-arms itself
            long at = policy == null ? dueAt : sessionEndPolicy.firstAlarmAt(now, start, policy);

            pushNotification(app, race[0], race[1], circuitId, at,
                    eventKey, false, start, leadMinutes, iterator + 1);
            return;
        }

        long late = now - dueAt;

        if (late <= END_GRACE_MS) {
            Log.i(TAG, "End of " + race[1] + " " + eventKey + " was " + (late / 1000)
                    + " s ago: the reminder goes out now");
            pushNotification(app, race[0], race[1], circuitId, now + LATE_DELAY_MS,
                    eventKey, false, start, leadMinutes, iterator + 1);
        }
    }

    private static void pushNotification(Context app, String season, String raceName,
                                         String circuitId, long when, String eventKey,
                                         boolean start, long startMillis,
                                         int leadMinutes, int iterator) {
        Intent intent = new Intent(app, NotifyReceiver.class);
        intent.setAction(ACTION_NOTIFY);
        intent.putExtra("season", season);
        intent.putExtra("raceName", raceName);
        intent.putExtra("circuitId", circuitId);
        intent.putExtra("eventKey", eventKey);
        intent.putExtra("start", start);
        intent.putExtra("startMillis", startMillis);
        intent.putExtra("leadMinutes", leadMinutes);
        intent.putExtra("notificationId", 1000 + iterator);

        schedule(app, intent, iterator, when);
    }

    /**
     * Arms the same alarm again (same request code, same extras), so that
     * reminderSettings.cancelAll still finds and cancels it.
     */
    static void armAgain(Context context, Bundle extras, int requestCode, long when) {
        Context app = context.getApplicationContext();
        Intent intent = new Intent(app, NotifyReceiver.class);
        intent.setAction(ACTION_NOTIFY);
        intent.putExtras(extras);

        schedule(app, intent, requestCode, when);
    }

    private static void schedule(Context app, Intent intent, int requestCode, long when) {
        PendingIntent pending = PendingIntent.getBroadcast(app, requestCode,
                intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        AlarmManager alarms = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && !alarms.canScheduleExactAlarms()) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pending);
            } else {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pending);
            }
        } catch (SecurityException error) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pending);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }
}
