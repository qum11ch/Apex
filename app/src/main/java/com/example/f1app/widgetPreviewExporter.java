package com.example.f1app;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;

import java.io.File;
import java.io.FileOutputStream;

/** Debug tool: draws the real widgets of the device into PNG files for the widget picker. */
final class widgetPreviewExporter {
    private static final int USER_PREDICTIONS_HEIGHT_DP = 230;
    private static final int WIDTH_DP = 270;
    private static final int DRIVER_HEIGHT_DP = 230;
    private static final int TEAM_HEIGHT_DP = 260;
    private static final int STANDINGS_HEIGHT_DP = 250;
    private static final int NEXT_RACE_HEIGHT_DP = 210;

    private widgetPreviewExporter() {
    }

    static void export(Context context) {
        Context app = context.getApplicationContext();

        for (boolean night : new boolean[]{false, true}) {
            Context themed = themed(app, night);
            String suffix = night ? "_night" : "";

            save(themed, widgetNextRace.previewViews(themed), "preview_next_race" + suffix, NEXT_RACE_HEIGHT_DP);
            save(themed, widgetFavoriteDriver.previewViews(themed), "preview_driver" + suffix, DRIVER_HEIGHT_DP);
            save(themed, widgetFavoriteTeam.previewViews(themed), "preview_team" + suffix, TEAM_HEIGHT_DP);
            save(themed, widgetUserPredictions.previewViews(themed),
                    "preview_user_predictions" + suffix, USER_PREDICTIONS_HEIGHT_DP);
            save(themed, widgetStandings.previewViews(themed, widgetStandings.DRIVERS),
                    "preview_drivers" + suffix, STANDINGS_HEIGHT_DP);
            save(themed, widgetStandings.previewViews(themed, widgetStandings.TEAMS),
                    "preview_teams" + suffix, STANDINGS_HEIGHT_DP);
        }
    }

    private static Context themed(Context context, boolean night) {
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (night ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);

        return context.createConfigurationContext(configuration);
    }

    private static void save(Context context, RemoteViews views, String name, int heightDp) {
        try {
            float density = context.getResources().getDisplayMetrics().density;
            int width = Math.round(WIDTH_DP * density);
            int height = Math.round(heightDp * density);

            View view = views.apply(context, new FrameLayout(context));
            view.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, width, height);

            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(bitmap));

            File file = new File(context.getFilesDir(), name + ".png");

            try (FileOutputStream out = new FileOutputStream(file)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        } catch (Exception error) {
            Log.w("PreviewExporter", "Cannot draw " + name, error);
        }
    }
}