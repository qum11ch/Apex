package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public class raceSessionFirebaseTest {

    private static Map<String, Object> row(String id, String name, String code, String team,
                                           int position, String positionText, String status,
                                           int laps, double points, String time) {
        Map<String, Object> row = new HashMap<>();
        row.put("driverId", id);
        row.put("driverName", name);
        row.put("driverCode", code);
        row.put("constructorId", team);
        row.put("constructorName", team);
        row.put("position", (long) position);
        row.put("positionText", positionText);
        row.put("status", status);
        row.put("laps", (long) laps);
        row.put("grid", 3L);
        row.put("points", points);

        if (time != null) {
            row.put("time", time);
        }

        return row;
    }

    private static Map<String, Object> record(Map<String, Object>... rows) {
        Map<String, Object> results = new LinkedHashMap<>();

        for (Map<String, Object> row : rows) {
            results.put(String.valueOf(row.get("driverId")), row);
        }

        Map<String, Object> record = new HashMap<>();
        record.put("results", results);
        return record;
    }

    private static JSONObject at(raceSessionFirebase.Loaded loaded, int index) throws Exception {
        return loaded.results.getJSONObject(index);
    }

    @SuppressWarnings("unchecked")
    @Test
    public void protocolWithoutFinishTimesIsPartial() throws Exception {
        // The shape of the 2026 Canadian Grand Prix in the database: no time on any row.
        raceSessionFirebase.Loaded loaded = raceSessionFirebase.fromNode(record(
                row("antonelli", "Andrea Kimi Antonelli", "ANT", "mercedes", 1, "1", "Finished", 68, 25, null),
                row("hamilton", "Lewis Hamilton", "HAM", "ferrari", 2, "2", "Finished", 68, 18, null),
                row("maxverstappen", "Max Verstappen", "VER", "redbull", 3, "3", "Finished", 68, 15, null),
                row("hadjar", "Isack Hadjar", "HAD", "redbull", 5, "5", "Lapped", 67, 10, null),
                row("norris", "Lando Norris", "NOR", "mclaren", 18, "R", "Retired", 38, 0, null)
        ));

        assertNotNull(loaded);
        assertFalse(loaded.complete);
        assertEquals(5, loaded.results.length());
        assertFalse(at(loaded, 0).has("Time"));
        assertEquals("Finished", at(loaded, 0).getString("status"));
        assertEquals("VER", at(loaded, 2).getJSONObject("Driver").getString("code"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void completeProtocolHasTimesLikeJolpica() throws Exception {
        raceSessionFirebase.Loaded loaded = raceSessionFirebase.fromNode(record(
                row("sainz", "Carlos Sainz", "SAI", "ferrari", 1, "1", "Finished", 58, 25, "1:20:26.843"),
                row("leclerc", "Charles Leclerc", "LEC", "ferrari", 2, "2", "Finished", 58, 19, "2.366"),
                row("norris", "Lando Norris", "NOR", "mclaren", 3, "3", "Finished", 58, 15, "+5.904"),
                row("alonso", "Fernando Alonso", "ALO", "astonmartin", 8, "8", "Finished", 58, 4, "105.506")
        ));

        assertNotNull(loaded);
        assertTrue(loaded.complete);
        assertEquals("1:20:26.843", at(loaded, 0).getJSONObject("Time").getString("time"));
        assertEquals("+2.366", at(loaded, 1).getJSONObject("Time").getString("time"));
        assertEquals("+5.904", at(loaded, 2).getJSONObject("Time").getString("time"));
        assertEquals("+1:45.506", at(loaded, 3).getJSONObject("Time").getString("time"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void lappedDriverHasNoTimeAndALapStatus() throws Exception {
        raceSessionFirebase.Loaded loaded = raceSessionFirebase.fromNode(record(
                row("norris", "Lando Norris", "NOR", "mclaren", 1, "1", "Finished", 70, 25, "1:33:53.843"),
                row("stroll", "Lance Stroll", "STR", "astonmartin", 14, "14", "Lapped", 69, 0, "5.009"),
                row("albon", "Alexander Albon", "ALB", "williams", 17, "17", "Lapped", 68, 0, "7.100")
        ));

        assertNotNull(loaded);
        assertTrue(loaded.complete);
        assertFalse(at(loaded, 1).has("Time"));
        assertEquals("+1 Lap", at(loaded, 1).getString("status"));
        assertFalse(at(loaded, 2).has("Time"));
        assertEquals("+2 Laps", at(loaded, 2).getString("status"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void retiredAndNotStartedHaveNoTime() throws Exception {
        raceSessionFirebase.Loaded loaded = raceSessionFirebase.fromNode(record(
                row("antonelli", "Andrea Kimi Antonelli", "ANT", "mercedes", 1, "1", "Finished", 68, 25, "1:40:33.843"),
                row("russell", "George Russell", "RUS", "mercedes", 19, "R", "Retired", 29, 0, null),
                row("arvidlindblad", "Arvid Lindblad", "LIN", "rb", 22, "W", "Did not start", 0, 0, null)
        ));

        assertNotNull(loaded);
        assertTrue(loaded.complete);
        assertFalse(at(loaded, 1).has("Time"));
        assertEquals("R", at(loaded, 1).getString("positionText"));
        assertEquals("W", at(loaded, 2).getString("positionText"));
        assertEquals("Did not start", at(loaded, 2).getString("status"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void fastestLapAndPointsAreWrittenAsJolpicaDoes() throws Exception {
        Map<String, Object> winner = row("antonelli", "Andrea Kimi Antonelli", "ANT", "mercedes",
                1, "1", "Finished", 68, 25, "1:40:33.843");
        winner.put("fastestLapRank", 1L);
        winner.put("fastestLapTime", 114.21);

        Map<String, Object> second = row("hamilton", "Lewis Hamilton", "HAM", "ferrari",
                2, "2", "Finished", 68, 12.5, "+2.366");
        second.put("fastestLapRank", 3L);
        second.put("fastestLapTime", 114.573);

        raceSessionFirebase.Loaded loaded = raceSessionFirebase.fromNode(record(winner, second));

        assertNotNull(loaded);
        JSONObject lap = at(loaded, 0).getJSONObject("FastestLap");
        assertEquals("1", lap.getString("rank"));
        assertEquals("1:54.210", lap.getJSONObject("Time").getString("time"));
        assertEquals("1:54.573", at(loaded, 1).getJSONObject("FastestLap")
                .getJSONObject("Time").getString("time"));
        assertEquals("25", at(loaded, 0).getString("points"));
        assertEquals("12.5", at(loaded, 1).getString("points"));
        assertEquals("Andrea Kimi", at(loaded, 0).getJSONObject("Driver").getString("givenName"));
        assertEquals("Antonelli", at(loaded, 0).getJSONObject("Driver").getString("familyName"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void rowsAreOrderedByPosition() throws Exception {
        raceSessionFirebase.Loaded loaded = raceSessionFirebase.fromNode(record(
                row("c", "Carlos Sainz", "SAI", "williams", 3, "3", "Finished", 50, 15, "+4.000"),
                row("a", "Lando Norris", "NOR", "mclaren", 1, "1", "Finished", 50, 25, "1:30:00.000"),
                row("r", "Fernando Alonso", "ALO", "astonmartin", 20, "R", "Retired", 10, 0, null),
                row("b", "Oscar Piastri", "PIA", "mclaren", 2, "2", "Finished", 50, 18, "+1.000")
        ));

        assertNotNull(loaded);
        JSONArray results = loaded.results;
        assertEquals("NOR", results.getJSONObject(0).getJSONObject("Driver").getString("code"));
        assertEquals("PIA", results.getJSONObject(1).getJSONObject("Driver").getString("code"));
        assertEquals("SAI", results.getJSONObject(2).getJSONObject("Driver").getString("code"));
        assertEquals("ALO", results.getJSONObject(3).getJSONObject("Driver").getString("code"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void constructorIdIsTheKeyOfTheDatabase() throws Exception {
        Map<String, Object> verstappen = row("maxverstappen", "Max Verstappen", "VER", "redbull",
                1, "1", "Finished", 58, 25, "1:20:00.000");
        Map<String, Object> hadjar = row("hadjar", "Isack Hadjar", "HAD", "red_bull",
                2, "2", "Finished", 58, 18, "+1.000");
        Map<String, Object> stroll = row("stroll", "Lance Stroll", "STR", "astonmartin",
                3, "3", "Finished", 58, 15, "+2.000");
        Map<String, Object> russell = row("russell", "George Russell", "RUS", "mercedes",
                4, "4", "Finished", 58, 12, "+3.000");
        Map<String, Object> lindblad = row("lindblad", "Arvid Lindblad", "LIN", "rb",
                5, "5", "Finished", 58, 10, "+4.000");
        Map<String, Object> hulkenberg = row("hulkenberg", "Nico Hulkenberg", "HUL", "sauber",
                6, "6", "Finished", 58, 8, "+5.000");
        hulkenberg.put("constructorName", "");
        stroll.put("constructorName", "");

        raceSessionFirebase.Loaded loaded = raceSessionFirebase.fromNode(
                record(verstappen, hadjar, stroll, russell, lindblad, hulkenberg));

        assertNotNull(loaded);
        assertEquals("red_bull", at(loaded, 0).getJSONObject("Constructor").getString("constructorId"));
        assertEquals("red_bull", at(loaded, 1).getJSONObject("Constructor").getString("constructorId"));
        assertEquals("aston_martin", at(loaded, 2).getJSONObject("Constructor").getString("constructorId"));
        assertEquals("mercedes", at(loaded, 3).getJSONObject("Constructor").getString("constructorId"));
        assertEquals("rb", at(loaded, 4).getJSONObject("Constructor").getString("constructorId"));
        assertEquals("sauber", at(loaded, 5).getJSONObject("Constructor").getString("constructorId"));

        // no constructorName: the name falls back to the same key
        assertEquals("aston_martin", at(loaded, 2).getJSONObject("Constructor").getString("name"));
        assertEquals("sauber", at(loaded, 5).getJSONObject("Constructor").getString("name"));
    }

    @Test
    public void timeAndLapFormatting() {
        assertEquals("1:20:26.843", raceSessionFirebase.displayTime("1:20:26.843", true));
        assertEquals("1:20:26.843", raceSessionFirebase.displayTime("4826.843", true));
        assertEquals("+2.366", raceSessionFirebase.displayTime("2.366", false));
        assertEquals("+2.366", raceSessionFirebase.displayTime("+2.366", false));
        assertEquals("+1:45.506", raceSessionFirebase.displayTime("105.506", false));
        assertEquals("+1:45.506", raceSessionFirebase.displayTime("1:45.506", false));
        assertEquals("1:54.210", raceSessionFirebase.lapTime(114.21));
        assertEquals("2:03.504", raceSessionFirebase.lapTime(123.504));
    }

    @Test
    public void emptyOrWrongInputGivesNothing() {
        assertNull(raceSessionFirebase.fromNode(null));
        assertNull(raceSessionFirebase.fromNode("not a map"));
        assertNull(raceSessionFirebase.fromNode(new HashMap<String, Object>()));

        Map<String, Object> noRows = new HashMap<>();
        noRows.put("results", new HashMap<String, Object>());
        assertNull(raceSessionFirebase.fromNode(noRows));
        assertNull(raceSessionFirebase.build(new ArrayList<raceSessionFirebase.Row>()));
    }
}
