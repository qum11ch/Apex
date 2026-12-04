package com.example.f1app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

final class themeMenu {
    private themeMenu() {}

    static int iconFor(String mode) {
        if (themeStore.MODE_LIGHT.equals(mode)) return R.drawable.ic_theme_light;
        if (themeStore.MODE_DARK.equals(mode)) return R.drawable.ic_theme_dark;
        return R.drawable.ic_theme_system;
    }

    static void show(Activity activity, View anchor) {
        final String[] modes = {themeStore.MODE_SYSTEM, themeStore.MODE_LIGHT, themeStore.MODE_DARK};
        final int[] labels = {R.string.theme_system, R.string.theme_light, R.string.theme_dark};
        final String current = themeStore.get(activity);
        final float density = activity.getResources().getDisplayMetrics().density;

        // the mode the user picked; applied only after the popup is gone (see the dismiss listener)
        final String[] picked = new String[1];

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_theme_popup);
        int pad = Math.round(6 * density);
        card.setPadding(pad, pad, pad, pad);

        PopupWindow popup = new PopupWindow(card,
                Math.round(220 * density), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(8 * density);

        // The theme change recreates the activity. It must not happen in the middle of the touch
        // that closes the popup, so it is posted to the queue of the anchor after the dismissal.
        popup.setOnDismissListener(() -> {
            final String mode = picked[0];

            if (mode == null) {
                return;
            }

            anchor.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }

                apexAnalytics.themeChanged(activity, mode);
                themeStore.set(activity, mode);
            });
        });

        LayoutInflater inflater = LayoutInflater.from(activity);
        for (int i = 0; i < modes.length; i++) {
            final String mode = modes[i];
            View row = inflater.inflate(R.layout.item_theme_option, card, false);
            ImageView icon = row.findViewById(R.id.optionIcon);
            TextView label = row.findViewById(R.id.optionLabel);
            ImageView check = row.findViewById(R.id.optionCheck);

            icon.setImageResource(iconFor(mode));
            label.setText(labels[i]);

            boolean selected = mode.equals(current);
            check.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
            if (selected) row.setBackgroundResource(R.drawable.bg_theme_option_selected);
            row.setSelected(selected);

            row.setOnClickListener(v -> {
                if (!mode.equals(current)) {
                    picked[0] = mode;
                }

                popup.dismiss();
            });
            card.addView(row);
        }

        popup.showAsDropDown(anchor, 0, 0, Gravity.END);
    }
}
