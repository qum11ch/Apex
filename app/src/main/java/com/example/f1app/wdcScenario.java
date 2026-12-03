package com.example.f1app;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * What a driver needs at the next event to take or to lock a place in the championship.
 *
 * The same simplified model as wdcContention: 25-18-15-12-10-8-6-4-2-1 for a race, 8-1 for a
 * sprint, no point for the fastest lap, points are not shared between rivals, ties are ignored.
 * No Android classes here, so it is unit tested.
 */
final class wdcScenario {

    static final int[] RACE_POINTS = {25, 18, 15, 12, 10, 8, 6, 4, 2, 1};
    static final int[] SPRINT_POINTS = {8, 7, 6, 5, 4, 3, 2, 1};

    static final int KIND_SETTLED = 0;
    static final int KIND_HOLDER = 1;
    static final int KIND_CHASER = 2;
    static final int KIND_OVER = 3;

    private wdcScenario() {
    }

    static final class Input {
        /** Current points in the order of the standings. */
        final int[] points;
        /** The driver that was tapped. */
        final int target;
        /** The place in question: the open one, or the decided place of the target. */
        final int place;
        /** Who owns the open place now, -1 when there is none. */
        final int holder;
        /** Everyone who can still take the open place. */
        final int[] fight;
        /** The place of the target is already decided. */
        final boolean settled;
        final boolean hasNext;
        /** The next event is a sprint weekend. */
        final boolean sprint;
        /** The most the events after the next one can give. */
        final int pointsAfter;
        final int eventsAfter;

        Input(int[] points, int target, int place, int holder, int[] fight, boolean settled,
              boolean hasNext, boolean sprint, int pointsAfter, int eventsAfter) {
            this.points = points;
            this.target = target;
            this.place = place;
            this.holder = holder;
            this.fight = fight == null ? new int[0] : fight;
            this.settled = settled;
            this.hasNext = hasNext;
            this.sprint = sprint;
            this.pointsAfter = pointsAfter;
            this.eventsAfter = eventsAfter;
        }
    }

    /** A rival must score at most this many points at the event. */
    static final class Cap {
        final int driver;
        final int max;

        Cap(int driver, int max) {
            this.driver = driver;
            this.max = max;
        }
    }

    /** The own score at the event and the limits it puts on the rivals (strictest first). */
    static final class Plan {
        final int own;
        final List<Cap> caps;

        Plan(int own, List<Cap> caps) {
            this.own = own;
            this.caps = caps;
        }
    }

    static final class Result {
        int kind;
        int maxGain;
        /** The next event and all that follow it. */
        int eventsLeft;
        /** The least own score that locks the place at the next event, null if none does. */
        Plan lock;
        /** The least own score after which the rivals no longer matter, -1 if none. */
        int lockSafeOwn = -1;
        /** Chaser: the least score that takes the place at the next event. */
        Plan take;
        /** Chaser: the same with the best possible own score. */
        Plan takeBest;
        /** Chaser: how many points more than the holder are needed. */
        int needMore;
        /** Holder: the strongest rival of the group. Chaser: the holder. */
        int rival = -1;
        /** Holder: the lead over the rival. Chaser: the gap to the holder. */
        int gap;
        int averagePerEvent;
    }

