package com.example.f1app;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

/** Shared building blocks for the card-style rules sheets. */
public abstract class rulesBaseSheet extends neuroBaseSheet {

    private LinearLayout content;

    protected LinearLayout start(@NonNull String title, @Nullable String lead) {
        LinearLayout root = root();

        NestedScrollView scroll = new NestedScrollView(requireContext());
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);

        TextView heading = text(title, 24, R.color.text_color_main);
        heading.setTypeface(heading.getTypeface(), Typeface.BOLD);
        content.addView(heading);

        if (lead != null && !lead.isEmpty()) {
            TextView intro = text(lead, 16, R.color.text_color_secondary);
            intro.setLineSpacing(dp(3), 1f);
            content.addView(intro, params(8));
        }

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        return root;
    }

    private LinearLayout.LayoutParams params(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(topDp);
        return lp;
    }

    protected LinearLayout card(int topMarginDp) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        card.setBackground(surface(color(R.color.neuro_surface), 16));
        content.addView(card, params(topMarginDp));
        return card;
    }

    protected void label(LinearLayout parent, String value) {
        // rules_heading: the brand red in light theme, a brighter red in dark theme
        TextView label = text(value, 12, R.color.rules_heading);
        label.setAllCaps(true);
        label.setLetterSpacing(0.06f);
        label.setTypeface(label.getTypeface(), Typeface.BOLD);
        parent.addView(label);
    }

    protected TextView body(LinearLayout parent, String value, int topDp) {
        TextView body = text(value, 16, R.color.text_color_main);
        body.setLineSpacing(dp(4), 1f);
        parent.addView(body, params(topDp));
        return body;
    }

    protected void section(int heading, int body) {
        LinearLayout card = card(14);
        label(card, getString(heading));
        body(card, getString(body), 8);
    }

    protected LinearLayout sectionCard(int heading, int body) {
        LinearLayout card = card(14);
        label(card, getString(heading));
        body(card, getString(body), 8);
        return card;
    }

    protected void steps(int title, int... items) {
        LinearLayout card = card(18);
        label(card, getString(title));

        for (int i = 0; i < items.length; i++) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView badge = text(String.valueOf(i + 1), 14, R.color.white);
            badge.setTypeface(badge.getTypeface(), Typeface.BOLD);
            badge.setGravity(Gravity.CENTER);

            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(color(R.color.red));
            badge.setBackground(circle);
            row.addView(badge, new LinearLayout.LayoutParams(dp(28), dp(28)));

            TextView step = text(getString(items[i]), 16, R.color.text_color_main);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, -2, 1f);
            sp.leftMargin = dp(12);
            row.addView(step, sp);

            card.addView(row, params(i == 0 ? 12 : 10));
        }
    }

    protected void fact(LinearLayout parent, String label, String value, int topDp) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView name = text(label, 15, R.color.text_color_main);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView pill = text(value, 14, R.color.text_color_main);
        pill.setTypeface(pill.getTypeface(), Typeface.BOLD);
        pill.setMaxLines(1);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(12), dp(5), dp(12), dp(5));
        pill.setBackground(surface(color(R.color.account_settings_input_color), 14));
        row.addView(pill, new LinearLayout.LayoutParams(-2, -2));

        parent.addView(row, params(topDp));
    }

    protected void done(@NonNull Runnable onDone) {
        TextView done = text(getString(R.string.neuro_design_done), 16, R.color.white);
        done.setTypeface(done.getTypeface(), Typeface.BOLD);
        done.setGravity(Gravity.CENTER);
        done.setMinHeight(dp(52));
        done.setFocusable(true);
        done.setClickable(true);
        done.setBackground(surface(color(R.color.red), 26));
        done.setOnClickListener(v -> {
            onDone.run();
            dismiss();
        });

        LinearLayout.LayoutParams lp = params(24);
        // The other sheets end with a text button that has 12dp of padding below it.
        lp.bottomMargin = dp(12);
        content.addView(done, lp);
    }
}
