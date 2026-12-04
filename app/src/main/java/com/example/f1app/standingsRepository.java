package com.example.f1app;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The points tables (drivers and constructors) of a season, as a Jolpica standings answer.
 *
 * The chain is RTDB -> Jolpica. OpenF1 is never asked for points.
 *
 * 1. RTDB: for the seasons from 2023 the tables are summed from raceResults and sprintResults.
 *    The answer is COMPLETE when every race and every sprint of the schedule that is already
 *    past (the raceDate is before today, not Canceled) has a protocol with rows. Points and
 *    places are all a table shows, so a missing finish time (hasTimeGaps) does NOT make it
 *    partial: that check belongs to the screens of one race, which show times and gaps.
 *    A missing protocol, or a schedule that cannot be read, makes the answer PARTIAL.
 *    The schedule is read at the same time as the protocols, not after them. For a season that is
 *    over (before the current year) the schedule is not read at all: the table is COMPLETE when
 *    the race protocols are numbered 1..N without a gap (seasonResultsRepository.Data.gapFree).
 * 2. Jolpica: the standings answer as it is. A COMPLETE answer ends the chain; a PARTIAL RTDB
 *    answer is kept only as the last resort, when Jolpica gives nothing.
 */
final class standingsRepository {

    enum Kind {DRIVERS, CONSTRUCTORS}

    static final String SOURCE_RTDB = "rtdb";
    static final String SOURCE_JOLPICA = "jolpica";

    private static final String TAG = "StandingsRepository";
    private static final String JOLPICA = "https://api.jolpi.ca/ergast/f1/";
    private static final long SCHEDULE_TIMEOUT_MS = 4000L;

    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private static Handler main;

    /** A table and where it came from. */
    static final class Table {
        final JSONObject json;
        final String source;
        final dataChain.Quality quality;

        Table(JSONObject json, String source, dataChain.Quality quality) {
            this.json = json;
            this.source = source;
            this.quality = quality;
        }
    }

    interface Callback {
        /** Null when no source had an answer. Delivered on the main thread. */
        void onLoaded(@Nullable Table table);
    }

    private standingsRepository() {
    }

    /**
     * @param upToRound null for the latest table, otherwise the table after that round
     */
    static void load(final Kind kind, String season, @Nullable Integer upToRound,
                     final Callback callback) {
        List<dataChain.Source<JSONObject>> sources = new ArrayList<>();
        sources.add(new RtdbSource(kind, season, upToRound));
        sources.add(new JolpicaSource(kind, season, upToRound));

        dataChain.run(sources, dataChain.MAIN, new dataChain.Callback<JSONObject>() {
            @Override
            public void onOutcome(dataChain.Outcome<JSONObject> outcome) {
                if (outcome == null || outcome.value == null) {
                    callback.onLoaded(null);
                    return;
                }

                callback.onLoaded(new Table(outcome.value, outcome.source, outcome.quality));
            }
        });
    }

    // ---------- source 1: our own protocols ----------

    private static final class RtdbSource implements dataChain.Source<JSONObject> {
        final Kind kind;
        final String season;
        final Integer upTo;

        RtdbSource(Kind kind, String season, Integer upTo) {
            this.kind = kind;
            this.season = season;
            this.upTo = upTo;
        }

        @Override
        public String name() {
            return SOURCE_RTDB;
        }

