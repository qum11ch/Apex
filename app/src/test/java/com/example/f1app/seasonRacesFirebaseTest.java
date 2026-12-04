package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class seasonRacesFirebaseTest {

    private static Map<String, Object> row(String id, String name, String code, String team,
                                           int position, String positionText, String status,
                                           double points) {
        Map<String, Object> row = new HashMap<>();
        row.put("driverId", id);
        row.put("driverName", name);
        row.put("driverCode", code);
        row.put("constructorId", team);
        row.put("constructorName", team);
        row.put("position", (long) position);
        row.put("positionText", positionText);
        row.put("status", status);
        row.put("laps", 50L);
        row.put("grid", 1L);
        row.put("points", points);
        return row;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> race(String raceName, Map<String, Object>... rows) {
        Map<String, Object> results = new LinkedHashMap<>();

        for (Map<String, Object> row : rows) {
            results.put(String.valueOf(row.get("driverId")), row);
        }

        Map<String, Object> record = new HashMap<>();
        record.put("raceName", raceName);
        record.put("results", results);
        return record;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> oneDriverRace(String raceName) {
        return race(raceName, row("norris", "Lando Norris", "NOR", "mclaren", 1, "1", "Finished", 25));
    }

    @Test
    public void mapNodeIsOrderedByTheNumberOfTheRound() throws Exception {
        Map<String, Object> season = new LinkedHashMap<>();
        season.put("10", oneDriverRace("Ten"));
        season.put("2", oneDriverRace("Two"));
        season.put("1", oneDriverRace("One"));

        JSONArray races = seasonRacesFirebase.fromNode(season);

        assertNotNull(races);
        assertEquals(3, races.length());
        assertEquals("1", races.getJSONObject(0).getString("round"));
        assertEquals("2", races.getJSONObject(1).getString("round"));
        assertEquals("10", races.getJSONObject(2).getString("round"));
        assertEquals("Ten", races.getJSONObject(2).getString("raceName"));
    }

    @Test
    public void listNodeSkipsTheEmptyFirstPlace() throws Exception {
        List<Object> season = new ArrayList<>();
        season.add(null);
        season.add(oneDriverRace("One"));
        season.add(oneDriverRace("Two"));

        JSONArray races = seasonRacesFirebase.fromNode(season);

        assertNotNull(races);
        assertEquals(2, races.length());
        assertEquals("1", races.getJSONObject(0).getString("round"));
        assertEquals("One", races.getJSONObject(0).getString("raceName"));
        assertEquals("2", races.getJSONObject(1).getString("round"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void aRaceHasTheJolpicaShapeOfTheResults() throws Exception {
        Map<String, Object> season = new HashMap<>();
        season.put("5", race("Miami Grand Prix",
                row("maxverstappen", "Max Verstappen", "VER", "redbull", 1, "1", "Finished", 25),
                row("norris", "Lando Norris", "NOR", "mclaren", 19, "R", "Retired", 0)));

        JSONArray races = seasonRacesFirebase.fromNode(season);

        assertNotNull(races);
        JSONArray results = races.getJSONObject(0).getJSONArray("Results");
        assertEquals(2, results.length());

        JSONObject winner = results.getJSONObject(0);
        assertEquals("1", winner.getString("position"));
        assertEquals("VER", winner.getJSONObject("Driver").getString("code"));
        assertEquals("red_bull", winner.getJSONObject("Constructor").getString("constructorId"));

        JSONObject retired = results.getJSONObject(1);
        assertEquals("R", retired.getString("positionText"));
        assertEquals("Retired", retired.getString("status"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void roundsWithoutRowsOrWithABrokenKeyAreLeftOut() throws Exception {
        Map<String, Object> empty = new HashMap<>();
        empty.put("raceName", "Empty");
        empty.put("results", new HashMap<String, Object>());

        Map<String, Object> season = new HashMap<>();
        season.put("1", oneDriverRace("One"));
        season.put("2", empty);
        season.put("3", "not a record");
        season.put("0", oneDriverRace("Zero"));
        season.put("x", oneDriverRace("Letter"));

        JSONArray races = seasonRacesFirebase.fromNode(season);

        assertNotNull(races);
        assertEquals(1, races.length());
        assertEquals("One", races.getJSONObject(0).getString("raceName"));
    }

    @Test
    public void emptyOrWrongInputGivesNothing() {
        assertNull(seasonRacesFirebase.fromNode(null));
        assertNull(seasonRacesFirebase.fromNode("not a map"));
        assertNull(seasonRacesFirebase.fromNode(new HashMap<String, Object>()));
        assertNull(seasonRacesFirebase.fromNode(new ArrayList<Object>()));

        Map<String, Object> onlyEmpty = new HashMap<>();
        Map<String, Object> noRows = new HashMap<>();
        noRows.put("results", new HashMap<String, Object>());
        onlyEmpty.put("1", noRows);
        assertNull(seasonRacesFirebase.fromNode(onlyEmpty));
    }
}
