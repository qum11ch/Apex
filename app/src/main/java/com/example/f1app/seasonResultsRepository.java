package com.example.f1app;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The raw protocols of one season from our own database:
 * raceResults/{season}/{round} and sprintResults/{season}/{round}.
 *
 * The standings of the seasons from FIRST_SEASON on are summed from these protocols by
 * standingsCalculator. The answer is null when the protocols cannot be used (an older season,
 * no race protocol at all, no network, 8 s timeout): the caller then asks Jolpica.
 *
 * A season without a sprintResults node is normal (no sprints, or none yet). A failed read of
 * either node is not: then nothing is returned, so a half-read season is never summed.
 *
 * A season that is over (before the current year) does not change: once its protocols are seen
 * to be whole (Data.gapFree: rounds 1..N all have rows) they are kept for the whole session.
 * Any other season is kept for KEEP_MS.
 */
final class seasonResultsRepository {

    static final int FIRST_SEASON = 2021;

    interface Callback {
        void onLoaded(@Nullable Data data);
    }

    /** The races and the sprints of one season, as the calculator takes them. */
    static final class Data {
        final String season;
        final List<standingsCalculator.Round> races;
        final List<standingsCalculator.Round> sprints;

        Data(String season, List<standingsCalculator.Round> races,
             List<standingsCalculator.Round> sprints) {
            this.season = season;
            this.races = races;
            this.sprints = sprints;
        }

        /** The number of the last round that has a race protocol; 0 when there is none. */
        int lastRaceRound() {
            int last = 0;

            for (standingsCalculator.Round round : races) {
                if (!round.rows.isEmpty() && round.round > last) {
                    last = round.round;
                }
            }

            return last;
        }

        /**
         * True when the race protocols with rows are numbered 1..N without a gap and no sprint
         * protocol belongs to a round after N. It cannot see a missing sprint or a missing last
         * race: nothing says they should exist. The schedule does, but it is not read for a season
         * that is over.
         */
        boolean gapFree() {
            Set<Integer> have = new HashSet<>();

            for (standingsCalculator.Round round : races) {
                if (!round.rows.isEmpty()) {
                    have.add(round.round);
                }
            }

            if (have.isEmpty()) {
                return false;
            }

            int last = 0;

            for (int round : have) {
                last = Math.max(last, round);
            }

            for (int round = 1; round <= last; round++) {
                if (!have.contains(round)) {
                    return false;
                }
            }

            for (standingsCalculator.Round sprint : sprints) {
                if (!sprint.rows.isEmpty() && sprint.round > last) {
                    return false;
                }
            }

            return true;
        }

        standingsCalculator.Result calculate() {
            return standingsCalculator.compute(races, sprints);
        }
    }

    private static final long TIMEOUT_MS = 8000L;
    private static final long KEEP_MS = 5 * 60 * 1000L;

    /** The stamp of a season that stays for the whole session. */
    private static final long FOREVER = Long.MAX_VALUE;

    private static final Map<String, Data> CACHE = new HashMap<>();
    private static final Map<String, Long> STAMP = new HashMap<>();
    private static Handler main;

    private seasonResultsRepository() {
    }

    /** True for the seasons whose standings are summed from the protocols. */
    static boolean supported(String season) {
        if (season == null || season.length() != 4) {
            return false;
        }

        for (int i = 0; i < 4; i++) {
            if (season.charAt(i) < '0' || season.charAt(i) > '9') {
                return false;
            }
        }

        return Integer.parseInt(season) >= FIRST_SEASON;
    }

    /** True for a supported season before the current year: its protocols do not change. */
    static boolean isFinished(String season) {
        return supported(season)
                && Integer.parseInt(season) < LocalDate.now(ZoneOffset.UTC).getYear();
    }

    // ---------- loading ----------

    static void load(String season, Callback callback) {
        if (!supported(season)) {
            callback.onLoaded(null);
            return;
        }

        Data known = remembered(season);

        if (known != null) {
            callback.onLoaded(known);
            return;
        }

        new Request(season, callback).start();
    }

    /** Forget a season, so the next load reads the database again (pull to refresh). */
    static synchronized void invalidate(String season) {
        CACHE.remove(season);
        STAMP.remove(season);
    }

    private static final class Request {
        final String season;
        final Callback callback;
        final Object[] values = new Object[2];
        final AtomicInteger waiting = new AtomicInteger(2);
        final AtomicBoolean done = new AtomicBoolean(false);
        final Runnable giveUp = new Runnable() {
            @Override
            public void run() {
                fail();
            }
        };

        Request(String season, Callback callback) {
            this.season = season;
            this.callback = callback;
        }

        void start() {
            handler().postDelayed(giveUp, TIMEOUT_MS);
            read("raceResults", 0);
            read("sprintResults", 1);
        }

