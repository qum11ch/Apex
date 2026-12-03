package com.example.f1app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Season standings from the raw protocols (raceResults and sprintResults of one season).
 *
 * Pure Java: no Firebase, no JSON, no Android classes, so it runs in a plain JUnit test.
 * The repository turns the protocols into {@link Round} objects and hands them over.
 *
 * Points: the sum of the race and the sprint points of every round.
 *
 * Order, as in the FIA regulations, with the races only (a sprint gives points but no place):
 * 1. points; 2. more wins; 3. more second places; 4. more third places; and on down the
 * classified places; 5. the earlier round in which the best result was first reached.
 * A tie that survives all of it is broken by the name, so the order never changes between runs.
 *
 * Constructors are ordered by the same rules, counting the result of each of their cars.
 */
final class standingsCalculator {

    /** Places counted by the tie-break. A grid never has more cars than this. */
    static final int MAX_PLACE = 30;

    private static final int NO_PLACE = Integer.MAX_VALUE;

    private standingsCalculator() {
    }

    /** One line of a protocol. position is 0 for a driver who was not classified. */
    static final class Row {
        final String driverId;
        final String driverName;
        final String driverCode;
        final String constructorId;
        final String constructorName;
        final int position;
        final double points;
        final String status;
        final boolean hasTime;

        Row(String driverId, String driverName, String driverCode, String constructorId,
            String constructorName, int position, double points, String status, boolean hasTime) {
            this.driverId = driverId;
            this.driverName = driverName;
            this.driverCode = driverCode;
            this.constructorId = constructorId;
            this.constructorName = constructorName;
            this.position = position;
            this.points = points;
            this.status = status;
            this.hasTime = hasTime;
        }
    }

    /** One race or one sprint of one round. */
    static final class Round {
        final int round;
        final String name;
        final List<Row> rows;

        Round(int round, String name, List<Row> rows) {
            this.round = round;
            this.name = name;
            this.rows = rows == null ? new ArrayList<Row>() : rows;
        }
    }

    /** One line of a standings table. */
    static final class Entry {
        final int rank;
        final String id;
        final String name;
        final String code;
        final String teamId;
        final String teamName;
        final double points;
        final int wins;
        final int seconds;
        final int thirds;
        final int races;
        final int bestPlace;
        final int bestRound;
        private final int[] places;

        private Entry(int rank, Tally tally) {
            this.rank = rank;
            this.id = tally.id;
            this.name = tally.name;
            this.code = tally.code;
            this.teamId = tally.teamId;
            this.teamName = tally.teamName;
            this.points = tally.cents / 100.0;
            this.wins = tally.places[1];
            this.seconds = tally.places[2];
            this.thirds = tally.places[3];
            this.races = tally.races;
            this.bestPlace = tally.bestPlace == NO_PLACE ? 0 : tally.bestPlace;
            this.bestRound = tally.bestRound == NO_PLACE ? 0 : tally.bestRound;
            this.places = tally.places.clone();
        }

        /** How many times the place (1..MAX_PLACE) was taken in a race. */
        int placeCount(int place) {
            return place >= 1 && place <= MAX_PLACE ? places[place] : 0;
        }
    }

    static final class Result {
        final List<Entry> drivers;
        final List<Entry> constructors;
        final int raceRounds;
        final int sprintRounds;
        /** Rounds that were skipped and rows that could not be used. */
        final List<String> issues;
        /** Finishers on the lead lap whose protocol row has no time: an old or broken protocol. */
        final List<String> missingTime;

        Result(List<Entry> drivers, List<Entry> constructors, int raceRounds, int sprintRounds,
               List<String> issues, List<String> missingTime) {
            this.drivers = Collections.unmodifiableList(drivers);
            this.constructors = Collections.unmodifiableList(constructors);
            this.raceRounds = raceRounds;
            this.sprintRounds = sprintRounds;
            this.issues = Collections.unmodifiableList(issues);
            this.missingTime = Collections.unmodifiableList(missingTime);
        }

        boolean isEmpty() {
            return drivers.isEmpty();
        }

        boolean hasTimeGaps() {
            return !missingTime.isEmpty();
        }
    }

    private static final class Tally {
        final String id;
        String name;
        String code;
        String teamId;
        String teamName;
        int teamRound = -1;
        long cents;
        int races;
        int bestPlace = NO_PLACE;
        int bestRound = NO_PLACE;
        final int[] places = new int[MAX_PLACE + 1];

        Tally(String id) {
            this.id = id;
        }
    }

