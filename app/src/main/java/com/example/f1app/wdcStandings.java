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
            int points = Integer.parseInt(driverObject.getString("points"));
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
