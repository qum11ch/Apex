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
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

public class standingsRepositoryTest {

    private static final String TODAY = "2025-12-03";

    private static Map<String, Object> race(long round, String raceDate, String sprintDate,
                                            boolean canceled) {
        Map<String, Object> sprint = new HashMap<>();
        sprint.put("sprintRaceDate", sprintDate);

        Map<String, Object> race = new HashMap<>();
        race.put("round", round);
        race.put("raceDate", raceDate);
        race.put("Sprint", sprint);

        if (canceled) {
            race.put("Canceled", true);
        }

        return race;
    }

    private static Map<String, Object> schedule() {
        Map<String, Object> schedule = new HashMap<>();
        schedule.put("Australian Grand Prix", race(1, "2025-03-16", "NA", false));
        schedule.put("Chinese Grand Prix", race(2, "2025-03-23", "2025-03-22", false));
        schedule.put("Emilia Romagna Grand Prix", race(3, "2025-05-18", "NA", true));
        schedule.put("Future Grand Prix", race(4, "2026-01-01", "NA", false));
        return schedule;
    }

    private static standingsCalculator.Row row(String id, int position, double points,
                                               boolean hasTime) {
        return new standingsCalculator.Row(id, id.toUpperCase(), id, "red", "Red", position, points,
                "Finished", hasTime);
    }

    private static standingsCalculator.Round round(int number, standingsCalculator.Row... rows) {
        return new standingsCalculator.Round(number, "Round " + number,
                new ArrayList<>(Arrays.asList(rows)));
    }

    private static List<standingsCalculator.Round> list(standingsCalculator.Round... rounds) {
        return new ArrayList<>(Arrays.asList(rounds));
    }

    private static seasonResultsRepository.Data data(boolean hasTime) {
        return new seasonResultsRepository.Data("2025",
                list(round(1, row("a", 1, 25, hasTime), row("b", 2, 18, hasTime)),
                        round(2, row("b", 1, 25, hasTime), row("a", 2, 18, hasTime))),
                list(round(2, row("b", 1, 8, hasTime), row("a", 2, 7, hasTime))));
    }

    private static JSONObject firstList(JSONObject json) throws Exception {
        return json.getJSONObject("MRData").getJSONObject("StandingsTable")
                .getJSONArray("StandingsLists").getJSONObject(0);
    }

    @Test
    public void onlyAYyyyMmDdDateBeforeTodayIsPast() {
        assertTrue(standingsRepository.isPast("2025-03-16", TODAY));
        assertFalse(standingsRepository.isPast(TODAY, TODAY));
        assertFalse(standingsRepository.isPast("2026-03-08", TODAY));
        assertFalse(standingsRepository.isPast("NA", TODAY));
        assertFalse(standingsRepository.isPast("", TODAY));
        assertFalse(standingsRepository.isPast(null, TODAY));
    }

    @Test
    public void expectedRoundsAreThePastNotCanceledOnes() {
        standingsRepository.Expected expected =
                standingsRepository.expectedRounds(schedule(), TODAY, null);

        assertNotNull(expected);
        assertEquals(new HashSet<>(Arrays.asList(1, 2)), expected.races);
        assertEquals(new HashSet<>(Arrays.asList(2)), expected.sprints);
    }

    @Test
    public void expectedRoundsStopAtTheRequestedRound() {
        standingsRepository.Expected expected =
                standingsRepository.expectedRounds(schedule(), TODAY, 1);

        assertEquals(new HashSet<>(Arrays.asList(1)), expected.races);
        assertTrue(expected.sprints.isEmpty());
    }

    @Test
    public void anUnreadableScheduleCannotBeVerified() {
        assertNull(standingsRepository.expectedRounds(null, TODAY, null));
        assertNull(standingsRepository.expectedRounds(new HashMap<String, Object>(), TODAY, null));
        assertNull(standingsRepository.expectedRounds("text", TODAY, null));
    }

    @Test
    public void missingProtocolsAreNamed() {
        standingsRepository.Expected expected =
                standingsRepository.expectedRounds(schedule(), TODAY, null);

        seasonResultsRepository.Data broken = new seasonResultsRepository.Data("2025",
                list(round(1, row("a", 1, 25, true)), round(2)),
                new ArrayList<standingsCalculator.Round>());

        assertEquals(Arrays.asList("race 2", "sprint 2"),
                standingsRepository.missingRounds(broken, expected));
        assertTrue(standingsRepository.missingRounds(data(true), expected).isEmpty());
    }

    @Test
    public void everyPastProtocolPresentMakesTheTableComplete() throws Exception {
        dataChain.Outcome<JSONObject> outcome = standingsRepository.assemble(
                standingsRepository.Kind.DRIVERS, "2025", null, data(true), schedule(), TODAY);

        assertEquals(dataChain.Quality.COMPLETE, outcome.quality);
        assertEquals("rtdb", outcome.source);

        JSONArray entries = firstList(outcome.value).getJSONArray("DriverStandings");

        assertEquals("b", entries.getJSONObject(0).getJSONObject("Driver").getString("driverId"));
        assertEquals("51", entries.getJSONObject(0).getString("points"));
        assertEquals("50", entries.getJSONObject(1).getString("points"));
        assertEquals("2", firstList(outcome.value).getString("round"));
    }

