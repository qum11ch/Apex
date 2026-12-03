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

    static final int KIND_CONTENDERS = 0;
    static final int KIND_FIGHT = 1;
    static final int KIND_FINAL = 2;

    private static final String MINUS = "\u2212";
    private static final String DASH = "\u2014";

    private wdcContention() {
    }

    static final class Result {
        final List<winnersWdcList> rows;
        final int openPlace;
        final boolean finished;
        /** Indexes in the standings of the decided places, the first place first. */
        final int[] settledOrder;
        /** Indexes of everyone who can still take the open place. */
        final int[] fight;
        /** Index of the driver who owns the open place now, -1 when there is none. */
        final int holder;

        Result(List<winnersWdcList> rows, int openPlace, boolean finished,
               int[] settledOrder, int[] fight, int holder) {
            this.rows = rows;
            this.openPlace = openPlace;
            this.finished = finished;
            this.settledOrder = settledOrder;
            this.fight = fight;
            this.holder = holder;
        }

        /** The state shared by the toolbar title and the button on the home screen. */
        int kind() {
            if (finished) {
                return KIND_FINAL;
            }

            return openPlace > 1 ? KIND_FIGHT : KIND_CONTENDERS;
        }

        String label(Context context) {
            // qualified: the method of this class would hide the outer static one
            return wdcContention.label(context, kind(), openPlace);
        }
    }

    static String label(Context context, int kind, int place) {
        if (kind == KIND_FINAL) {
            return context.getString(R.string.wdc_x_title_final);
        }

        if (kind == KIND_FIGHT) {
            return context.getString(R.string.wdc_x_title_fight, place);
        }

        return context.getString(R.string.wdc_x_title_contenders);
    }

    static List<winnersWdcList> build(
            Context context,
            List<driversWDCPointsList> standings,
            int maxPoints) {

        return analyze(context, standings, maxPoints).rows;
    }

    static Result analyze(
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

        // The current owner of the open place is the reference for the gaps.
        int holder = fight.isEmpty()
                ? -1
                : fight.contains(openPlace - 1) ? openPlace - 1 : fight.get(0);

        boolean[] used = new boolean[count];
        List<winnersWdcList> result = new ArrayList<>();
        String fixed = context.getString(R.string.wdc_x_status_fixed);

        if (!settled.isEmpty()) {
            result.add(winnersWdcList.header(
                    context.getString(R.string.wdc_section_settled)));

            for (int index : settled) {
                used[index] = true;
                result.add(winnersWdcList.driver(
                        copy(standings.get(index), maxPoints, false),
                        true,
                        fixed,
                        winnersWdcList.KIND_FIXED));
            }
        }

        if (!fight.isEmpty()) {
            result.add(winnersWdcList.header(
                    context.getString(R.string.wdc_section_fight_format, openPlace)));

            for (int index : fight) {
                used[index] = true;

                int gap = points[index] - points[holder];
                String text;

                if (gap == 0) {
                    text = context.getString(R.string.wdc_x_status_pts, "0");
                } else {
                    text = context.getString(R.string.wdc_x_status_pts,
                            (gap > 0 ? "+" : MINUS) + Math.abs(gap));
                }

                result.add(winnersWdcList.driver(
                        copy(standings.get(index), maxPoints, true),
                        false,
                        text,
                        winnersWdcList.KIND_TEXT));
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
                        copy(standings.get(index), maxPoints, false),
                        false,
                        DASH,
                        winnersWdcList.KIND_MUTED));
            }
        }

        return new Result(result, openPlace, count > 0 && fight.isEmpty(),
                toArray(settled), toArray(fight), holder);
    }

    private static int[] toArray(List<Integer> list) {
        int[] out = new int[list.size()];

        for (int i = 0; i < out.length; i++) {
            out[i] = list.get(i);
        }

        return out;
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
