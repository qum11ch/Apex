package com.example.f1app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.bumptech.glide.request.FutureTarget;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Pictures of the top rows of the standings widgets: a few drivers and cars, kept on the disk. */
final class widgetStandingsMedia {

    interface Done {
        void onDone();
    }

    private static final String TAG = "WidgetStandingsMedia";
    private static final String PHOTO = "widget_std_photo_";
    private static final String CAR = "widget_std_car_";
    private static final long RECHECK_MS = 24L * 60 * 60 * 1000;
    private static final int PHOTO_PX = 200;
    private static final int CAR_PX = 320;
    private static final int TOP = 10;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private widgetStandingsMedia() {
    }

    static Bitmap photo(Context context, String code, int season) {
        return latest(context, PHOTO, code, season);
    }

    static Bitmap car(Context context, String teamId, int season) {
        return latest(context, CAR, teamId, season);
    }

    static int seasonOf(widgetSnapshot s) {
        try {
            int year = Integer.parseInt(s.season.trim());
            return year < 1950 ? LocalDate.now().getYear() : year;
        } catch (RuntimeException error) {
            return LocalDate.now().getYear();
        }
    }

    /** Saves what the top rows need; done runs on the main thread, also when there is nothing to do. */
    static void ensure(Context context, Done done) {
        Context app = context.getApplicationContext();
        widgetSnapshot s = widgetSnapshotStore.load(app);
        boolean drivers = widgetRegistry.hasDriversStandings(app);
        boolean teams = widgetRegistry.hasTeamsStandings(app);

        if (s == null || (!drivers && !teams)) {
            done.onDone();
            return;
        }

        int season = seasonOf(s);
        List<String[]> jobs = new ArrayList<>();

        for (int i = 0; drivers && i < Math.min(TOP, s.drivers.size()); i++) {
            jobs.add(new String[]{PHOTO, s.drivers.get(i).label});
        }

        for (int i = 0; teams && i < Math.min(TOP, s.teams.size()); i++) {
            jobs.add(new String[]{CAR, s.teams.get(i).constructorId});
        }

        IO.execute(() -> {
            Set<String> keep = new HashSet<>();

            for (String[] job : jobs) {
                if (job[1] == null || job[1].isEmpty()) {
                    continue;
                }

                String name = ensureOne(app, job[0], job[1], season);

                if (name != null) {
                    keep.add(name);
                }
            }

            List<String> logos = new ArrayList<>();

            for (int i = 0; teams && i < Math.min(TOP, s.teams.size()); i++) {
                String id = s.teams.get(i).constructorId;

                if (!id.isEmpty()) {
                    logos.add(id);
                }
            }

            prune(app, keep);
            MAIN.post(() -> loadLogos(app, logos, 0, done));
        });
    }

    /** The logos of the teams are saved one by one by the same code as the logo of the favourite team. */
    private static void loadLogos(Context app, List<String> ids, int index, Done done) {
        if (index >= ids.size()) {
            done.onDone();
            return;
        }

        widgetTeamLogo.ensure(app, ids.get(index), changed -> loadLogos(app, ids, index + 1, done));
    }

    static void clearAll(Context context) {
        prune(context, new HashSet<>());
    }

    private static String ensureOne(Context app, String kind, String id, int season) {
        File exact = file(app, kind, id, season);

        if (exact.exists()) {
            return exact.getName();
        }

        File newest = newest(app, kind, id, season);
        long now = System.currentTimeMillis();

        if (newest != null && now - newest.lastModified() < RECHECK_MS) {
            return newest.getName();
        }

        for (int year = season; year >= season - 1; year--) {
            File target = file(app, kind, id, year);

            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.setLastModified(now);
                return target.getName();
            }

            if (download(app, kind, id, year, target)) {
                return target.getName();
            }
        }

        if (newest != null) {
            //noinspection ResultOfMethodCallIgnored
            newest.setLastModified(now);
            return newest.getName();
        }

        return null;
    }

    private static boolean download(Context app, String kind, String id, int year, File target) {
        boolean photo = PHOTO.equals(kind);
        String path = (photo ? "drivers/" : "teams/") + id.toLowerCase(Locale.ROOT) + "_" + year + ".png";
        int px = photo ? PHOTO_PX : CAR_PX;
        FutureTarget<Bitmap> request = null;

        try {
            StorageReference ref = FirebaseStorage.getInstance().getReference().child(path);

            request = GlideApp.with(app)
                    .asBitmap()
                    .load(ref)
                    .fitCenter()
                    .override(px, px)
                    .skipMemoryCache(true)
                    .submit();

            Bitmap source = request.get(30, TimeUnit.SECONDS);

            // the list of the app shows the left half of the car
            Bitmap ready = photo ? source : Bitmap.createBitmap(source, 0, 0,
                    Math.max(1, source.getWidth() / 2), source.getHeight());

            File tmp = new File(target.getPath() + ".tmp");

            try (FileOutputStream out = new FileOutputStream(tmp)) {
                ready.compress(Bitmap.CompressFormat.PNG, 100, out);
            }

            return tmp.renameTo(target);
        } catch (Exception error) {
            Log.w(TAG, "No picture " + path);
            return false;
        } finally {
            if (request != null) {
                GlideApp.with(app).clear(request);
            }
        }
    }

    private static String safe(String id) {
        return id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "-");
    }

    private static File file(Context context, String kind, String id, int year) {
        return new File(context.getFilesDir(), kind + safe(id) + "_" + year + ".png");
    }

    private static File newest(Context context, String kind, String id, int season) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return null;
        }

        String prefix = kind + safe(id) + "_";
        File best = null;
        int bestYear = -1;

        for (File f : files) {
            String name = f.getName();

            if (!name.startsWith(prefix) || !name.endsWith(".png")) {
                continue;
            }

            try {
                int year = Integer.parseInt(name.substring(prefix.length(), name.length() - 4));

                if (year >= 1950 && year <= season && year > bestYear) {
                    best = f;
                    bestYear = year;
                }
            } catch (NumberFormatException ignored) {
                // not ours
            }
        }

        return best;
    }

    private static Bitmap latest(Context context, String kind, String id, int season) {
        if (id == null || id.isEmpty()) {
            return null;
        }

        File f = newest(context, kind, id, season);
        return f == null ? null : BitmapFactory.decodeFile(f.getAbsolutePath());
    }

    private static void prune(Context context, Set<String> keep) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return;
        }

        for (File f : files) {
            String name = f.getName();

            if ((name.startsWith(PHOTO) || name.startsWith(CAR)) && !keep.contains(name)) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }
}