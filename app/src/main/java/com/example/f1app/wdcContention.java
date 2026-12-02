package com.example.f1app;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits the driver standings into places that are already decided,
 * the first place that is still open and everyone else.
 *
 * Simplified model: the best place assumes the driver scores every remaining
 * point, the worst place assumes every rival who can overtake him does.
 * Points are not shared between rivals and tie-breaks are ignored.
 */
final class wdcContention {

    private wdcContention() {
    }

    static List<winnersWdcList> build(
            Context context,
            List<driversWDCPointsList> standings,
            int maxPoints) {

        int count = standings.size();
        int[] points = new int[count];
        int[] best = new int[count];
        int[] worst = new int[count];

        for (int i = 0; i < count; i++) {
            points[i] = standings.get(i).getCurrentPoints();
        }

        for (int i = 0; i < count; i++) {
            if (maxPoints <= 0) {
                // Season is over: the official order is final.
                best[i] = i + 1;
                worst[i] = i + 1;
                continue;
            }

            int surelyAhead = 0;
            int canOvertake = 0;

            for (int j = 0; j < count; j++) {
                if (j == i) {
                    continue;
                }

                if (points[j] > points[i] + maxPoints) {
                    surelyAhead++;
                }

                if (points[j] + maxPoints > points[i]) {
                    canOvertake++;
                }
            }

            best[i] = 1 + surelyAhead;
            worst[i] = 1 + canOvertake;
        }

        List<Integer> settled = new ArrayList<>();
        List<Integer> fight = new ArrayList<>();
        int openPlace = 0;

        for (int place = 1; place <= count; place++) {
            List<Integer> candidates = new ArrayList<>();

            for (int i = 0; i < count; i++) {
                if (best[i] <= place && place <= worst[i]) {
                    candidates.add(i);
                }
            }

            if (candidates.isEmpty()) {
                candidates.add(place - 1);
            }

            if (candidates.size() == 1) {
                settled.add(candidates.get(0));
            } else {
                fight = candidates;
                openPlace = place;
                break;
            }
        }

        boolean[] used = new boolean[count];
        List<winnersWdcList> result = new ArrayList<>();

        if (!settled.isEmpty()) {
            result.add(winnersWdcList.header(
                    context.getString(R.string.wdc_section_settled)));

            for (int index : settled) {
                used[index] = true;
                result.add(winnersWdcList.driver(
                        copy(standings.get(index), maxPoints, false), true));
            }
        }

        if (!fight.isEmpty()) {
            result.add(winnersWdcList.header(
                    context.getString(R.string.wdc_section_fight_format, openPlace)));

            for (int index : fight) {
                used[index] = true;
                result.add(winnersWdcList.driver(
                        copy(standings.get(index), maxPoints, true), false));
            }

            boolean restHeaderAdded = false;

            for (int index = 0; index < count; index++) {
                if (used[index]) {
                    continue;
                }

                if (!restHeaderAdded) {
                    result.add(winnersWdcList.header(
                            context.getString(R.string.wdc_section_rest)));
                    restHeaderAdded = true;
                }

                result.add(winnersWdcList.driver(
                        copy(standings.get(index), maxPoints, false), false));
            }
        }

        return result;
    }

    private static driversWDCPointsList copy(
            driversWDCPointsList source,
            int maxPoints,
            boolean canReach) {

        return new driversWDCPointsList(
                source.getDriverName(),
                source.getDriverFamilyName(),
                source.getDriverTeam(),
                source.getConstructorId(),
                source.getSeason(),
                source.getCurrentPoints(),
                source.getCurrentPoints() + maxPoints,
                canReach,
                source.getPlacement()
        );
    }
}
