package com.example.f1app;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

public class wdcRulesSheet extends neuroBaseSheet {

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle state) {

        LinearLayout root = root();
        NestedScrollView scroll = new NestedScrollView(requireContext());
        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);

        TextView title = text(getString(R.string.wdc_rules_title), 24, R.color.text_color_main);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        content.addView(title);

        addSection(content, R.string.wdc_rules_overview, R.string.winner_wdc_info_text);
        addSection(content, R.string.wdc_rules_places, R.string.wdc_rules_places_body);
        addSection(content, R.string.wdc_rules_model, R.string.wdc_rules_model_body);

        TextView done = text(getString(R.string.neuro_design_done), 16, R.color.white);
        done.setTypeface(done.getTypeface(), Typeface.BOLD);
        done.setGravity(Gravity.CENTER);
        done.setMinHeight(dp(52));
        done.setFocusable(true);
        done.setOnClickListener(v -> dismiss());

        GradientDrawable button = new GradientDrawable();
        button.setColor(ContextCompat.getColor(requireContext(), R.color.red));
        button.setCornerRadius(dp(26));
        done.setBackground(button);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(28);
        content.addView(done, lp);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        return root;
    }

    private void addSection(LinearLayout content, int heading, int body) {
        TextView label = text(getString(heading), 12, R.color.red);
        label.setAllCaps(true);
        label.setLetterSpacing(0.06f);
        label.setTypeface(label.getTypeface(), Typeface.BOLD);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(24);
        content.addView(label, lp);

        TextView description = text(getString(body), 16, R.color.text_color_main);
        description.setLineSpacing(dp(4), 1f);

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(8);
        content.addView(description, bp);
    }
}