        @Override
        public void load(final dataChain.Callback<JSONObject> callback) {
            if (!seasonResultsRepository.supported(season)) {
                callback.onOutcome(dataChain.Outcome.<JSONObject>none(SOURCE_RTDB));
                return;
            }

            // a season that is over: the protocols alone say whether it is whole, no schedule
            if (upTo == null && seasonResultsRepository.isFinished(season)) {
                seasonResultsRepository.load(season, new seasonResultsRepository.Callback() {
                    @Override
                    public void onLoaded(@Nullable final seasonResultsRepository.Data data) {
                        if (data == null) {
                            android.util.Log.i(TAG, kind + " " + season
                                    + ": no protocols of the season in our database");
                            callback.onOutcome(dataChain.Outcome.<JSONObject>none(SOURCE_RTDB));
                            return;
                        }

                        dataChain.Outcome<JSONObject> outcome = assembleFinished(kind, season, data);

                        if (outcome != null && outcome.quality != dataChain.Quality.COMPLETE) {
                            android.util.Log.i(TAG, kind + " " + season
                                    + ": finished season, but the protocols have a gap: "
                                    + outcome.quality);
                        }

                        callback.onOutcome(outcome);
                    }
                });
                return;
            }

            // the schedule is read next to the protocols, not after them
            final seasonResultsRepository.Data[] protocols = new seasonResultsRepository.Data[1];
            final Object[] schedule = new Object[1];
            final boolean[] got = new boolean[2]; // 0: the protocols, 1: the schedule
            final boolean[] delivered = new boolean[1];

            final Runnable assembleWhenBoth = new Runnable() {
                @Override
                public void run() {
                    if (delivered[0] || !got[0] || !got[1]) {
                        return;
                    }

                    delivered[0] = true;

                    dataChain.Outcome<JSONObject> outcome =
                            assemble(kind, season, upTo, protocols[0], schedule[0], today());

                    explain(kind, season, upTo, protocols[0], schedule[0], outcome);
                    callback.onOutcome(outcome);
                }
            };

            readSchedule(season, new ScheduleCallback() {
                @Override
                public void onLoaded(@Nullable Object node) {
                    schedule[0] = node;
                    got[1] = true;
                    assembleWhenBoth.run();
                }
            });

            seasonResultsRepository.load(season, new seasonResultsRepository.Callback() {
                @Override
                public void onLoaded(@Nullable final seasonResultsRepository.Data data) {
                    if (data == null) {
                        // no protocols: there is nothing to wait for the schedule for
                        if (!delivered[0]) {
                            delivered[0] = true;
                            android.util.Log.i(TAG, kind + " " + season
                                    + ": no protocols of the season in our database");
                            callback.onOutcome(dataChain.Outcome.<JSONObject>none(SOURCE_RTDB));
                        }

                        return;
                    }

                    protocols[0] = data;
                    got[0] = true;
                    assembleWhenBoth.run();
                }
            });
        }
    }

    /** One line in the log when our table is not COMPLETE: which protocols are missing, or why nothing can be checked. */
    private static void explain(Kind kind, String season, @Nullable Integer upToRound,
                                seasonResultsRepository.Data data, @Nullable Object scheduleNode,
                                dataChain.Outcome<JSONObject> outcome) {
        if (outcome == null || outcome.quality == dataChain.Quality.COMPLETE) {
            return;
        }

        Expected expected = expectedRounds(scheduleNode, today(), upToRound);
        String why = expected == null
                ? "the schedule cannot be read"
                : "missing " + missingRounds(limit(data, upToRound), expected);

        android.util.Log.i(TAG, kind + " " + season + ": our table is " + outcome.quality
                + ", " + why);
    }

    /** The RTDB answer for one table: the numbers and how far they can be trusted. */
    static dataChain.Outcome<JSONObject> assemble(Kind kind, String season,
                                                  @Nullable Integer upToRound,
                                                  seasonResultsRepository.Data data,
                                                  @Nullable Object scheduleNode, String today) {
        seasonResultsRepository.Data used = limit(data, upToRound);
        standingsCalculator.Result result = used.calculate();
        int round = used.lastRaceRound();

        JSONObject json = kind == Kind.DRIVERS
                ? jolpicaShape.driverStandings(result, season, round)
                : jolpicaShape.constructorStandings(result, season, round);

        if (json == null) {
            return dataChain.Outcome.<JSONObject>none(SOURCE_RTDB);
        }

        Expected expected = expectedRounds(scheduleNode, today, upToRound);
        boolean verified = expected != null && missingRounds(used, expected).isEmpty();

        if (verified) {
            return dataChain.Outcome.complete(json, SOURCE_RTDB);
        }

        return result.isEmpty()
                ? dataChain.Outcome.empty(json, SOURCE_RTDB)
                : dataChain.Outcome.partial(json, SOURCE_RTDB);
    }

