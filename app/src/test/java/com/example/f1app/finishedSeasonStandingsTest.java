package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class finishedSeasonStandingsTest {

    private static Map<String, Object> row(String driverId, long position, String positionText,
                                           long points) {
        Map<String, Object> row = new HashMap<>();
        row.put("driverId", driverId);
        row.put("position", position);
        row.put("positionText", positionText);
        row.put("points", points);
        row.put("constructorId", "red");
        row.put("constructorName", "Red");
        row.put("driverName", "Driver " + driverId);
        row.put("driverCode", "DRV");
        row.put("status", "Finished");
        row.put("time", "1:30:00.000");
        return row;
    }

    private static Map<String, Object> record(boolean withRows) {
        List<Object> rows = new ArrayList<>();

        if (withRows) {
            rows.add(row("a", 1L, "1", 25L));
        }

        Map<String, Object> record = new HashMap<>();
        record.put("raceName", "Some Grand Prix");
        record.put("results", rows);
        return record;
    }

    /** A season node with a protocol (with rows) for each of the given rounds. */
    private static Map<String, Object> rounds(int... numbers) {
        Map<String, Object> node = new HashMap<>();

        for (int number : numbers) {
            node.put(String.valueOf(number), record(true));
        }

        return node;
    }

    private static seasonResultsRepository.Data season(Object races, Object sprints) {
        seasonResultsRepository.Data data = seasonResultsRepository.build("2025", races, sprints);
        assertNotNull(data);
        return data;
    }

    // ---------- Data.gapFree ----------

    @Test
    public void roundsFromOneWithoutAGapAreWhole() {
        assertTrue(season(rounds(1, 2, 3), null).gapFree());
        assertTrue(season(rounds(1), null).gapFree());
    }

    @Test
    public void aMissingRoundInTheMiddleBreaksIt() {
        assertFalse(season(rounds(1, 2, 4), null).gapFree());
    }

    @Test
    public void aMissingFirstRoundBreaksIt() {
        assertFalse(season(rounds(2, 3), null).gapFree());
    }

    @Test
    public void aRoundWithoutRowsCountsAsMissing() {
        Map<String, Object> races = rounds(1, 3);
        races.put("2", record(false));

        assertFalse(season(races, null).gapFree());
    }

    @Test
    public void aSprintAfterTheLastRaceBreaksIt() {
        assertFalse(season(rounds(1, 2), rounds(3)).gapFree());
        assertTrue(season(rounds(1, 2), rounds(2)).gapFree());
    }

    @Test
    public void aSprintWithoutRowsAfterTheLastRaceIsIgnored() {
        Map<String, Object> sprints = new HashMap<>();
        sprints.put("5", record(false));

        assertTrue(season(rounds(1, 2), sprints).gapFree());
    }

    // ---------- seasonResultsRepository.isFinished ----------

    @Test
    public void aSeasonIsFinishedOnlyBeforeTheCurrentYear() {
        int year = LocalDate.now(ZoneOffset.UTC).getYear();

        assertTrue(seasonResultsRepository.isFinished(String.valueOf(year - 1)));
        assertFalse(seasonResultsRepository.isFinished(String.valueOf(year)));
        assertFalse(seasonResultsRepository.isFinished(String.valueOf(year + 1)));
    }

    @Test
    public void anUnsupportedSeasonIsNeverFinished() {
        assertFalse(seasonResultsRepository.isFinished("2020"));
        assertFalse(seasonResultsRepository.isFinished("abcd"));
        assertFalse(seasonResultsRepository.isFinished(null));
    }

    // ---------- standingsRepository.assembleFinished ----------

    @Test
    public void wholeProtocolsGiveACompleteTableWithoutASchedule() {
        dataChain.Outcome<org.json.JSONObject> outcome = standingsRepository.assembleFinished(
                standingsRepository.Kind.DRIVERS, "2025", season(rounds(1, 2), null));

        assertNotNull(outcome.value);
        assertEquals(dataChain.Quality.COMPLETE, outcome.quality);
        assertEquals(standingsRepository.SOURCE_RTDB, outcome.source);
    }

    @Test
    public void theConstructorsTableIsJudgedTheSameWay() {
        dataChain.Outcome<org.json.JSONObject> outcome = standingsRepository.assembleFinished(
                standingsRepository.Kind.CONSTRUCTORS, "2025", season(rounds(1, 2, 3), null));

        assertNotNull(outcome.value);
        assertEquals(dataChain.Quality.COMPLETE, outcome.quality);
    }

    @Test
    public void aGapInTheProtocolsLeavesTheTableNotComplete() {
        dataChain.Outcome<org.json.JSONObject> outcome = standingsRepository.assembleFinished(
                standingsRepository.Kind.DRIVERS, "2025", season(rounds(1, 3), null));

        assertNotNull(outcome.value);
        assertNotEquals(dataChain.Quality.COMPLETE, outcome.quality);
    }
}