    /**
     * The place that counts: the number in positionText, or the given position when the text is
     * missing. R, D, W, N, E and the like give 0, so a retirement never counts as a place.
     */
    static int classifiedPosition(String positionText, int position) {
        if (positionText == null || positionText.trim().isEmpty()) {
            return position > 0 ? position : 0;
        }

        String text = positionText.trim();

        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return 0;
            }
        }

        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    static Result compute(List<Round> races, List<Round> sprints) {
        Map<String, Tally> drivers = new HashMap<>();
        Map<String, Tally> teams = new HashMap<>();
        List<String> issues = new ArrayList<>();
        List<String> missingTime = new ArrayList<>();

        int sprintCount = apply(sprints, false, drivers, teams, issues, missingTime);
        int raceCount = apply(races, true, drivers, teams, issues, missingTime);

        return new Result(order(drivers), order(teams), raceCount, sprintCount, issues, missingTime);
    }

    private static int apply(List<Round> rounds, boolean race, Map<String, Tally> drivers,
                             Map<String, Tally> teams, List<String> issues,
                             List<String> missingTime) {
        if (rounds == null) {
            return 0;
        }

        List<Round> sorted = new ArrayList<>();

        for (Round round : rounds) {
            if (round != null) {
                sorted.add(round);
            }
        }

        Collections.sort(sorted, new Comparator<Round>() {
            @Override
            public int compare(Round a, Round b) {
                return Integer.compare(a.round, b.round);
            }
        });

        String kind = race ? "race" : "sprint";
        int used = 0;

        for (Round round : sorted) {
            if (round.rows.isEmpty()) {
                issues.add(kind + " round " + round.round + " has no rows");
                continue;
            }

            used++;

            for (Row row : round.rows) {
                if (row == null || isBlank(row.driverId)) {
                    issues.add(kind + " round " + round.round + ": a row without a driver id");
                    continue;
                }

                long cents = Math.round(row.points * 100.0);
                boolean place = race && row.position >= 1 && row.position <= MAX_PLACE;

                Tally driver = tally(drivers, row.driverId);
                driver.name = firstText(row.driverName, driver.name, row.driverId);
                driver.code = firstText(row.driverCode, driver.code, null);
                add(driver, round.round, cents, race, place ? row.position : 0);

                if (isBlank(row.constructorId)) {
                    issues.add(kind + " round " + round.round + ": " + row.driverId
                            + " has no constructor");
                } else {
                    Tally team = tally(teams, row.constructorId);
                    team.name = firstText(row.constructorName, team.name, row.constructorId);
                    add(team, round.round, cents, race, place ? row.position : 0);
                    follow(driver, round.round, row);
                }

                if (!row.hasTime && needsTime(row)) {
                    missingTime.add(kind + " round " + round.round + ": " + row.driverId);
                }
            }
        }

        return used;
    }

    /** The winner and every driver whose status is plain "Finished" must have a time. */
    private static boolean needsTime(Row row) {
        if (row.position == 1) {
            return true;
        }

        return row.position > 1 && row.status != null && row.status.trim().equalsIgnoreCase("Finished");
    }

    private static void add(Tally tally, int round, long cents, boolean race, int place) {
        tally.cents += cents;

        if (!race) {
            return;
        }

        tally.races++;

        if (place > 0) {
            tally.places[place]++;

            if (place < tally.bestPlace) {
                tally.bestPlace = place;
                tally.bestRound = round;
            }
        }
    }

    /** The latest round decides the team shown next to the driver; a race beats a sprint of the same round. */
    private static void follow(Tally driver, int round, Row row) {
        if (round >= driver.teamRound) {
            driver.teamRound = round;
            driver.teamId = row.constructorId;
            driver.teamName = firstText(row.constructorName, null, row.constructorId);
        }
    }

    private static List<Entry> order(Map<String, Tally> map) {
        List<Tally> list = new ArrayList<>(map.values());

        Collections.sort(list, new Comparator<Tally>() {
            @Override
            public int compare(Tally a, Tally b) {
                return compareTallies(a, b);
            }
        });

        List<Entry> entries = new ArrayList<>(list.size());

        for (int i = 0; i < list.size(); i++) {
            entries.add(new Entry(i + 1, list.get(i)));
        }

        return entries;
    }

    private static int compareTallies(Tally a, Tally b) {
        int result = Long.compare(b.cents, a.cents);

        if (result != 0) {
            return result;
        }

        for (int place = 1; place <= MAX_PLACE; place++) {
            result = Integer.compare(b.places[place], a.places[place]);

            if (result != 0) {
                return result;
            }
        }

        result = Integer.compare(a.bestPlace, b.bestPlace);

        if (result != 0) {
            return result;
        }

        result = Integer.compare(a.bestRound, b.bestRound);

        if (result != 0) {
            return result;
        }

        String left = a.name == null ? a.id : a.name;
        String right = b.name == null ? b.id : b.name;
        result = left.compareToIgnoreCase(right);

        return result != 0 ? result : a.id.compareTo(b.id);
    }

    private static Tally tally(Map<String, Tally> map, String id) {
        Tally tally = map.get(id);

        if (tally == null) {
            tally = new Tally(id);
            map.put(id, tally);
        }

        return tally;
    }

    private static String firstText(String first, String second, String third) {
        if (!isBlank(first)) {
            return first.trim();
        }

        return !isBlank(second) ? second : third;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