    /**
     * The RTDB answer for the latest table of a season that is over. The schedule is not asked:
     * the table is COMPLETE when the race protocols are numbered 1..N without a gap.
     */
    static dataChain.Outcome<JSONObject> assembleFinished(Kind kind, String season,
                                                          seasonResultsRepository.Data data) {
        standingsCalculator.Result result = data.calculate();
        int round = data.lastRaceRound();

        JSONObject json = kind == Kind.DRIVERS
                ? jolpicaShape.driverStandings(result, season, round)
                : jolpicaShape.constructorStandings(result, season, round);

        if (json == null) {
            return dataChain.Outcome.<JSONObject>none(SOURCE_RTDB);
        }

        if (data.gapFree()) {
            return dataChain.Outcome.complete(json, SOURCE_RTDB);
        }

        return result.isEmpty()
                ? dataChain.Outcome.empty(json, SOURCE_RTDB)
                : dataChain.Outcome.partial(json, SOURCE_RTDB);
    }

    /** The protocols of the rounds up to upToRound; everything when it is null. */
    static seasonResultsRepository.Data limit(seasonResultsRepository.Data data,
                                              @Nullable Integer upToRound) {
        if (upToRound == null) {
            return data;
        }

        return new seasonResultsRepository.Data(
                data.season, upTo(data.races, upToRound), upTo(data.sprints, upToRound));
    }

    private static List<standingsCalculator.Round> upTo(List<standingsCalculator.Round> rounds,
                                                        int last) {
        List<standingsCalculator.Round> kept = new ArrayList<>();

        for (standingsCalculator.Round round : rounds) {
            if (round.round <= last) {
                kept.add(round);
            }
        }

        return kept;
    }

    // ---------- what the schedule says must exist ----------

    /** The races and the sprints that are past and not canceled. */
    static final class Expected {
        final Set<Integer> races = new HashSet<>();
        final Set<Integer> sprints = new HashSet<>();
    }

    /**
     * schedule/season/{season} is a map by race name: round, raceDate (yyyy-MM-dd),
     * Sprint/sprintRaceDate (a date or NA) and Canceled. A round is expected when its date is
     * before today. Null when the schedule cannot be read, so nothing can be verified.
     */
    @Nullable
    static Expected expectedRounds(@Nullable Object node, String today,
                                   @Nullable Integer upToRound) {
        if (!(node instanceof Map) || ((Map<?, ?>) node).isEmpty()) {
            return null;
        }

        Expected expected = new Expected();

        for (Object value : ((Map<?, ?>) node).values()) {
            if (!(value instanceof Map)) {
                continue;
            }

            Map<?, ?> race = (Map<?, ?>) value;
            int round = seasonResultsRepository.integer(race.get("round"));

            if (round <= 0 || (upToRound != null && round > upToRound)
                    || race.get("Canceled") != null) {
                continue;
            }

            if (isPast(seasonResultsRepository.text(race.get("raceDate")), today)) {
                expected.races.add(round);
            }

            Object sprint = race.get("Sprint");

            if (sprint instanceof Map && isPast(seasonResultsRepository.text(
                    ((Map<?, ?>) sprint).get("sprintRaceDate")), today)) {
                expected.sprints.add(round);
            }
        }

        return expected;
    }

    /** A yyyy-MM-dd date strictly before today; NA, N/A and anything else is not a date. */
    static boolean isPast(String date, String today) {
        if (date == null || date.length() != 10 || date.charAt(4) != '-' || date.charAt(7) != '-') {
            return false;
        }

        return date.compareTo(today) < 0;
    }

    /** "race 5" or "sprint 6" for every expected protocol that is missing or has no rows. */
    static List<String> missingRounds(seasonResultsRepository.Data data, Expected expected) {
        List<String> missing = new ArrayList<>();
        Set<Integer> haveRaces = withRows(data.races);
        Set<Integer> haveSprints = withRows(data.sprints);

        for (Integer round : sorted(expected.races)) {
            if (!haveRaces.contains(round)) {
                missing.add("race " + round);
            }
        }

        for (Integer round : sorted(expected.sprints)) {
            if (!haveSprints.contains(round)) {
                missing.add("sprint " + round);
            }
        }

        return missing;
    }

    private static Set<Integer> withRows(List<standingsCalculator.Round> rounds) {
        Set<Integer> have = new HashSet<>();

        for (standingsCalculator.Round round : rounds) {
            if (!round.rows.isEmpty()) {
                have.add(round.round);
            }
        }

        return have;
    }

    private static List<Integer> sorted(Set<Integer> values) {
        List<Integer> list = new ArrayList<>(values);
        java.util.Collections.sort(list);
        return list;
    }

