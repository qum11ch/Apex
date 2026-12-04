package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

public class seasonRacesCutTest {

    private static JSONObject row(String driverId, String teamId, int position, String text,
                                  String points) throws JSONException {
        return new JSONObject()
                .put("position", String.valueOf(position))
                .put("positionText", text)
                .put("points", points)
                .put("Driver", new JSONObject().put("driverId", driverId))
                .put("Constructor", new JSONObject().put("constructorId", teamId));
    }

    private static JSONObject race(int round, String name, JSONObject... rows) throws JSONException {
        JSONArray array = new JSONArray();

        for (JSONObject row : rows) {
            array.put(row);
        }

        return new JSONObject()
                .put("round", String.valueOf(round))
                .put("raceName", name)
                .put("Results", array);
    }

    private static JSONArray season() throws JSONException {
        return new JSONArray()
                .put(race(1, "Australian Grand Prix",
                        row("norris", "mclaren", 1, "1", "25"),
                        row("piastri", "mclaren", 2, "2", "18"),
                        row("max_verstappen", "red_bull", 3, "3", "15")))
                .put(race(2, "Chinese Grand Prix",
                        row("piastri", "mclaren", 1, "1", "25"),
                        row("max_verstappen", "red_bull", 2, "R", "0")))
                .put(race(3, "Japanese Grand Prix",
                        row("norris", "mclaren", 4, "4", "12")));
    }

    @Test
    public void aDriverGetsOnlyHisRowsInTheJolpicaShape() throws Exception {
        JSONObject answer = seasonRacesCut.driver(season(), 2025, "norris");

        assertNotNull(answer);

        JSONObject table = answer.getJSONObject("MRData").getJSONObject("RaceTable");
        JSONArray races = table.getJSONArray("Races");

        assertEquals("2025", table.getString("season"));
        assertEquals("2", answer.getJSONObject("MRData").getString("total"));
        assertEquals(2, races.length());
        assertEquals("1", races.getJSONObject(0).getString("round"));
        assertEquals("Australian Grand Prix", races.getJSONObject(0).getString("raceName"));
        assertEquals(1, races.getJSONObject(0).getJSONArray("Results").length());
        assertEquals("3", races.getJSONObject(1).getString("round"));
        assertEquals("12", races.getJSONObject(1).getJSONArray("Results")
                .getJSONObject(0).getString("points"));
    }

    @Test
    public void aRoundTheDriverMissedIsLeftOut() throws Exception {
        JSONObject answer = seasonRacesCut.driver(season(), 2025, "max_verstappen");

        assertNotNull(answer);

        JSONArray races = answer.getJSONObject("MRData").getJSONObject("RaceTable")
                .getJSONArray("Races");

        assertEquals(2, races.length());
        assertEquals("R", races.getJSONObject(1).getJSONArray("Results")
                .getJSONObject(0).getString("positionText"));
    }

    @Test
    public void aTeamGetsBothCarsOfEveryRound() throws Exception {
        JSONObject answer = seasonRacesCut.team(season(), 2025, "mclaren");

        assertNotNull(answer);

        JSONArray races = answer.getJSONObject("MRData").getJSONObject("RaceTable")
                .getJSONArray("Races");

        assertEquals(3, races.length());
        assertEquals(2, races.getJSONObject(0).getJSONArray("Results").length());
        assertEquals(1, races.getJSONObject(1).getJSONArray("Results").length());
        assertEquals(1, races.getJSONObject(2).getJSONArray("Results").length());
    }

    @Test
    public void theWayOfWritingATeamIdDoesNotMatter() throws Exception {
        JSONArray races = new JSONArray()
                .put(race(1, "One", row("max_verstappen", "redbull", 1, "1", "25")));

        assertNotNull(seasonRacesCut.team(races, 2025, "red_bull"));
        assertTrue(seasonRacesCut.sameTeam(2025, "red_bull", "redbull"));
    }

    @Test
    public void sauberIsAudiOnlyFrom2026() {
        assertTrue(seasonRacesCut.sameTeam(2026, "sauber", "audi"));
        assertTrue(seasonRacesCut.sameTeam(2026, "audi", "sauber"));
        assertFalse(seasonRacesCut.sameTeam(2025, "sauber", "audi"));
        assertFalse(seasonRacesCut.sameTeam(2026, "sauber", "mclaren"));
    }

    @Test
    public void nothingFoundOrWrongInputGivesNull() throws Exception {
        assertNull(seasonRacesCut.driver(season(), 2025, "hamilton"));
        assertNull(seasonRacesCut.team(season(), 2025, "ferrari"));
        assertNull(seasonRacesCut.driver(null, 2025, "norris"));
        assertNull(seasonRacesCut.driver(season(), 2025, null));
        assertNull(seasonRacesCut.driver(season(), 2025, ""));
        assertNull(seasonRacesCut.driver(new JSONArray(), 2025, "norris"));
    }
}
