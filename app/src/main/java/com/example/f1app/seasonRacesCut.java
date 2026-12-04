package com.example.f1app;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The races of a season (seasonRacesFirebase) or its sprints (seasonSprintsFirebase) cut to one
 * driver or one team, in the shape of the Jolpica answer of /{season}/drivers/{id}/results and
 * /{season}/constructors/{id}/results (or .../sprint): MRData.RaceTable.Races[] with "round",
 * "raceName" and the rows of that driver or team under "Results" (races) or "SprintResults"
 * (sprints).
 *
 * The answer is null when the id is empty or no round has a row of it: the caller then asks
 * Jolpica, so a different way of writing an id never turns into an empty comparison.
 */
final class seasonRacesCut {

    private static final String RACE_ROWS = "Results";
    private static final String SPRINT_ROWS = seasonSprintsFirebase.ROWS;

    private seasonRacesCut() {
    }

    @Nullable
    static JSONObject driver(@Nullable JSONArray races, int year, @Nullable String driverId) {
        return cut(races, year, false, driverId, RACE_ROWS);
    }

    @Nullable
    static JSONObject team(@Nullable JSONArray races, int year, @Nullable String constructorId) {
        return cut(races, year, true, constructorId, RACE_ROWS);
    }

    @Nullable
    static JSONObject driverSprint(@Nullable JSONArray sprints, int year, @Nullable String driverId) {
        return cut(sprints, year, false, driverId, SPRINT_ROWS);
    }

    @Nullable
    static JSONObject teamSprint(@Nullable JSONArray sprints, int year, @Nullable String constructorId) {
        return cut(sprints, year, true, constructorId, SPRINT_ROWS);
    }

    @Nullable
    private static JSONObject cut(@Nullable JSONArray races, int year, boolean team,
                                  @Nullable String wanted, String rowsKey) {
        if (races == null || wanted == null || wanted.isEmpty()) {
            return null;
        }

        try {
            JSONArray out = new JSONArray();

            for (int i = 0; i < races.length(); i++) {
                JSONObject race = races.optJSONObject(i);
                JSONArray rows = race == null ? null : race.optJSONArray(rowsKey);

                if (rows == null) {
                    continue;
                }

                JSONArray mine = new JSONArray();

                for (int j = 0; j < rows.length(); j++) {
                    JSONObject row = rows.optJSONObject(j);

                    if (row != null && belongs(row, year, team, wanted)) {
                        mine.put(row);
                    }
                }

                if (mine.length() == 0) {
                    continue;
                }

                JSONObject one = new JSONObject();
                one.put("round", race.optString("round"));
                one.put("raceName", race.optString("raceName"));
                one.put(rowsKey, mine);
                out.put(one);
            }

            if (out.length() == 0) {
                return null;
            }

            JSONObject table = new JSONObject();
            table.put("season", String.valueOf(year));
            table.put("Races", out);

            JSONObject data = new JSONObject();
            data.put("total", String.valueOf(out.length()));
            data.put("RaceTable", table);

            return new JSONObject().put("MRData", data);
        } catch (JSONException error) {
            return null;
        }
    }

    private static boolean belongs(JSONObject row, int year, boolean team, String wanted) {
        if (!team) {
            JSONObject driver = row.optJSONObject("Driver");

            return driver != null && wanted.equals(driver.optString("driverId"));
        }

        JSONObject constructor = row.optJSONObject("Constructor");

        return constructor != null
                && sameTeam(year, wanted, constructor.optString("constructorId"));
    }

    /** The same team: our protocols may write redbull where the key of the database is red_bull. */
    static boolean sameTeam(int year, @Nullable String a, @Nullable String b) {
        String x = key(a);
        String y = key(b);

        if (x.equals(y)) {
            return true;
        }

        // from 2026 the Sauber entry races as Audi
        return year >= 2026 && sauberOrAudi(x) && sauberOrAudi(y);
    }

    private static boolean sauberOrAudi(String id) {
        return "sauber".equals(id) || "audi".equals(id);
    }

    private static String key(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return "";
        }

        String canonical = constructorColor.canonicalId(id);

        return canonical == null || canonical.isEmpty() ? id : canonical;
    }
}
