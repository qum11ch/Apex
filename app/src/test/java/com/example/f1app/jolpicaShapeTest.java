package com.example.f1app;

import static org.junit.Assert.assertEquals;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class jolpicaShapeTest {

    private static standingsCalculator.Row row(String id, String name, String team, int position,
                                               double points) {
        return new standingsCalculator.Row(id, name, id.toUpperCase(), team, team + " Team",
                position, points, "Finished", true);
    }

    private static standingsCalculator.Result result() {
        List<standingsCalculator.Round> races = new ArrayList<>();
        races.add(new standingsCalculator.Round(1, "Round 1", new ArrayList<>(Arrays.asList(
                row("verstappen", "Max Verstappen", "red_bull", 1, 25),
                row("de_vries", "Nyck de Vries", "alphatauri", 2, 12.5)))));
        return standingsCalculator.compute(races, new ArrayList<standingsCalculator.Round>());
    }

    @Test
    public void pointsAreWrittenWithoutATrailingZero() {
        assertEquals("25", jolpicaShape.formatPoints(25.0));
        assertEquals("12.5", jolpicaShape.formatPoints(12.5));
        assertEquals("6.25", jolpicaShape.formatPoints(6.25));
        assertEquals("0", jolpicaShape.formatPoints(0));
        assertEquals("100", jolpicaShape.formatPoints(100));
    }

    @Test
    public void namesAreSplitIntoGivenAndFamilyName() {
        assertEquals("Verstappen", jolpicaShape.familyName("Max Verstappen"));
        assertEquals("Max", jolpicaShape.givenName("Max Verstappen"));
        assertEquals("Antonelli", jolpicaShape.familyName("Andrea Kimi Antonelli"));
        assertEquals("Andrea Kimi", jolpicaShape.givenName("Andrea Kimi Antonelli"));
        assertEquals("de Vries", jolpicaShape.familyName("Nyck de Vries"));
        assertEquals("Nyck", jolpicaShape.givenName("Nyck de Vries"));
        assertEquals("Madonna", jolpicaShape.familyName("Madonna"));
        assertEquals("", jolpicaShape.givenName("Madonna"));
        assertEquals("", jolpicaShape.familyName(null));
        assertEquals("", jolpicaShape.givenName("  "));
    }

    @Test
    public void driverStandingsHaveTheJolpicaShape() throws Exception {
        JSONObject json = jolpicaShape.driverStandings(result(), "2025", 3);

        JSONObject mrData = json.getJSONObject("MRData");
        JSONObject table = mrData.getJSONObject("StandingsTable");
        JSONObject list = table.getJSONArray("StandingsLists").getJSONObject(0);
        JSONArray entries = list.getJSONArray("DriverStandings");

        assertEquals("2", mrData.getString("total"));
        assertEquals("2025", table.getString("season"));
        assertEquals("2025", list.getString("season"));
        assertEquals("3", list.getString("round"));
        assertEquals(2, entries.length());

        JSONObject first = entries.getJSONObject(0);

        assertEquals("1", first.getString("position"));
        assertEquals("1", first.getString("positionText"));
        assertEquals("25", first.getString("points"));
        assertEquals("1", first.getString("wins"));
        assertEquals("verstappen", first.getJSONObject("Driver").getString("driverId"));
        assertEquals("Max", first.getJSONObject("Driver").getString("givenName"));
        assertEquals("Verstappen", first.getJSONObject("Driver").getString("familyName"));
        assertEquals("VERSTAPPEN", first.getJSONObject("Driver").getString("code"));
        assertEquals("red_bull",
                first.getJSONArray("Constructors").getJSONObject(0).getString("constructorId"));

        JSONObject second = entries.getJSONObject(1);

        assertEquals("12.5", second.getString("points"));
        assertEquals("de Vries", second.getJSONObject("Driver").getString("familyName"));
    }

    @Test
    public void constructorStandingsHaveTheJolpicaShape() throws Exception {
        JSONObject json = jolpicaShape.constructorStandings(result(), "2025", 3);

        JSONArray entries = json.getJSONObject("MRData").getJSONObject("StandingsTable")
                .getJSONArray("StandingsLists").getJSONObject(0)
                .getJSONArray("ConstructorStandings");

        assertEquals(2, entries.length());
        assertEquals("red_bull", entries.getJSONObject(0).getJSONObject("Constructor")
                .getString("constructorId"));
        assertEquals("red_bull Team", entries.getJSONObject(0).getJSONObject("Constructor")
                .getString("name"));
        assertEquals("25", entries.getJSONObject(0).getString("points"));
    }

    @Test
    public void anEmptyTableHasNoListsLikeJolpicaBeforeTheSeason() throws Exception {
        standingsCalculator.Result empty = standingsCalculator.compute(
                new ArrayList<standingsCalculator.Round>(),
                new ArrayList<standingsCalculator.Round>());

        JSONObject json = jolpicaShape.driverStandings(empty, "2026", 0);

        assertEquals("0", json.getJSONObject("MRData").getString("total"));
        assertEquals(0, json.getJSONObject("MRData").getJSONObject("StandingsTable")
                .getJSONArray("StandingsLists").length());
    }
}