    @Test
    public void missingFinishTimesDoNotMakeAPointsTablePartial() {
        seasonResultsRepository.Data withoutTimes = data(false);

        assertTrue(withoutTimes.calculate().hasTimeGaps());

        dataChain.Outcome<JSONObject> outcome = standingsRepository.assemble(
                standingsRepository.Kind.CONSTRUCTORS, "2025", null, withoutTimes, schedule(),
                TODAY);

        assertEquals(dataChain.Quality.COMPLETE, outcome.quality);
    }

    @Test
    public void aMissingRaceOrSprintProtocolMakesItPartial() {
        seasonResultsRepository.Data noRaceTwo = new seasonResultsRepository.Data("2025",
                list(round(1, row("a", 1, 25, true))),
                list(round(2, row("b", 1, 8, true))));
        seasonResultsRepository.Data noSprint = new seasonResultsRepository.Data("2025",
                list(round(1, row("a", 1, 25, true)), round(2, row("b", 1, 25, true))),
                new ArrayList<standingsCalculator.Round>());

        assertEquals(dataChain.Quality.PARTIAL, standingsRepository.assemble(
                standingsRepository.Kind.DRIVERS, "2025", null, noRaceTwo, schedule(), TODAY).quality);
        assertEquals(dataChain.Quality.PARTIAL, standingsRepository.assemble(
                standingsRepository.Kind.DRIVERS, "2025", null, noSprint, schedule(), TODAY).quality);
    }

    @Test
    public void anUnreadableScheduleMakesItPartial() {
        dataChain.Outcome<JSONObject> outcome = standingsRepository.assemble(
                standingsRepository.Kind.DRIVERS, "2025", null, data(true), null, TODAY);

        assertEquals(dataChain.Quality.PARTIAL, outcome.quality);
        assertNotNull(outcome.value);
    }

    @Test
    public void upToRoundGivesTheTableAfterThatRound() throws Exception {
        dataChain.Outcome<JSONObject> outcome = standingsRepository.assemble(
                standingsRepository.Kind.DRIVERS, "2025", 1, data(true), schedule(), TODAY);

        assertEquals(dataChain.Quality.COMPLETE, outcome.quality);
        assertEquals("1", firstList(outcome.value).getString("round"));

        JSONArray entries = firstList(outcome.value).getJSONArray("DriverStandings");

        assertEquals("a", entries.getJSONObject(0).getJSONObject("Driver").getString("driverId"));
        assertEquals("25", entries.getJSONObject(0).getString("points"));
        assertEquals("18", entries.getJSONObject(1).getString("points"));
    }

    @Test
    public void jolpicaTableWithEntriesIsComplete() throws Exception {
        JSONObject json = new JSONObject("{\"MRData\":{\"StandingsTable\":{\"StandingsLists\":["
                + "{\"season\":\"2025\",\"round\":\"24\",\"DriverStandings\":["
                + "{\"position\":\"1\",\"points\":\"423\"}]}]}}}");

        dataChain.Outcome<JSONObject> outcome =
                standingsRepository.judge(standingsRepository.Kind.DRIVERS, "2025", json);

        assertEquals(dataChain.Quality.COMPLETE, outcome.quality);
        assertEquals("jolpica", outcome.source);
    }

    @Test
    public void jolpicaTableWithoutListsIsOnlyTheEmptyLastResort() throws Exception {
        JSONObject json = new JSONObject(
                "{\"MRData\":{\"StandingsTable\":{\"StandingsLists\":[]}}}");

        dataChain.Outcome<JSONObject> outcome =
                standingsRepository.judge(standingsRepository.Kind.DRIVERS, "2026", json);

        assertEquals(dataChain.Quality.NONE, outcome.quality);
        assertNotNull(outcome.value);
    }

    @Test
    public void jolpicaAnswerForAnotherSeasonOrOtherKindIsNotUsed() throws Exception {
        JSONObject json = new JSONObject("{\"MRData\":{\"StandingsTable\":{\"StandingsLists\":["
                + "{\"season\":\"2024\",\"DriverStandings\":[{\"position\":\"1\"}]}]}}}");

        assertNull(standingsRepository.judge(
                standingsRepository.Kind.DRIVERS, "2025", json).value);
        assertEquals(dataChain.Quality.NONE, standingsRepository.judge(
                standingsRepository.Kind.CONSTRUCTORS, "2024", json).quality);
        assertNull(standingsRepository.judge(
                standingsRepository.Kind.DRIVERS, "2025", new JSONObject("{}")).value);
    }
}
