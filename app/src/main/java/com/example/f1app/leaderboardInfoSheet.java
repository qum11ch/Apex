package com.example.f1app;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.view.ViewCompat;
import androidx.core.widget.NestedScrollView;

/**
 * Explains how the season, split 1, split 2 and global leaderboards are scored.
 * The texts do not mention a year, so they stay valid for every season.
 */
public final class leaderboardInfoSheet extends neuroBaseSheet {

    public static final String TAG = "leaderboard_info";

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle state
    ) {
        LinearLayout root = root();

        TextView title = text(getString(R.string.lb_info_title), 20, R.color.text_color_main);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(0, 0, 0, dp(8));
        ViewCompat.setAccessibilityHeading(title, true);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        NestedScrollView scroll = new NestedScrollView(requireContext());
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);

        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        addSection(content, getString(R.string.leaderboard_season), R.string.lb_info_season_body);
        addSection(content, getString(R.string.lb_info_split1_title), R.string.lb_info_split1_body);
        addSection(content, getString(R.string.lb_info_split2_title), R.string.lb_info_split2_body);
        addSection(content, getString(R.string.leaderboard_global), R.string.lb_info_global_body);

        return root;
    }

    private void addSection(LinearLayout parent, String heading, @StringRes int body) {
        TextView headingView = text(heading, 16, R.color.text_color_main);
        headingView.setTypeface(null, Typeface.BOLD);
        headingView.setPadding(0, dp(16), 0, dp(4));
        ViewCompat.setAccessibilityHeading(headingView, true);

        TextView description = text(getString(body), 14, R.color.neuro_secondary);
        description.setLineSpacing(0f, 1.15f);

        parent.addView(headingView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        parent.addView(description, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
    }
}
