package com.example.f1app;

import com.google.firebase.database.DataSnapshot;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Shared by the championship screen and the home button: points left and the standings. */
final class wdcStandings {

    static final int POINTS_FOR_SPRINT = 8 + 25;
    static final int POINTS_FOR_CONVENTIONAL = 25;

    private wdcStandings() {
    }

    static final class Remaining {
        final int conventional;
        final int sprint;

        Remaining(int conventional, int sprint) {
            this.conventional = conventional;
            this.sprint = sprint;
        }

        int points() {
            return sprint * POINTS_FOR_SPRINT + conventional * POINTS_FOR_CONVENTIONAL;
        }
    }

    /** The next event and what is left after it. */
    static final class Next {
        final String raceKey;
        final int round;
        final boolean sprint;
        final int conventionalAfter;
        final int sprintAfter;

        Next(String raceKey, int round, boolean sprint, int conventionalAfter, int sprintAfter) {
            this.raceKey = raceKey;
            this.round = round;
            this.sprint = sprint;
            this.conventionalAfter = conventionalAfter;
            this.sprintAfter = sprintAfter;
        }

        int eventsAfter() {
            return conventionalAfter + sprintAfter;
        }

        int pointsAfter() {
            return sprintAfter * POINTS_FOR_SPRINT + conventionalAfter * POINTS_FOR_CONVENTIONAL;
        }
    }

    /** The events after lastRound, split into sprint weekends and the usual ones. */
    static Remaining remaining(DataSnapshot schedule, int lastRound) {
        int sprint = 0;
        int conventional = 0;

        for (DataSnapshot ds : schedule.getChildren()) {
            Integer roundNumber = ds.child("round").getValue(Integer.class);

            if (roundNumber == null || roundNumber <= lastRound) {
                continue;
            }

            String sprintDate = ds.child("Sprint/sprintRaceDate").getValue(String.class);

            if (sprintDate == null || sprintDate.equals("N/A")) {
                conventional++;
            } else {
                sprint++;
            }
        }

        return new Remaining(conventional, sprint);
    }

    /** The first event after lastRound that is not canceled; null when the season is over. */
    static Next next(DataSnapshot schedule, int lastRound) {
        DataSnapshot pick = null;
        int pickRound = Integer.MAX_VALUE;

        for (DataSnapshot ds : schedule.getChildren()) {
            Integer roundNumber = ds.child("round").getValue(Integer.class);

            if (roundNumber == null
                    || roundNumber <= lastRound
                    || roundNumber >= pickRound
                    || ds.child("Canceled").getValue() != null) {
                continue;
            }

            pick = ds;
            pickRound = roundNumber;
        }

        if (pick == null || pick.getKey() == null) {
            return null;
        }

        String sprintDate = pick.child("Sprint/sprintRaceDate").getValue(String.class);
        boolean sprint = sprintDate != null && !sprintDate.equals("N/A");
        Remaining after = remaining(schedule, pickRound);

        return new Next(pick.getKey(), pickRound, sprint, after.conventional, after.sprint);
    }

    /**
     * Points as the screens show them: a whole number. A fraction (12.5 for a shortened race) is
     * rounded and never throws; a missing or unreadable value counts as 0.
     */
    static int parsePoints(String value) {
        if (value == null) {
            return 0;
        }

        try {
            return (int) Math.round(Double.parseDouble(value.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Empty when the season has no standings yet. */
    static List<driversWDCPointsList> parse(
            JSONObject response, String season, int maxPoints) throws JSONException {

        List<driversWDCPointsList> standings = new ArrayList<>();
        JSONObject mrData = response.getJSONObject("MRData");

        if (mrData.getString("total").equals("0")) {
            return standings;
        }

        JSONArray lists = mrData.getJSONObject("StandingsTable")
                .getJSONArray("StandingsLists");

        if (lists.length() == 0) {
            return standings;
        }

        JSONArray driverStandings = lists.getJSONObject(0).getJSONArray("DriverStandings");

        for (int j = 0; j < driverStandings.length(); j++) {
            JSONObject driverObject = driverStandings.getJSONObject(j);
            int points = parsePoints(driverObject.optString("points", "0"));
            String placement = driverObject.getString("positionText");
            JSONObject driver = driverObject.getJSONObject("Driver");
            JSONArray constructors = driverObject.getJSONArray("Constructors");
            JSONObject constructor = constructors.getJSONObject(constructors.length() - 1);

            standings.add(new driversWDCPointsList(
                    driver.getString("givenName"),
                    driver.getString("familyName"),
                    constructor.getString("name"),
                    constructor.getString("constructorId"),
                    season,
                    points,
                    points + maxPoints,
                    false,
                    placement
            ));
        }

        return standings;
    }
}
