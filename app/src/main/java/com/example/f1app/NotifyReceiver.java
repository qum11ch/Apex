package com.example.f1app;

import static com.example.f1app.MainActivity.getStringByName;
import static com.example.f1app.teamsStandingsActivity.localizeLocality;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.TaskStackBuilder;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.storage.FirebaseStorage;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class NotifyReceiver extends BroadcastReceiver {
    static final String CHANNEL_START = "session_start";
    static final String CHANNEL_END = "session_end";
    private static final String LEGACY_CHANNEL = "channelID2";
    private static final String TAG = "NotifyReceiver";

    // How long the optional details of a start reminder (circuit, predictions, picture) may take.
    private static final long DETAILS_TIMEOUT_MS = 8_000L;

    // Read and written only in the :remote process, so the plain file is safe.
    // The same file holds the flags of the start reminders (their key ends with "_start").
    private static final String STATE_PREFS = "session_end_state";
    private static final String NOTIFIED_PREFIX = "notified_end_";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final class Job {
        final Context context;
        final PendingResult result;
        final Bundle extras;
        final String season, raceName, circuitId, eventKey;
        final boolean start;
        final long startMillis;
        final int leadMinutes, notificationId;
        final DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        final Runnable timeout = () -> finishJob(this);

        int round;
        String dateStart, dateEnd;
        String circuitName, country, location;
        int openPredictions;
        boolean done;
        boolean shown;

        Job(Context context, PendingResult result, Bundle extras) {
            this.context = context;
            this.result = result;
            this.extras = extras;
            season = extras.getString("season");
            raceName = extras.getString("raceName");
            circuitId = extras.getString("circuitId");
            eventKey = extras.getString("eventKey");
            start = extras.getBoolean("start", true);
            startMillis = extras.getLong("startMillis", System.currentTimeMillis());
            leadMinutes = extras.getInt("leadMinutes", 15);
            notificationId = extras.getInt("notificationId", 1);
        }
    }

    /** The receiver is released once, whoever comes first: the end of the work or the timeout. */
    private static void finishJob(Job job) {
        if (job.done) {
            return;
        }

        job.done = true;
        MAIN.removeCallbacks(job.timeout);
        job.result.finish();
    }

    @SuppressLint("UnsafeProtectedBroadcastReceiver")
    @Override
    public void onReceive(Context context, Intent intent) {
        Log.i(TAG, "received " + intent.getAction());

        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            try {
                BootService.scheduleAll(context);
            } catch (RuntimeException error) {
                Log.w(TAG, "Cannot restart reminders", error);
            }
            return;
        }

        Bundle extras = intent.getExtras();

        if (extras == null
                || extras.getString("eventKey") == null
                || extras.getString("season") == null
                || extras.getString("raceName") == null
                || extras.getString("circuitId") == null) {
            Log.w(TAG, "ignored: the alarm has no race data (extras " + (extras != null) + ")");
            return;
        }

        FirebaseApp.initializeApp(context);
        createChannels(context);

        Job job = new Job(context, goAsync(), extras);

        if (job.start) {
            handleStart(job);
        } else {
            handleEnd(job);
        }
    }

    // ---------- start of a session ----------

    /**
     * The reminder goes out at once from the data of the alarm (season, race, session, start time):
     * it needs no network. The circuit, the open predictions and the picture complete it later, and
     * only if they arrive in time. The same reminder is never shown twice.
     */
    private void handleStart(Job job) {
        if (wasNotified(job)) {
            Log.i(TAG, "start already shown: " + job.raceName + " " + job.eventKey);
            finishJob(job);
            return;
        }

        try {
            post(job, null);
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot show the start reminder", error);
        }

        if (!isOnline(job.context)) {
            finishJob(job);
            return;
        }

        MAIN.postDelayed(job.timeout, DETAILS_TIMEOUT_MS);
        loadRace(job);
    }

    // ---------- end of a session ----------

    /** The first look at an end alarm: duplicates, sessions without results, no network. */
    private void handleEnd(Job job) {
        if (wasNotified(job)) {
            Log.i(TAG, "end already shown: " + job.raceName + " " + job.eventKey);
            finishJob(job);
            return;
        }

        sessionEndPolicy.Policy policy = sessionEndPolicy.of(job.eventKey);

        if (policy == null) {
            // a session type we do not know: show it as before
            loadRace(job);
            return;
        }

        boolean online = isOnline(job.context);
        long now = System.currentTimeMillis();

        if (!policy.checksResults() || sessionEndPolicy.deadlineReached(now, job.startMillis, policy)) {
            if (online) {
                loadRace(job);
            } else {
                showWithoutNetwork(job);
            }
            return;
        }

        if (!online) {
            offlineDecision(job, policy, now, false);
            return;
        }

        // the round number comes with the schedule: the check continues in gateEnd()
        loadRace(job);
    }

    /**
     * The round is known. Two steps: OpenF1 (the chequered flag, quick but often closed during
     * a live session), then Jolpica (the published classification). If both are empty the
     * same alarm is armed again in five minutes.
     */
    private void gateEnd(Job job) {
        sessionEndPolicy.Policy policy = sessionEndPolicy.of(job.eventKey);
        long now = System.currentTimeMillis();

        if (policy == null
                || !policy.checksResults()
                || sessionEndPolicy.deadlineReached(now, job.startMillis, policy)) {
            loadCircuit(job);
            return;
        }

        new Thread(() -> {
            int state = openF1FinishCheck.finished(job.startMillis, policy)
                    ? jolpicaResultsCheck.READY
                    : jolpicaResultsCheck.check(job.season, job.round, policy);
            MAIN.post(() -> afterCheck(job, policy, state));
        }, "session-end-check").start();
    }

    private void afterCheck(Job job, sessionEndPolicy.Policy policy, int state) {
        long now = System.currentTimeMillis();

        if (state == jolpicaResultsCheck.READY) {
            loadCircuit(job);
            return;
        }

        if (state == jolpicaResultsCheck.NOT_READY) {
            Log.i(TAG, "results not ready: the alarm is armed again");
            rearm(job, sessionEndPolicy.nextCheckAt(now, job.startMillis, policy));
            finishJob(job);
            return;
        }

        offlineDecision(job, policy, now, true);
    }

    /** No way to ask Jolpica: use the average end of the session instead of the deadline. */
    private void offlineDecision(Job job, sessionEndPolicy.Policy policy, long now,
                                 boolean haveSchedule) {
        long at = sessionEndPolicy.offlineAt(job.startMillis, policy);

        if (now + sessionEndPolicy.SLACK_MS >= at) {
            if (haveSchedule) {
                loadCircuit(job);
            } else {
                showWithoutNetwork(job);
            }
            return;
        }

        Log.i(TAG, "results not ready: the alarm is armed again");
        rearm(job, at);
        finishJob(job);
    }

    private void rearm(Job job, long when) {
        // the request code of the alarm is its notification id minus 1000
        BootService.armAgain(job.context, job.extras, job.notificationId - 1000, when);
    }

    /** Only the title and the session name: nothing is read from the network. */
    private void showWithoutNetwork(Job job) {
        finishWith(job, null);
    }

    private static boolean isOnline(Context context) {
        try {
            ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
            Network network = manager == null ? null : manager.getActiveNetwork();

            if (network == null) {
                return false;
            }

            NetworkCapabilities caps = manager.getNetworkCapabilities(network);

            return caps != null
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (RuntimeException error) {
            return true;
        }
    }

    // ---------- no duplicates ----------

    private static SharedPreferences state(Context context) {
        return context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE);
    }

    /** The race name stands for the round: the round is not known without the network. */
    private static String stateKey(Job job) {
        return NOTIFIED_PREFIX + job.season + "_" + job.raceName + "_" + job.eventKey
                + (job.start ? "_start" : "");
    }

    private static boolean wasNotified(Job job) {
        return state(job.context).getBoolean(stateKey(job), false);
    }

    private static void markNotified(Job job) {
        SharedPreferences prefs = state(job.context);
        SharedPreferences.Editor editor = prefs.edit();

        // flags of other seasons are no longer needed
        for (String existing : prefs.getAll().keySet()) {
            if (!existing.startsWith(NOTIFIED_PREFIX + job.season + "_")) {
                editor.remove(existing);
            }
        }

        editor.putBoolean(stateKey(job), true).commit();
    }

    // ---------- data ----------

    private void loadRace(Job job) {
        job.root.child("schedule").child("season").child(job.season).child(job.raceName)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (job.done) {
                            return;
                        }

                        String first = safeValue.stringAt(
                                snapshot.child("FirstPractice/firstPracticeDate"));
                        String raceDate = safeValue.stringAt(snapshot.child("raceDate"));
                        Integer round = safeValue.integerAt(snapshot.child("round"));

                        Object canceledValue = snapshot.child("Canceled").getValue();
                        boolean canceled = Boolean.TRUE.equals(canceledValue)
                                || "true".equalsIgnoreCase(String.valueOf(canceledValue));

                        if (canceled) {
                            // the race was cancelled after the reminder was armed: take it back
                            if (job.start && job.shown) {
                                job.context.getSystemService(NotificationManager.class)
                                        .cancel(job.notificationId);
                            }

                            Log.i(TAG, "race cancelled, no reminder: " + job.raceName);
                            finishJob(job);
                            return;
                        }

                        if (first == null || raceDate == null || round == null) {
                            Log.w(TAG, "Incomplete schedule of " + job.raceName);
                            finishJob(job);
                            return;
                        }

                        job.dateStart = first;
                        job.dateEnd = raceDate;
                        job.round = round;

                        if (job.start) {
                            loadCircuit(job);
                        } else {
                            gateEnd(job);
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.w(TAG, "schedule read failed: " + error.getMessage());
                        finishJob(job);
                    }
                });
    }

    private void loadCircuit(Job job) {
        job.root.child("circuits").child(job.circuitId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot circuit) {
                        if (job.done) {
                            return;
                        }

                        job.circuitName = safeValue.stringAt(circuit.child("circuitName"));
                        job.country = safeValue.stringAt(circuit.child("country"));
                        job.location = safeValue.stringAt(circuit.child("location"));

                        afterCircuit(job);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        // the circuit is only decoration: go on without it
                        if (!job.done) {
                            afterCircuit(job);
                        }
                    }
                });
    }

    private void afterCircuit(Job job) {
        if (job.start) {
            countPredictions(job);
        } else {
            loadImage(job);
        }
    }

    /** Open predictions of this weekend that the user has not answered yet. */
    private void countPredictions(Job job) {
        job.root.child("userPredictions").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (job.done) {
                    return;
                }

                List<String> open = new ArrayList<>();

                try {
                    long now = System.currentTimeMillis();

                    for (DataSnapshot child : snapshot.getChildren()) {
                        predictionListItem item;

                        try {
                            item = child.getValue(predictionListItem.class);
                        } catch (RuntimeException error) {
                            // one prediction of an unexpected shape must not stop the reminder
                            continue;
                        }

                        if (item == null || !item.isWeekend() || child.getKey() == null) {
                            continue;
                        }

                        if (item.getStatus() != null && !"open".equals(item.getStatus())) {
                            continue;
                        }

                        Long deadline = item.getDeadline();

                        if (deadline == null || deadline <= now
                                || item.getRaceRound() == null
                                || item.getRaceRound() != job.round
                                || !job.season.equals(item.getSeason())) {
                            continue;
                        }

                        open.add(child.getKey());
                    }
                } catch (RuntimeException error) {
                    Log.w(TAG, "Cannot count the predictions", error);
                    open.clear();
                }

                subtractAnswered(job, open);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (!job.done) {
                    loadImage(job);
                }
            }
        });
    }

    private void subtractAnswered(Job job, List<String> open) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null || open.isEmpty()) {
            job.openPredictions = open.size();
            loadImage(job);
            return;
        }

        job.root.child("userPredictionAnswers").child(user.getUid())
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot answers) {
                        if (job.done) {
                            return;
                        }

                        int left = 0;

                        for (String id : open) {
                            if (!answers.hasChild(id)) {
                                left++;
                            }
                        }

                        job.openPredictions = left;
                        loadImage(job);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        if (job.done) {
                            return;
                        }

                        job.openPredictions = open.size();
                        loadImage(job);
                    }
                });
    }

    private void loadImage(Job job) {
        if (job.done) {
            return;
        }

        GlideApp.with(job.context).asBitmap()
                .load(FirebaseStorage.getInstance().getReference()
                        .child("circuits/" + job.circuitId + ".png"))
                .override(320, 320)
                .into(new CustomTarget<Bitmap>() {
                    @Override
                    public void onResourceReady(@NonNull Bitmap resource,
                                                @Nullable Transition<? super Bitmap> transition) {
                        finishWith(job, resource);
                    }

                    @Override
                    public void onLoadFailed(@Nullable Drawable errorDrawable) {
                        finishWith(job, null);
                    }

                    @Override
                    public void onLoadCleared(@Nullable Drawable placeholder) {
                    }
                });
    }

    /** The reminder with all the details (for a start reminder: the second post of the same id). */
    private void finishWith(Job job, @Nullable Bitmap bitmap) {
        if (job.done) {
            return;
        }

        try {
            post(job, bitmap);
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot show the notification", error);
        } finally {
            finishJob(job);
        }
    }

    // ---------- notification ----------

    /** A resource text by its name; the plain name when the resource does not exist. */
    private static String named(Context context, String key, String fallback) {
        try {
            int id = getStringByName(key);

            if (id != 0) {
                return context.getString(id);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "No text for " + key);
        }

        return fallback;
    }

    /** The minutes left to the start, counted now: the alarm may come late. At least one. */
    private static int minutesLeft(Job job) {
        long left = job.startMillis - System.currentTimeMillis();

        return (int) Math.max(1L, Math.round(left / 60_000.0));
    }

    private void post(Job job, @Nullable Bitmap bitmap) {
        Context context = job.context;

        String session = named(context, job.eventKey + "_text", job.eventKey);
        String race = named(context,
                job.raceName.toLowerCase(Locale.ROOT).replaceAll("\\s+", "_") + "_text",
                job.raceName)
                + " " + job.season;

        String line;
        String detail;

        if (job.start) {
            int minutes = minutesLeft(job);

            line = context.getResources().getQuantityString(
                    R.plurals.notify_start_line, minutes, session, minutes);
            detail = line;
        } else {
            line = context.getString(R.string.notify_end_line, session);
            detail = context.getString(R.string.notify_end_detail);
        }

        String place = circuitLine(job);
        Bitmap small = bitmap == null ? null : scaled(bitmap, 96);

        RemoteViews collapsed = sessionViews(job, R.layout.notification_session_collapsed,
                false, race, session, line, place, small);
        RemoteViews expanded = sessionViews(job, R.layout.notification_session_expanded,
                true, race, session, detail, place, bitmap);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(
                context, job.start ? CHANNEL_START : CHANNEL_END)
                .setSmallIcon(R.drawable.ic_stat_session)
                .setColor(ContextCompat.getColor(context, R.color.hero_accent))
                .setContentTitle(race)
                .setContentText(line)
                .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(collapsed)
                .setCustomBigContentView(expanded)
                .setContentIntent(contentIntent(job))
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                // the second post of the same id completes the first one without a new sound
                .setOnlyAlertOnce(job.shown)
                .setPriority(job.start
                        ? NotificationCompat.PRIORITY_HIGH
                        : NotificationCompat.PRIORITY_DEFAULT);

        if (job.start) {
            builder.setWhen(job.startMillis).setShowWhen(true);

            long timeout = job.startMillis - System.currentTimeMillis();

            if (timeout > 0) {
                builder.setTimeoutAfter(timeout);
            }
        }

        if (job.start && job.openPredictions > 0) {
            expanded.setTextViewText(R.id.notifPrimary,
                    context.getString(R.string.notify_action_predictions, job.openPredictions));
            expanded.setViewVisibility(R.id.notifPrimary, View.VISIBLE);
            expanded.setOnClickPendingIntent(R.id.notifPrimary, predictionsIntent(job));
        }

        expanded.setTextViewText(R.id.notifSecondary,
                context.getString(R.string.notify_action_disable));
        expanded.setOnClickPendingIntent(R.id.notifSecondary, disableIntent(job));

        context.getSystemService(NotificationManager.class)
                .notify(job.notificationId, builder.build());

        job.shown = true;
        markNotified(job);
    }

    private RemoteViews sessionViews(Job job, int layout, boolean expanded, String race,
                                     String session, String line, String place,
                                     @Nullable Bitmap image) {
        RemoteViews views = new RemoteViews(job.context.getPackageName(), layout);
        int imageId = expanded ? R.id.notifCircuitBig : R.id.notifCircuit;

        views.setTextViewText(R.id.notifRace, race);
        views.setTextViewText(R.id.notifLine, line);

        if (image != null) {
            views.setImageViewBitmap(imageId, image);
            views.setViewVisibility(imageId, View.VISIBLE);
        } else {
            views.setViewVisibility(imageId, View.GONE);
        }

        if (expanded) {
            views.setTextViewText(R.id.notifSession, session.toUpperCase(Locale.getDefault()));
            views.setTextViewText(R.id.notifPlace, place);
            views.setViewVisibility(R.id.notifPlace, place.isEmpty() ? View.GONE : View.VISIBLE);
        }

        long untilStart = job.startMillis - System.currentTimeMillis();

        if (job.start && untilStart > 0) {
            views.setChronometerCountDown(R.id.notifCountdown, true);
            views.setChronometer(R.id.notifCountdown,
                    SystemClock.elapsedRealtime() + untilStart, null, true);
            views.setViewVisibility(R.id.notifCountdown, View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.notifCountdown, View.GONE);
        }

        return views;
    }

    private Bitmap scaled(Bitmap source, int box) {
        float ratio = Math.min((float) box / source.getWidth(), (float) box / source.getHeight());

        if (ratio >= 1f) {
            return source;
        }

        return Bitmap.createScaledBitmap(source,
                Math.max(1, Math.round(source.getWidth() * ratio)),
                Math.max(1, Math.round(source.getHeight() * ratio)), true);
    }

    private String circuitLine(Job job) {
        String place = null;

        if (job.country != null && job.location != null) {
            try {
                if ("ru".equals(Locale.getDefault().getLanguage())) {
                    place = localizeLocality(job.location, job.country, job.context).get(2);
                } else if ("Monaco".equals(job.location) || "Singapore".equals(job.location)) {
                    place = job.country;
                } else {
                    place = job.location + ", " + job.country;
                }
            } catch (RuntimeException error) {
                place = job.location + ", " + job.country;
            }
        }

        if (job.circuitName == null) {
            return place == null ? "" : place;
        }

        return place == null ? job.circuitName : job.circuitName + ", " + place;
    }

    private PendingIntent contentIntent(Job job) {
        if (job.dateStart == null || job.dateEnd == null) {
            // shown without the network: the schedule was not read, open the app
            return openAppIntent(job);
        }

        try {
            DateTimeFormatter format = DateTimeFormatter.ofPattern("yyyy-M-d");
            LocalDate start = LocalDate.parse(job.dateStart, format);
            LocalDate end = LocalDate.parse(job.dateEnd, format);

            Intent intent = new Intent(job.context, splashNotificationActivity.class);
            Bundle bundle = new Bundle();
            bundle.putString("raceName", job.raceName);
            bundle.putString("futureRaceStartDay", start.format(DateTimeFormatter.ofPattern("dd")));
            bundle.putString("futureRaceEndDay", end.format(DateTimeFormatter.ofPattern("dd")));
            bundle.putString("futureRaceStartMonth", start.format(DateTimeFormatter.ofPattern("MMM")));
            bundle.putString("futureRaceEndMonth", end.format(DateTimeFormatter.ofPattern("MMM")));
            bundle.putString("roundCount", String.valueOf(job.round));
            bundle.putString("raceCountry", job.country);
            bundle.putString("circuitId", job.circuitId);
            bundle.putString("dateStart", job.dateStart);
            bundle.putString("dateEnd", job.dateEnd);
            bundle.putBoolean("isCanceled", false);
            bundle.putBoolean("fromNotify", true);
            intent.putExtras(bundle);
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);

            return PendingIntent.getActivity(job.context, job.notificationId * 10 + 1, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot build the race intent", error);
            return openAppIntent(job);
        }
    }

    private PendingIntent openAppIntent(Job job) {
        Intent open = new Intent(job.context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);

        return PendingIntent.getActivity(job.context, job.notificationId * 10 + 1, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private PendingIntent predictionsIntent(Job job) {
        Intent predictions = new Intent(job.context, predictionActivity.class);
        predictions.putExtra("season", job.season);
        predictions.putExtra("raceRound", job.round);
        predictions.putExtra("dismissNotification", job.notificationId);

        return TaskStackBuilder.create(job.context)
                .addNextIntent(new Intent(job.context, MainActivity.class))
                .addNextIntent(predictions)
                .getPendingIntent(job.notificationId * 10 + 2,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private PendingIntent disableIntent(Job job) {
        Intent intent = new Intent(job.context, BootService.class);
        intent.putExtra("disable", true);
        intent.putExtra("notificationId", job.notificationId);

        return PendingIntent.getService(job.context, job.notificationId * 10 + 3, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void createChannels(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.deleteNotificationChannel(LEGACY_CHANNEL);

        NotificationChannel start = new NotificationChannel(CHANNEL_START,
                context.getString(R.string.notify_channel_start),
                NotificationManager.IMPORTANCE_HIGH);
        start.setDescription(context.getString(R.string.notify_channel_start_desc));
        start.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(start);

        NotificationChannel end = new NotificationChannel(CHANNEL_END,
                context.getString(R.string.notify_channel_end),
                NotificationManager.IMPORTANCE_DEFAULT);
        end.setDescription(context.getString(R.string.notify_channel_end_desc));
        end.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(end);
    }
}
