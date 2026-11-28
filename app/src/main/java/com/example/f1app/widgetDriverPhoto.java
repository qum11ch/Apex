package com.example.f1app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.RemoteViews;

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

    private static File file(Context context, String id) {
        return new File(context.getFilesDir(), PREFIX + "v2_" + safe(id) + ".png");
    }

    /** Reads the saved picture; false means the layout must work without it. */
    static boolean bind(Context context, RemoteViews views, int viewId, String driverId) {
        if (driverId == null || driverId.isEmpty()) {
            return false;
        }

        File file = file(context, driverId);

        if (!file.exists()) {
            return false;
        }

        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());

        if (bitmap == null) {
            return false;
        }

        views.setImageViewBitmap(viewId, bitmap);
        return true;
    }

    static void ensure(Context context, String driverId, String code,
                       int season, Done done) {
        Context app = context.getApplicationContext();

        if (driverId == null || driverId.isEmpty()) {
            done.onDone(false);
            return;
        }

        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        File target = file(app, driverId);
        String checkedKey = "checked_" + safe(driverId);
        String nameKey = "name_" + safe(driverId);

        long age = System.currentTimeMillis() - prefs.getLong(checkedKey, 0L);

        if (target.exists() && age >= 0 && age < RECHECK_MS) {
            done.onDone(false);
            return;
        }

        IO.execute(() -> {
            boolean changed = false;

            try {
                StorageReference best = pick(driverId, code, season);

                if (best != null) {
                    String name = best.getName();

                    if (!target.exists() || !name.equals(prefs.getString(nameKey, null))) {
                        byte[] bytes = Tasks.await(
                                best.getBytes(6L * 1024 * 1024), 30, TimeUnit.SECONDS);

                        Bitmap scaled = scale(bytes);

                        if (scaled != null) {
                            File tmp = new File(target.getPath() + ".tmp");

                            try (FileOutputStream out = new FileOutputStream(tmp)) {
                                scaled.compress(Bitmap.CompressFormat.PNG, 100, out);
                            }

                            if (tmp.renameTo(target)) {
                                prefs.edit().putString(nameKey, name).apply();
                                changed = true;
                            }
                        }
                    }

                    prefs.edit().putLong(checkedKey, System.currentTimeMillis()).apply();
                }
            } catch (Exception error) {
                Log.w(TAG, "Cannot update the driver picture", error);
            }

            cleanup(app, target);

            final boolean result = changed;
            MAIN.post(() -> done.onDone(result));
        });
    }

    private static StorageReference pick(String driverId, String code, int season)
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

        return best;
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

    private static Bitmap scale(byte[] bytes) {
        Bitmap source = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);

        if (source == null) {
            return null;
        }

        float factor = Math.min(1f,
                (float) MAX_PX / Math.max(source.getWidth(), source.getHeight()));

        if (factor >= 1f) {
            return source;
        }

        return Bitmap.createScaledBitmap(source,
                Math.max(1, Math.round(source.getWidth() * factor)),
                Math.max(1, Math.round(source.getHeight() * factor)), true);
    }

    private static void cleanup(Context context, File keep) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return;
        }

        for (File file : files) {
            if (file.getName().startsWith(PREFIX) && !file.equals(keep)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}