    private static String today() {
        return LocalDate.now(ZoneOffset.UTC).toString();
    }

    // ---------- the schedule of the season ----------

    private interface ScheduleCallback {
        void onLoaded(@Nullable Object node);
    }

    private static void readSchedule(String season, final ScheduleCallback callback) {
        final AtomicBoolean answered = new AtomicBoolean(false);
        final Runnable giveUp = new Runnable() {
            @Override
            public void run() {
                if (answered.compareAndSet(false, true)) {
                    callback.onLoaded(null);
                }
            }
        };

        handler().postDelayed(giveUp, SCHEDULE_TIMEOUT_MS);

        FirebaseDatabase.getInstance().getReference().child("schedule").child("season")
                .child(season)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);

                        Object node = null;

                        try {
                            node = snapshot.exists() ? snapshot.getValue() : null;
                        } catch (RuntimeException error) {
                            node = null;
                        }

                        callback.onLoaded(node);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        if (!answered.compareAndSet(false, true)) {
                            return;
                        }

                        handler().removeCallbacks(giveUp);
                        callback.onLoaded(null);
                    }
                });
    }

    // ---------- source 2: Jolpica ----------

    private static final class JolpicaSource implements dataChain.Source<JSONObject> {
        final Kind kind;
        final String season;
        final Integer upTo;

        JolpicaSource(Kind kind, String season, Integer upTo) {
            this.kind = kind;
            this.season = season;
            this.upTo = upTo;
        }

        @Override
        public String name() {
            return SOURCE_JOLPICA;
        }

        @Override
        public void load(final dataChain.Callback<JSONObject> callback) {
            IO.execute(new Runnable() {
                @Override
                public void run() {
                    callback.onOutcome(fetch());
                }
            });
        }

        private dataChain.Outcome<JSONObject> fetch() {
            if (season == null || !season.matches("\\d{4}") || (upTo != null && upTo < 0)) {
                return dataChain.Outcome.<JSONObject>none(SOURCE_JOLPICA);
            }

            if (upTo != null && upTo == 0) {
                return dataChain.Outcome.empty(emptyTable(), SOURCE_JOLPICA);
            }

            try {
                return judge(kind, season, predictionPointsJson.object(url()));
            } catch (Exception error) {
                return dataChain.Outcome.<JSONObject>none(SOURCE_JOLPICA);
            }
        }

        private String url() {
            return JOLPICA + season + "/" + (upTo == null ? "" : upTo + "/")
                    + (kind == Kind.DRIVERS ? "driverStandings/" : "constructorStandings/")
                    + "?format=json&limit=100";
        }
    }

    private static JSONObject emptyTable() {
        try {
            JSONObject mrData = new JSONObject();
            mrData.put("total", "0");
            mrData.put("StandingsTable", new JSONObject().put("StandingsLists", new JSONArray()));
            return new JSONObject().put("MRData", mrData);
        } catch (Exception error) {
            return new JSONObject();
        }
    }

    /** A table with entries is COMPLETE; a real answer with none is the empty last resort. */
    static dataChain.Outcome<JSONObject> judge(Kind kind, String season, JSONObject json) {
        JSONObject table = json.optJSONObject("MRData") == null
                ? null : json.optJSONObject("MRData").optJSONObject("StandingsTable");

        if (table == null) {
            return dataChain.Outcome.<JSONObject>none(SOURCE_JOLPICA);
        }

        JSONArray lists = table.optJSONArray("StandingsLists");

        if (lists == null || lists.length() == 0) {
            return dataChain.Outcome.empty(json, SOURCE_JOLPICA);
        }

        JSONObject first = lists.optJSONObject(0);

        if (first == null || !season.equals(first.optString("season"))) {
            return dataChain.Outcome.<JSONObject>none(SOURCE_JOLPICA);
        }

        JSONArray entries = first.optJSONArray(
                kind == Kind.DRIVERS ? "DriverStandings" : "ConstructorStandings");

        return entries != null && entries.length() > 0
                ? dataChain.Outcome.complete(json, SOURCE_JOLPICA)
                : dataChain.Outcome.empty(json, SOURCE_JOLPICA);
    }

    private static synchronized Handler handler() {
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }

        return main;
    }
}
