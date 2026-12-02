package com.example.f1app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import androidx.core.content.res.ResourcesCompat;

/**
 * Seasonal placements share the mastery font/effect; participant rendering stays unchanged.
 * Three looks: the original 2026 shield (LEGACY), the 2027+ shield with laurels (SHIELD) and the
 * 2027+ split medal with wings (MEDAL). Numerals, the year and the split label are drawn in code
 * over the vector art, so each style has its own text layout.
 */
public final class SeasonAwardRenderer {
    private static final int LEGACY = 0, SHIELD = 1, MEDAL = 2;

    private final Typeface mainFont;
    private final Paint mainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path source = new Path();
    private final Path mainPath = new Path();
    private final RectF bounds = new RectF();
    private final Matrix matrix = new Matrix();
    private final MedalMetalText rankMetalText;
    private final MedalMetalText yearMetalText;
    private final MedalMetalText labelMetalText;
    private int rank = -1;
    private int style = LEGACY;
    private int hi, mid, lo;
    private String rankText = "";
    private String splitLabel = "";
    private String year = "2026";

    public SeasonAwardRenderer(Context context) {
        mainFont = ResourcesCompat.getFont(context, R.font.good_timing_bd);
        if (mainFont == null) {
            throw new IllegalStateException("Existing good_timing_bd font is required");
        }
        mainPaint.setStyle(Paint.Style.FILL);
        mainPaint.setFakeBoldText(false);
        mainPaint.setTextScaleX(1f);
        mainPaint.setTextSkewX(0f);
        mainPaint.setFontFeatureSettings("tnum");
        rankMetalText = new MedalMetalText(context);
        yearMetalText = new MedalMetalText(context);
        labelMetalText = new MedalMetalText(context);
    }

    public void clear() {
        rank = -1;
        style = LEGACY;
        rankText = "";
        splitLabel = "";
        mainPath.reset();
    }

    public boolean isActive() { return rank >= 0; }

    public boolean bind(int drawable) {
        return bind(drawable, "2026");
    }

    public boolean bind(int drawable, String seasonYear) {
        style = LEGACY;
        splitLabel = "";
        if (drawable == R.drawable.pit_pass_season_participant_2026) rank = 0;
        else if (drawable == R.drawable.pit_pass_season_place_1) rank = 1;
        else if (drawable == R.drawable.pit_pass_season_place_2) rank = 2;
        else if (drawable == R.drawable.pit_pass_season_place_3) rank = 3;
        else if (drawable == R.drawable.pit_pass_season27_place_1) { rank = 1; style = SHIELD; }
        else if (drawable == R.drawable.pit_pass_season27_place_2) { rank = 2; style = SHIELD; }
        else if (drawable == R.drawable.pit_pass_season27_place_3) { rank = 3; style = SHIELD; }
        else if (drawable == R.drawable.pit_pass_split1_place_1) { rank = 1; style = MEDAL; splitLabel = "S1"; }
        else if (drawable == R.drawable.pit_pass_split1_place_2) { rank = 2; style = MEDAL; splitLabel = "S1"; }
        else if (drawable == R.drawable.pit_pass_split1_place_3) { rank = 3; style = MEDAL; splitLabel = "S1"; }
        else if (drawable == R.drawable.pit_pass_split2_place_1) { rank = 1; style = MEDAL; splitLabel = "S2"; }
        else if (drawable == R.drawable.pit_pass_split2_place_2) { rank = 2; style = MEDAL; splitLabel = "S2"; }
        else if (drawable == R.drawable.pit_pass_split2_place_3) { rank = 3; style = MEDAL; splitLabel = "S2"; }
        else {
            rank = -1;
            return false;
        }
        year = seasonYear != null && seasonYear.matches("\\d{4}") ? seasonYear : "2026";
        mainPath.reset();
        mainPaint.setShader(null);
        if (rank == 0) {
            makePath(year, mainFont, 64, 66, 54, 21, mainPath);
            mainPaint.setColor(Color.rgb(39, 57, 69));
        } else {
            rankText = String.valueOf(rank);
            if (rank == 1) {
                hi = Color.rgb(255, 240, 188);
                mid = Color.rgb(206, 167, 96);
                lo = Color.rgb(128, 97, 52);
            } else if (rank == 2) {
                hi = Color.rgb(237, 242, 242);
                mid = Color.rgb(183, 200, 208);
                lo = Color.rgb(108, 132, 147);
            } else {
                hi = Color.rgb(237, 204, 174);
                mid = Color.rgb(184, 131, 95);
                lo = Color.rgb(118, 80, 59);
            }
        }
        return true;
    }

    public void draw(Canvas canvas) {
        if (!isActive()) return;
        if (rank == 0) {
            canvas.drawPath(mainPath, mainPaint);
            return;
        }
        if (style == SHIELD) {
            rankMetalText.draw(canvas, rankText, 64f, 58f, 37f, 43f, hi, mid, lo);
            yearMetalText.draw(canvas, year, 64f, 99f, 34f, 7.5f, hi, mid, lo);
            return;
        }
        if (style == MEDAL) {
            rankMetalText.draw(canvas, rankText, 64f, 62f, 24f, 28f, hi, mid, lo);
            yearMetalText.draw(canvas, year, 64f, 86f, 28f, 6.5f, hi, mid, lo);
            labelMetalText.draw(canvas, splitLabel, 64f, 28f, 19f, 8f,
                    Color.rgb(250, 251, 251), Color.rgb(222, 229, 232), Color.rgb(170, 184, 191));
            return;
        }
        rankMetalText.draw(canvas, rankText, 64f, 54f, 37f, 43f, hi, mid, lo);
        yearMetalText.draw(canvas, year, 64f, 95.5f, 36f, 8f, hi, mid, lo);
    }

    private void makePath(String text, Typeface typeface, float cx, float cy,
            float maxWidth, float maxHeight, Path target) {
        mainPaint.setTypeface(typeface);
        mainPaint.setTextSize(100f);
        source.reset();
        mainPaint.getTextPath(text, 0, text.length(), 0, 0, source);
        source.computeBounds(bounds, true);
        target.reset();
        if (bounds.isEmpty()) return;
        float fit = Math.min(maxWidth / bounds.width(), maxHeight / bounds.height());
        matrix.reset();
        matrix.setScale(fit, fit);
        matrix.postTranslate(cx - bounds.centerX() * fit, cy - bounds.centerY() * fit);
        source.transform(matrix, target);
    }
}
