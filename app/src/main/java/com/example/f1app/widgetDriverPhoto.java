package com.example.f1app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

final class widgetDriverPhoto {

    interface Done {
        void onDone(boolean changed);
    }

    private static final class Remote {
        final StorageReference ref;
        final int year;

        Remote(StorageReference ref, int year) {
            this.ref = ref;
            this.year = year;
        }
    }

    private static final class Local {
        final File file;
        final int year;

        Local(File file, int year) {
            this.file = file;
            this.year = year;
        }
    }

    private static final String TAG = "WidgetDriverPhoto";
    private static final String PREFS = "widget_driver_photo";
    private static final String PREFIX = "widget_photo_";
    private static final long RECHECK_MS = 24L * 60 * 60 * 1000;
    private static final int MAX_PX = 360;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private widgetDriverPhoto() {
    }

    private static String safe(String id) {
        return id.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    private static String ownPrefix(String driverId) {
        return PREFIX + safe(driverId) + "_";
    }

    private static File file(Context context, String driverId, int year) {
        return new File(context.getFilesDir(), ownPrefix(driverId) + year + ".png");
    }

    /** The year of an own picture, or -1 for anything else (other drivers, temp files). */
    private static int yearOf(String name, String ownPrefix) {
        if (!name.startsWith(ownPrefix) || !name.endsWith(".png")) {
            return -1;
        }

        try {
            return Integer.parseInt(
                    name.substring(ownPrefix.length(), name.length() - 4));
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    private static Local latestLocal(Context context, String driverId, int season) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return null;
        }

        String prefix = ownPrefix(driverId);
        Local best = null;

        for (File file : files) {
            int year = yearOf(file.getName(), prefix);

            if (year < 1950 || year > season) {
                continue;
            }

            if (best == null || year > best.year) {
                best = new Local(file, year);
            }
        }

        return best;
    }

    /** Draws the saved picture into the view; false means the layout works without it. */
    static boolean bind(Context context, RemoteViews views, int viewId,
                        String driverId, int season) {
        if (driverId == null || driverId.isEmpty()) {
            return false;
        }

        Local local = latestLocal(context, driverId, season);

        if (local == null) {
            return false;
        }

        Bitmap bitmap = BitmapFactory.decodeFile(local.file.getAbsolutePath());

        if (bitmap == null) {
            return false;
        }

        views.setImageViewBitmap(viewId, bitmap);
        return true;
    }

    /**
     * Makes sure the newest picture of this driver is saved. Everything that touches
     * the network or the disk runs on a background thread; done runs on the main one.
     */
    static void ensure(Context context, String driverId, String code,
                       int season, Done done) {
        Context app = context.getApplicationContext();

        if (driverId == null || driverId.isEmpty()) {
            done.onDone(false);
            return;
        }

        IO.execute(() -> {
            boolean changed = false;

            try {
                removeOthers(app, driverId);

                SharedPreferences prefs =
                        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                String checkedKey = "checked_" + safe(driverId);

                Local local = latestLocal(app, driverId, season);
                long age = System.currentTimeMillis() - prefs.getLong(checkedKey, 0L);

                boolean fresh = local != null
                        && (local.year == season || (age >= 0 && age < RECHECK_MS));

                if (!fresh) {
                    Remote best = pick(driverId, code, season);

                    if (best != null) {
                        File target = file(app, driverId, best.year);

                        if (!target.exists()) {
                            changed = download(app, best.ref, target);
                        }

                        if (target.exists()) {
                            removeOlder(app, driverId, best.year);
                        }
                    }

                    prefs.edit().putLong(checkedKey, System.currentTimeMillis()).apply();
                }
            } catch (Exception error) {
                Log.w(TAG, "Cannot update the driver picture", error);
            }

            final boolean result = changed;
            MAIN.post(() -> done.onDone(result));
        });
    }

    private static Remote pick(String driverId, String code, int season)
            throws Exception {
        List<String> ids = new ArrayList<>();
        addId(ids, driverId);
        addId(ids, code);

        List<StorageReference> files = Tasks.await(
                FirebaseStorage.getInstance().getReference().child("drivers").listAll(),
                30, TimeUnit.SECONDS).getItems();

        StorageReference best = null;
        int bestYear = -1;
        int bestPriority = Integer.MAX_VALUE;

        for (StorageReference file : files) {
            String name = file.getName();

            if (!name.endsWith(".png")) {
                continue;
            }

            int separator = name.lastIndexOf('_');

            if (separator <= 0) {
                continue;
            }

            int priority = ids.indexOf(
                    name.substring(0, separator).toLowerCase(Locale.ROOT));

            if (priority < 0) {
                continue;
            }

            int year;

            try {
                year = Integer.parseInt(name.substring(separator + 1, name.length() - 4));
            } catch (NumberFormatException error) {
                continue;
            }

            if (year > season || year < 1950) {
                continue;
            }

            if (year > bestYear || (year == bestYear && priority < bestPriority)) {
                best = file;
                bestYear = year;
                bestPriority = priority;
            }
        }

        return best == null ? null : new Remote(best, bestYear);
    }

    private static void addId(List<String> ids, String raw) {
        if (raw == null) {
            return;
        }

        String id = raw.trim().toLowerCase(Locale.ROOT);

        if (!id.isEmpty() && !"n/a".equals(id) && !"null".equals(id) && !ids.contains(id)) {
            ids.add(id);
        }
    }

    /** Downloads through Glide on this (background) thread and saves the processed PNG. */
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
            Bitmap source = request.get(30, TimeUnit.SECONDS);
            Bitmap ready = prepare(source);
            File tmp = new File(target.getPath() + ".tmp");

            try (FileOutputStream out = new FileOutputStream(tmp)) {
                ready.compress(Bitmap.CompressFormat.PNG, 100, out);
            }

            return tmp.renameTo(target);
        } finally {
            GlideApp.with(app).clear(request);
        }
    }

    /**
     * Resizes to MAX_PX and fades the bottom 20 percent into transparency, so a
     * photo that is a little short never ends with a hard horizontal edge.
     */
    private static Bitmap prepare(Bitmap source) {
        float factor = Math.min(1f,
                (float) MAX_PX / Math.max(source.getWidth(), source.getHeight()));

        int width = Math.max(1, Math.round(source.getWidth() * factor));
        int height = Math.max(1, Math.round(source.getHeight() * factor));

        Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);

        canvas.drawBitmap(source, null, new Rect(0, 0, width, height),
                new Paint(Paint.FILTER_BITMAP_FLAG));

        Paint mask = new Paint();
        mask.setShader(new LinearGradient(
                0f, 0f, 0f, height,
                new int[]{Color.BLACK, Color.BLACK, Color.TRANSPARENT, Color.TRANSPARENT},
                new float[]{0f, 0.45f, 0.78f, 1f},
                Shader.TileMode.CLAMP));
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));

        canvas.drawRect(0f, 0f, width, height, mask);
        return out;
    }

    /** Deletes pictures of every other driver and leftovers of older formats. */
    private static void removeOthers(Context context, String driverId) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return;
        }

        String prefix = ownPrefix(driverId);

        for (File file : files) {
            String name = file.getName();

            if (name.startsWith(PREFIX) && yearOf(name, prefix) < 0) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    private static void removeOlder(Context context, String driverId, int keepYear) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return;
        }

        String prefix = ownPrefix(driverId);

        for (File file : files) {
            int year = yearOf(file.getName(), prefix);

            if (year >= 0 && year != keepYear) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}