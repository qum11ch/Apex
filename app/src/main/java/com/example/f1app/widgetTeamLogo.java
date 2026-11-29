package com.example.f1app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.RemoteViews;

import com.bumptech.glide.request.FutureTarget;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

final class widgetTeamLogo {

    interface Done {
        void onDone(boolean changed);
    }

    private static final String TAG = "WidgetTeamLogo";
    private static final String PREFIX = "widget_logo_";
    private static final long KEEP_MS = 30L * 24 * 60 * 60 * 1000;
    private static final int MAX_PX = 96;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private widgetTeamLogo() {
    }

    private static File file(Context context, String teamId) {
        return new File(context.getFilesDir(),
                PREFIX + teamId.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_") + ".png");
    }

    static boolean bind(Context context, RemoteViews views, int viewId, String teamId) {
        if (teamId == null || teamId.isEmpty()) {
            return false;
        }

        File file = file(context, teamId);
        Bitmap bitmap = file.exists()
                ? BitmapFactory.decodeFile(file.getAbsolutePath()) : null;

        if (bitmap == null) {
            return false;
        }

        views.setImageViewBitmap(viewId, bitmap);
        return true;
    }

    static void ensure(Context context, String teamId, Done done) {
        Context app = context.getApplicationContext();

        if (teamId == null || teamId.isEmpty()) {
            done.onDone(false);
            return;
        }

        IO.execute(() -> {
            boolean changed = false;

            try {
                File target = file(app, teamId);

                boolean fresh = target.exists()
                        && System.currentTimeMillis() - target.lastModified() < KEEP_MS;

                if (!fresh) {
                    String id = teamId.toLowerCase(Locale.ROOT);
                    boolean alt = "alpine".equals(id) || "williams".equals(id)
                            || "cadillac".equals(id) || "audi".equals(id);

                    StorageReference ref = FirebaseStorage.getInstance().getReference()
                            .child("teams/" + id + (alt ? "_logo_alt.png" : "_logo.png"));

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

                        changed = tmp.renameTo(target);
                    } finally {
                        GlideApp.with(app).clear(request);
                    }
                }
            } catch (Exception error) {
                Log.w(TAG, "Cannot update the team logo", error);
            }

            final boolean result = changed;
            MAIN.post(() -> done.onDone(result));
        });
    }

    static void clearAll(Context context) {
        File[] files = context.getFilesDir().listFiles();

        if (files == null) {
            return;
        }

        for (File file : files) {
            if (file.getName().startsWith(PREFIX)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    static boolean needsPlate(String teamId) {
        if (teamId == null) {
            return false;
        }

        switch (teamId.toLowerCase(Locale.ROOT)) {
            case "alpine":
            case "williams":
            case "cadillac":
            case "audi":
                return true;
            default:
                return false;
        }
    }
}