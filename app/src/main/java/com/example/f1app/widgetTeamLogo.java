package com.example.f1app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

import com.bumptech.glide.request.FutureTarget;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import android.content.res.Configuration;
import android.content.res.Resources;

final class widgetTeamLogo {

    interface Done {
        void onDone(boolean changed);
    }

    private static final String TAG = "WidgetTeamLogo";
    private static final String PREFIX = "widget_logo_";
    private static final long KEEP_MS = 30L * 24 * 60 * 60 * 1000;
    private static final int MAX_PX = 96;

    /** The tile under a coloured logo; light and dark theme. Set TILE_LIGHT to 0 for no tile in the light theme. */
    static final int TILE_LIGHT = 0x1F0F172A;
    static final int TILE_DARK = 0x24FFFFFF;


    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private widgetTeamLogo() {
    }

    private static File file(Context context, String teamId) {
        return new File(context.getFilesDir(),
                PREFIX + teamId.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_") + ".png");
    }

    /** These teams have a light logo made for a dark background. */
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

    /** Shows the coloured plate behind a light logo and the pale tile behind the others. */
    static void plate(RemoteViews views, int plateId, String teamId, boolean logo) {
        if (!logo) {
            views.setViewVisibility(plateId, View.GONE);
            return;
        }

        // the logo is made for a dark background: it needs a plate of the team colour
        boolean light = needsPlate(teamId);
        String color = teamColors.get(teamId);
        int team = color == null ? 0xFF2B2B2B : Color.parseColor(color);

        views.setViewVisibility(plateId, View.VISIBLE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorStateList(plateId, "setImageTintList",
                    ColorStateList.valueOf(light ? team : TILE_LIGHT),
                    ColorStateList.valueOf(light ? team : TILE_DARK));
            return;
        }

        // before Android 12 the theme of the system is checked here, once per drawing
        boolean night = (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int tile = night ? TILE_DARK : TILE_LIGHT;

        views.setInt(plateId, "setColorFilter", light ? team : (tile | 0xFF000000));
        views.setInt(plateId, "setImageAlpha", light ? 255 : Color.alpha(tile));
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

    static Bitmap load(Context context, String teamId) {
        if (teamId == null || teamId.isEmpty()) {
            return null;
        }

        File file = file(context, teamId);
        return file.exists() ? BitmapFactory.decodeFile(file.getAbsolutePath()) : null;
    }


    static void ensure(Context context, String teamId, Done done) {
        Context app = context.getApplicationContext();

        if (teamId == null || teamId.isEmpty()) {
            done.onDone(false);
            return;
        }

        // the plate colour is read once and kept by teamColors
        if (needsPlate(teamId) && teamColors.get(teamId) == null) {
            teamColors.fetch(FirebaseDatabase.getInstance().getReference(), teamId,
                    color -> download(app, teamId, color != null, done));
            return;
        }

        download(app, teamId, false, done);
    }

    private static void download(Context app, String teamId, boolean colorChanged, Done done) {
        IO.execute(() -> {
            boolean changed = colorChanged;

            try {
                File target = file(app, teamId);

                boolean fresh = target.exists()
                        && System.currentTimeMillis() - target.lastModified() < KEEP_MS;

                if (!fresh) {
                    String id = teamId.toLowerCase(Locale.ROOT);

                    StorageReference ref = FirebaseStorage.getInstance().getReference()
                            .child("teams/" + id + (needsPlate(id) ? "_logo_alt.png" : "_logo.png"));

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

                        changed |= tmp.renameTo(target);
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
}