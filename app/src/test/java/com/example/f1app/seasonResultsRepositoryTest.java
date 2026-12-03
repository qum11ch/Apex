package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class seasonResultsRepositoryTest {

    private static Map<String, Object> row(String driverId, Object position, String positionText,
                                           Object points, String time) {
        Map<String, Object> row = new HashMap<>();

        if (driverId != null) {
            row.put("driverId", driverId);
        }

        row.put("position", position);
        row.put("positionText", positionText);
        row.put("points", points);
        row.put("constructorId", "red");
        row.put("constructorName", "Red");
        row.put("driverName", "Driver " + driverId);
        row.put("driverCode", "DRV");
        row.put("status", "Finished");

        if (time != null) {
            row.put("time", time);
        }

        return row;
    }

    private static Map<String, Object> record(Object results) {
        Map<String, Object> record = new HashMap<>();
        record.put("raceName", "Some Grand Prix");
        record.put("results", results);
        return record;
    }

    private static List<Object> oneRow() {
        List<Object> rows = new ArrayList<>();
        rows.add(row("a", 1L, "1", 25L, "1:30:00.000"));
        return rows;
    }

    @Test
    public void onlySeasonsFrom2021AreSupported() {
        assertTrue(seasonResultsRepository.supported("2021"));
        assertTrue(seasonResultsRepository.supported("2022"));
        assertTrue(seasonResultsRepository.supported("2023"));
        assertTrue(seasonResultsRepository.supported("2026"));
        assertFalse(seasonResultsRepository.supported("2020"));
        assertFalse(seasonResultsRepository.supported("20230"));
        assertFalse(seasonResultsRepository.supported("abcd"));
        assertFalse(seasonResultsRepository.supported(null));
    }

    @Test
    public void roundsAreReadFromAMapByKey() {
        Map<String, Object> node = new HashMap<>();
        node.put("1", record(oneRow()));
        node.put("2", record(oneRow()));
        node.put("x", record(oneRow()));
        node.put("3", "not a record");

        List<standingsCalculator.Round> rounds = seasonResultsRepository.parseRounds(node);

        assertEquals(2, rounds.size());
    }

    @Test
    public void roundsAreReadFromAListWithAnEmptyFirstPlace() {
        List<Object> node = new ArrayList<>();
        node.add(null);
        node.add(record(oneRow()));
        node.add(record(oneRow()));

        List<standingsCalculator.Round> rounds = seasonResultsRepository.parseRounds(node);

        assertEquals(2, rounds.size());
        assertEquals(1, rounds.get(0).round);
        assertEquals(2, rounds.get(1).round);
        assertEquals("Some Grand Prix", rounds.get(0).name);
    }

    @Test
    public void rowFieldsAreReadWhateverTheirType() {
        List<Object> rows = new ArrayList<>();
        rows.add(row("a", 1L, "1", 25L, "1:30:00.000"));
        rows.add(row("b", 20L, "R", "0", null));
        rows.add(row("c", 2.0, "2", "18", null));
        rows.add(row(null, 3L, "3", "abc", null));

        List<Object> node = new ArrayList<>();
        node.add(null);
        node.add(record(rows));

        List<standingsCalculator.Row> parsed = seasonResultsRepository.parseRounds(node).get(0).rows;

        assertEquals(4, parsed.size());
        assertEquals("a", parsed.get(0).driverId);
        assertEquals(1, parsed.get(0).position);
        assertEquals(25.0, parsed.get(0).points, 0.0);
        assertTrue(parsed.get(0).hasTime);
        assertEquals(0, parsed.get(1).position);
        assertFalse(parsed.get(1).hasTime);
        assertEquals(2, parsed.get(2).position);
        assertEquals(18.0, parsed.get(2).points, 0.0);
        assertEquals("", parsed.get(3).driverId);
        assertEquals(0.0, parsed.get(3).points, 0.0);
    }

    @Test
    public void aRowKeyStandsInForAMissingDriverId() {
        Map<String, Object> results = new HashMap<>();
        results.put("max", row(null, 1L, "1", 25L, "1:30:00.000"));

        Map<String, Object> node = new HashMap<>();
        node.put("1", record(results));

        List<standingsCalculator.Row> rows = seasonResultsRepository.parseRounds(node).get(0).rows;

        assertEquals("max", rows.get(0).driverId);
    }

    @Test
    public void buildNeedsARaceProtocolWithRows() {
        Map<String, Object> races = new HashMap<>();
        races.put("1", record(oneRow()));

        Map<String, Object> sprints = new HashMap<>();
        sprints.put("1", record(oneRow()));

        seasonResultsRepository.Data withoutSprints =
                seasonResultsRepository.build("2025", races, null);
        seasonResultsRepository.Data withSprints =
                seasonResultsRepository.build("2025", races, sprints);

        assertNotNull(withoutSprints);
        assertTrue(withoutSprints.sprints.isEmpty());
        assertEquals(1, withSprints.sprints.size());
        assertEquals("2025", withSprints.season);

        assertNull(seasonResultsRepository.build("2025", null, sprints));
        assertNull(seasonResultsRepository.build("2025", new HashMap<String, Object>(), sprints));

        Map<String, Object> empty = new HashMap<>();
        empty.put("1", record(new ArrayList<Object>()));

        assertNull(seasonResultsRepository.build("2025", empty, sprints));
    }

    @Test
    public void lastRaceRoundIgnoresRoundsWithoutRows() {
        Map<String, Object> races = new HashMap<>();
        races.put("1", record(oneRow()));
        races.put("3", record(oneRow()));
        races.put("5", record(new ArrayList<Object>()));

        seasonResultsRepository.Data data = seasonResultsRepository.build("2025", races, null);

        assertEquals(3, data.lastRaceRound());
        assertEquals(2, data.calculate().raceRounds);
    }

    @Test
    public void smallHelpersReadLooseFirebaseValues() {
        assertEquals("25", seasonResultsRepository.text(25.0));
        assertEquals("12.5", seasonResultsRepository.text(12.5));
        assertEquals("25", seasonResultsRepository.text(25L));
        assertEquals("", seasonResultsRepository.text(null));
        assertEquals(7, seasonResultsRepository.integer("7"));
        assertEquals(0, seasonResultsRepository.integer(null));
        assertEquals(0, seasonResultsRepository.integer("x"));
        assertEquals(12.5, seasonResultsRepository.number("12.5"), 0.0);
        assertEquals(0.0, seasonResultsRepository.number("x"), 0.0);
        assertEquals(0.0, seasonResultsRepository.number(Double.NaN), 0.0);
    }
}
