package com.example.f1app;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The one rule for "this protocol has no finish time where it must have one".
 *
 * Pure Java: no Firebase, no JSON, no Android classes, so it runs in a plain JUnit test.
 *
 * The winner and every classified driver whose status is plain "Finished" must have a time.
 * A lapped driver, a retirement, a driver who did not start and a disqualified driver have none,
 * and that is normal. The position is the classified place (a number in positionText), 0 for
 * R, D, W and the like, as standingsCalculator.classifiedPosition gives it.
 *
 * Who asks:
 * - the screens of ONE race or sprint (the results tabs, the podium, the summary) show times and
 *   gaps, so a protocol with a gap is only PARTIAL there and Jolpica is asked first;
 * - the standings tables do NOT ask: points and places are all a table shows.
 */
final class sessionTimeCheck {

    private sessionTimeCheck() {
    }

    /** True for the winner and for a classified driver with the plain status "Finished". */
    static boolean needsTime(int position, @Nullable String status) {
        if (position == 1) {
            return true;
        }

        return position > 1 && status != null && status.trim().equalsIgnoreCase("Finished");
    }

    /** A row that must have a finish time and has none. */
    static boolean isGap(int position, @Nullable String status, boolean hasTime) {
        return !hasTime && needsTime(position, status);
    }

    /** The driver ids of the rows with a gap, in the order of the protocol. */
    static List<String> gaps(@Nullable List<standingsCalculator.Row> rows) {
        List<String> missing = new ArrayList<>();

        if (rows == null) {
            return missing;
        }

        for (standingsCalculator.Row row : rows) {
            if (row != null && isGap(row.position, row.status, row.hasTime)) {
                missing.add(row.driverId);
            }
        }

        return missing;
    }

    /** True when at least one row has a gap. An empty protocol has none: it has no rows at all. */
    static boolean hasGaps(@Nullable List<standingsCalculator.Row> rows) {
        return !gaps(rows).isEmpty();
    }
}