    static Result analyze(Input in) {
        Result r = new Result();
        r.eventsLeft = in.hasNext ? in.eventsAfter + 1 : 0;

        if (!in.hasNext) {
            r.kind = KIND_OVER;
            return r;
        }

        if (in.settled) {
            r.kind = KIND_SETTLED;
            return r;
        }

        int[] gains = gains(in.sprint);
        int x = in.target;
        boolean holder = x == in.holder;

        r.maxGain = gains[gains.length - 1];
        r.kind = holder ? KIND_HOLDER : KIND_CHASER;

        // lock: nobody can pass the driver even if the rest of the season goes against him
        for (int own : gains) {
            Plan plan = plan(in, x, own, in.pointsAfter, r.maxGain);

            if (plan == null) {
                continue;
            }

            if (r.lock == null) {
                r.lock = plan;
            }

            if (plan.caps.isEmpty()) {
                r.lockSafeOwn = own;
                break;
            }
        }

        if (holder) {
            for (int j : in.fight) {
                if (j != x && (r.rival < 0 || in.points[j] > in.points[r.rival])) {
                    r.rival = j;
                }
            }

            r.gap = r.rival < 0 ? 0 : in.points[x] - in.points[r.rival];
            r.averagePerEvent = ceilDiv(Math.max(r.gap, 0) + 1, r.eventsLeft);
            return r;
        }

        r.rival = in.holder;
        r.gap = in.holder < 0 ? 0 : in.points[in.holder] - in.points[x];
        r.needMore = r.gap + 1;
        r.averagePerEvent = ceilDiv(r.needMore, r.eventsLeft);

        // take: be ahead of the others right after this event (strictly more points)
        for (int own : gains) {
            Plan plan = plan(in, x, own, 1, r.maxGain);

            if (plan != null) {
                r.take = plan;
                break;
            }
        }

        r.takeBest = plan(in, x, r.maxGain, 1, r.maxGain);
        return r;
    }

    /**
     * The limits on the rivals when the driver scores own points.
     * A rival j stays behind while his points + his score + slack do not exceed the driver's.
     * Null when too many rivals are ahead whatever they score.
     */
    private static Plan plan(Input in, int x, int own, int slack, int max) {
        int above = 0;
        List<Cap> caps = new ArrayList<>();

        for (int j = 0; j < in.points.length; j++) {
            if (j == x) {
                continue;
            }

            int cap = in.points[x] + own - slack - in.points[j];

            if (cap < 0) {
                above++;
            } else if (cap < max) {
                caps.add(new Cap(j, cap));
            }
        }

        if (above > in.place - 1) {
            return null;
        }

        Collections.sort(caps, (a, b) -> a.max != b.max
                ? Integer.compare(a.max, b.max)
                : Integer.compare(a.driver, b.driver));

        return new Plan(own, caps);
    }

    /** Every total a driver can take from one weekend, ascending, zero included. */
    static int[] gains(boolean sprint) {
        TreeSet<Integer> set = new TreeSet<>();
        set.add(0);

        for (int race : withZero(RACE_POINTS)) {
            if (!sprint) {
                set.add(race);
                continue;
            }

            for (int small : withZero(SPRINT_POINTS)) {
                set.add(race + small);
            }
        }

        int[] out = new int[set.size()];
        int i = 0;

        for (int value : set) {
            out[i++] = value;
        }

        return out;
    }

    private static int[] withZero(int[] source) {
        int[] out = new int[source.length + 1];
        System.arraycopy(source, 0, out, 0, source.length);
        return out;
    }

    /** The lowest race place that still gives at least this many points, 0: any result, -1: none. */
    static int positionAtLeast(int points) {
        if (points <= 0) {
            return 0;
        }

        for (int place = RACE_POINTS.length; place >= 1; place--) {
            if (RACE_POINTS[place - 1] >= points) {
                return place;
            }
        }

        return -1;
    }

    /** The best race place that gives at most this many points, 0: no points at all. */
    static int positionAtMost(int points) {
        if (points < 1) {
            return 0;
        }

        for (int place = 1; place <= RACE_POINTS.length; place++) {
            if (RACE_POINTS[place - 1] <= points) {
                return place;
            }
        }

        return RACE_POINTS.length + 1;
    }

    static int racePoints(int place) {
        return place >= 1 && place <= RACE_POINTS.length ? RACE_POINTS[place - 1] : 0;
    }

    /** Three letters of the family name, like the codes in the timing: PER, HUL, VER. */
    static String code(String familyName) {
        if (familyName == null) {
            return "";
        }

        String plain = Normalizer.normalize(familyName, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^A-Za-z]", "")
                .toUpperCase(Locale.ROOT);

        return plain.length() <= 3 ? plain : plain.substring(0, 3);
    }

    private static int ceilDiv(int value, int by) {
        return by <= 0 ? value : (value + by - 1) / by;
    }
}