        void read(String node, final int slot) {
            FirebaseDatabase.getInstance().getReference().child(node).child(season)
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot snapshot) {
                            try {
                                values[slot] = snapshot.exists() ? snapshot.getValue() : null;
                            } catch (RuntimeException error) {
                                fail();
                                return;
                            }

                            if (waiting.decrementAndGet() == 0) {
                                complete();
                            }
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            fail();
                        }
                    });
        }

        void complete() {
            if (!done.compareAndSet(false, true)) {
                return;
            }

            handler().removeCallbacks(giveUp);

            Data data = build(season, values[0], values[1]);

            if (data != null) {
                remember(season, data);
            }

            callback.onLoaded(data);
        }

        void fail() {
            if (!done.compareAndSet(false, true)) {
                return;
            }

            handler().removeCallbacks(giveUp);
            callback.onLoaded(null);
        }
    }

    // ---------- the nodes -> the calculator input ----------

    /** Null when there is no race protocol: sprints alone never make a season. */
    @Nullable
    static Data build(String season, @Nullable Object raceNode, @Nullable Object sprintNode) {
        List<standingsCalculator.Round> races = parseRounds(raceNode);

        if (!hasRows(races)) {
            return null;
        }

        return new Data(season, races, parseRounds(sprintNode));
    }

    private static boolean hasRows(List<standingsCalculator.Round> rounds) {
        for (standingsCalculator.Round round : rounds) {
            if (!round.rows.isEmpty()) {
                return true;
            }
        }

        return false;
    }

    /**
     * The node of one season. Firebase hands keys 1..n back as a List (with an empty first
     * place) when most of them are filled, otherwise as a Map: both are read the same way.
     */
    static List<standingsCalculator.Round> parseRounds(@Nullable Object node) {
        List<standingsCalculator.Round> rounds = new ArrayList<>();

        if (node instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) node).entrySet()) {
                addRound(rounds, String.valueOf(entry.getKey()), entry.getValue());
            }
        } else if (node instanceof List) {
            List<?> list = (List<?>) node;

            for (int i = 0; i < list.size(); i++) {
                addRound(rounds, String.valueOf(i), list.get(i));
            }
        }

        return rounds;
    }

    private static void addRound(List<standingsCalculator.Round> rounds, String key, Object value) {
        if (!(value instanceof Map)) {
            return;
        }

        int number = integer(key);

        if (number <= 0) {
            return;
        }

        Map<?, ?> record = (Map<?, ?>) value;
        rounds.add(new standingsCalculator.Round(
                number, text(record.get("raceName")), parseRows(record.get("results"))));
    }

    private static List<standingsCalculator.Row> parseRows(@Nullable Object results) {
        List<standingsCalculator.Row> rows = new ArrayList<>();

        if (results instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) results).entrySet()) {
                addRow(rows, String.valueOf(entry.getKey()), entry.getValue());
            }
        } else if (results instanceof List) {
            List<?> list = (List<?>) results;

            for (int i = 0; i < list.size(); i++) {
                addRow(rows, "", list.get(i));
            }
        }

        return rows;
    }

    private static void addRow(List<standingsCalculator.Row> rows, String key, Object value) {
        if (!(value instanceof Map)) {
            return;
        }

        Map<?, ?> row = (Map<?, ?>) value;
        String driverId = text(row.get("driverId"));

        if (driverId.isEmpty()) {
            driverId = key;
        }

        int position = standingsCalculator.classifiedPosition(
                text(row.get("positionText")), integer(row.get("position")));

        rows.add(new standingsCalculator.Row(
                driverId,
                text(row.get("driverName")),
                text(row.get("driverCode")),
                text(row.get("constructorId")),
                text(row.get("constructorName")),
                position,
                number(row.get("points")),
                text(row.get("status")),
                !text(row.get("time")).isEmpty()));
    }

    // ---------- small pure helpers ----------

    static String text(@Nullable Object value) {
        if (value == null) {
            return "";
        }

        if (value instanceof Double || value instanceof Float) {
            double number = ((Number) value).doubleValue();

            if (number == Math.rint(number)) {
                return String.valueOf((long) number);
            }
        }

        return String.valueOf(value).trim();
    }

    static int integer(@Nullable Object value) {
        try {
            if (value instanceof Number) {
                return (int) Math.round(((Number) value).doubleValue());
            }

            return value == null ? 0 : Integer.parseInt(String.valueOf(value).trim());
        } catch (RuntimeException error) {
            return 0;
        }
    }

    static double number(@Nullable Object value) {
        try {
            if (value instanceof Number) {
                double number = ((Number) value).doubleValue();
                return Double.isFinite(number) ? number : 0;
            }

            if (value == null) {
                return 0;
            }

            double parsed = Double.parseDouble(String.valueOf(value).trim());
            return Double.isFinite(parsed) ? parsed : 0;
        } catch (RuntimeException error) {
            return 0;
        }
    }

    // ---------- cache ----------

    @Nullable
    private static synchronized Data remembered(String season) {
        Long at = STAMP.get(season);

        if (at == null || (at != FOREVER && System.currentTimeMillis() - at > KEEP_MS)) {
            CACHE.remove(season);
            STAMP.remove(season);
            return null;
        }

        return CACHE.get(season);
    }

    /** A finished season with whole protocols stays for the session; anything else for KEEP_MS. */
    private static synchronized void remember(String season, Data data) {
        CACHE.put(season, data);
        STAMP.put(season, isFinished(season) && data.gapFree()
                ? FOREVER : System.currentTimeMillis());
    }

    private static synchronized Handler handler() {
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }

        return main;
    }
}
