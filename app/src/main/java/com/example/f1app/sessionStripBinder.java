package com.example.f1app;

import android.view.View;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

/** Fills the session strip above the results table and opens the details sheet. */
final class sessionStripBinder {

    private static final int[] COLUMNS = {R.id.stat1, R.id.stat2, R.id.stat3};
    private static final int[] LABELS = {R.id.stat1Label, R.id.stat2Label, R.id.stat3Label};
    private static final int[] VALUES = {R.id.stat1Value, R.id.stat2Value, R.id.stat3Value};

    private sessionStripBinder() {
    }

    static void bind(Fragment fragment, View strip, sessionPassport passport) {
        if (strip == null) {
            return;
        }

        // A single value looks like a mistake; the strip needs at least two.
        if (passport == null || passport.stats.size() < 2 || !fragment.isAdded()) {
            strip.setVisibility(View.GONE);
            return;
        }

        for (int i = 0; i < COLUMNS.length; i++) {
            View column = strip.findViewById(COLUMNS[i]);

            if (i < passport.stats.size()) {
                sessionPassport.Stat stat = passport.stats.get(i);

                ((TextView) strip.findViewById(LABELS[i])).setText(stat.label);
                ((TextView) strip.findViewById(VALUES[i])).setText(stat.value);
                column.setVisibility(View.VISIBLE);
            } else {
                column.setVisibility(View.GONE);
            }
        }

        boolean hasDetails = !passport.sections.isEmpty();

        strip.findViewById(R.id.stripChevron)
                .setVisibility(hasDetails ? View.VISIBLE : View.GONE);
        strip.setClickable(hasDetails);

        View.OnClickListener listener = hasDetails
                ? v -> sessionDetailsSheet.newInstance(passport)
                        .show(fragment.getChildFragmentManager(), "session_details")
                : null;

        strip.setOnClickListener(listener);
        strip.setVisibility(View.VISIBLE);
    }
}
