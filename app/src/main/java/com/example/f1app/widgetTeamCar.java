package com.example.f1app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.RemoteViews;

import com.bumptech.glide.request.FutureTarget;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

final class widgetTeamCar {

    interface Done {
        void onDone(boolean changed);
    }

    private static final String TAG = "WidgetTeamCar";
    private static final String PREFS = "widget_team_car";
    private static final String PREFIX = "widget_car_";
    private static final long RECHECK_MS = 24L * 60 * 60 * 1000;
    private static final int MAX_PX = 400;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private widgetTeamCar() {
    }

    private static String ownPrefix(String teamId) {
        return PREFIX + teamId.replaceAll("[^a-zA-Z0-9-]", "_") + "_";
    }

    private static File file(Context context, String teamId, int year) {
        return new File(context.getFilesDir(), ownPrefix(teamId) + year + ".png");
    }

    private static int yearOf(String name, String prefix) {
        if (!name.startsWith(prefix) || !name.endsWith(".png")) {
            return -1;
        }

        try {
            return Integer.parseInt(name.substring(prefix.length(), name.length() - 4));
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    private static File latestLocal(Context context, String teamId, int season) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return null;
        }

        String prefix = ownPrefix(teamId);
        File best = null;
        int bestYear = -1;

        for (File file : files) {
            int year = yearOf(file.getName(), prefix);

            if (year >= 1950 && year <= season && year > bestYear) {
                best = file;
                bestYear = year;
            }
        }

        return best;
    }

    static boolean bind(Context context, RemoteViews views, int viewId,
                        String teamId, int season) {
        if (teamId == null || teamId.isEmpty()) {
            return false;
        }

        File local = latestLocal(context, teamId, season);
        Bitmap bitmap = local == null
                ? null : BitmapFactory.decodeFile(local.getAbsolutePath());

        if (bitmap == null) {
            return false;
        }

        views.setImageViewBitmap(viewId, bitmap);
        return true;
    }

    static void ensure(Context context, String teamId, int season, Done done) {
        Context app = context.getApplicationContext();

        if (teamId == null || teamId.isEmpty()) {
            done.onDone(false);
            return;
        }

        IO.execute(() -> {
            boolean changed = false;

            try {
                removeOthers(app, teamId);

                SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                String checkedKey = "checked_" + ownPrefix(teamId);
                File local = latestLocal(app, teamId, season);
                long age = System.currentTimeMillis() - prefs.getLong(checkedKey, 0L);
                int localYear = local == null ? -1 : yearOf(local.getName(), ownPrefix(teamId));

                boolean fresh = local != null
                        && (localYear == season || (age >= 0 && age < RECHECK_MS));

                if (!fresh) {
                    PickedCar best = pick(teamId, season);

                    if (best != null) {
                        File target = file(app, teamId, best.year);

                        if (!target.exists()) {
                            changed = download(app, best.ref, target);
                        }

                        if (target.exists()) {
                            removeOlder(app, teamId, best.year);
                        }
                    }

                    prefs.edit().putLong(checkedKey, System.currentTimeMillis()).apply();
                }
            } catch (Exception error) {
                Log.w(TAG, "Cannot update the team car", error);
            }

            final boolean result = changed;
            MAIN.post(() -> done.onDone(result));
        });
    }

    private static final class PickedCar {
        final StorageReference ref;
        final int year;

        PickedCar(StorageReference ref, int year) {
            this.ref = ref;
            this.year = year;
        }
    }

    private static PickedCar pick(String teamId, int season) throws Exception {
        List<String> ids = teamCarCatalog.candidates(teamId, season);

        List<StorageReference> files = Tasks.await(
                FirebaseStorage.getInstance().getReference().child("teams").listAll(),
                30, TimeUnit.SECONDS).getItems();

        StorageReference best = null;
        int bestYear = -1;
        int bestPriority = Integer.MAX_VALUE;

        for (StorageReference file : files) {
            String name = file.getName();
            int separator = name.lastIndexOf('_');

            if (!name.endsWith(".png") || separator <= 0) {
                continue;
            }

            int priority = ids.indexOf(name.substring(0, separator).toLowerCase(Locale.ROOT));

            if (priority < 0) {
                continue;
            }

            int year;

            try {
                year = Integer.parseInt(name.substring(separator + 1, name.length() - 4));
            } catch (NumberFormatException error) {
                continue;
            }

            if (year > season || year < teamCarCatalog.firstYear(teamId)) {
                continue;
            }

            if (year > bestYear || (year == bestYear && priority < bestPriority)) {
                best = file;
                bestYear = year;
                bestPriority = priority;
            }
        }

        return best == null ? null : new PickedCar(best, bestYear);
    }

    private static boolean download(Context app, StorageReference ref, File target)
            throws Exception {
        FutureTarget<Bitmap> request = GlideApp.with(app)
                .asBitmap()
                .load(ref)
                .fitCenter()
                .override(MAX_PX, MAX_PX)
                .skipMemoryCache(true)
                .submit();

        try {
            Bitmap bitmap = request.get(30, TimeUnit.SECONDS);
            File tmp = new File(target.getPath() + ".tmp");

            try (FileOutputStream out = new FileOutputStream(tmp)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }

            return tmp.renameTo(target);
        } finally {
            GlideApp.with(app).clear(request);
        }
    }

    /** Keeps only the car of this team: the widget shows one team. */
    private static void removeOthers(Context context, String teamId) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return;
        }

        String prefix = ownPrefix(teamId);

        for (File file : files) {
            String name = file.getName();

            if (name.startsWith(PREFIX) && yearOf(name, prefix) < 0) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    private static void removeOlder(Context context, String teamId, int keepYear) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return;
        }

        String prefix = ownPrefix(teamId);

        for (File file : files) {
            int year = yearOf(file.getName(), prefix);

            if (year >= 0 && year != keepYear) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}