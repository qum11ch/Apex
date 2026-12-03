package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class standingsCalculatorTest {

    private static standingsCalculator.Row row(String id, String team, int position, double points) {
        return new standingsCalculator.Row(id, id.toUpperCase(Locale.ROOT),
                id.toUpperCase(Locale.ROOT), team, team.toUpperCase(Locale.ROOT), position, points,
                position > 0 ? "Finished" : "Retired", true);
    }

    private static standingsCalculator.Row named(String id, String name, int position,
                                                 double points) {
        return new standingsCalculator.Row(id, name, id, "team", "Team", position, points,
                position > 0 ? "Finished" : "Retired", true);
    }

    private static standingsCalculator.Row full(String id, int position, String status,
                                                boolean hasTime) {
        return new standingsCalculator.Row(id, id, id, "team", "Team", position, 0, status, hasTime);
    }

    private static standingsCalculator.Round round(int number, standingsCalculator.Row... rows) {
        return new standingsCalculator.Round(number, "Round " + number,
                new ArrayList<>(Arrays.asList(rows)));
    }

    private static List<standingsCalculator.Round> list(standingsCalculator.Round... rounds) {
        return new ArrayList<>(Arrays.asList(rounds));
    }

    private static List<standingsCalculator.Round> none() {
        return new ArrayList<>();
    }

    @Test
    public void pointsAreTheSumOfRacesAndSprints() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("a", "red", 1, 25), row("b", "red", 2, 18))),
                list(round(1, row("b", "red", 1, 8), row("a", "red", 2, 7))));

        assertEquals("a", result.drivers.get(0).id);
        assertEquals(32.0, result.drivers.get(0).points, 0.0);
        assertEquals("b", result.drivers.get(1).id);
        assertEquals(26.0, result.drivers.get(1).points, 0.0);
        assertEquals(1, result.raceRounds);
        assertEquals(1, result.sprintRounds);
        assertEquals(1, result.drivers.get(0).rank);
        assertEquals(2, result.drivers.get(1).rank);
    }

    @Test
    public void sprintGivesPointsButNoPlace() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("a", "red", 3, 10), row("b", "red", 2, 15))),
                list(round(1, row("a", "red", 1, 5))));

        standingsCalculator.Entry a = result.drivers.get(1);

        assertEquals("b", result.drivers.get(0).id);
        assertEquals("a", a.id);
        assertEquals(15.0, a.points, 0.0);
        assertEquals(0, a.wins);
        assertEquals(0, a.placeCount(1));
        assertEquals(1, a.races);
    }

    @Test
    public void moreWinsBeatEqualPointsInAnyInputOrder() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("b", "red", 2, 10), row("a", "red", 1, 10))), none());

        assertEquals("a", result.drivers.get(0).id);
        assertEquals(1, result.drivers.get(0).wins);
        assertEquals("b", result.drivers.get(1).id);
    }

    @Test
    public void moreSecondPlacesBeatEqualPointsAndWins() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("c", "red", 1, 0), row("b", "red", 3, 10),
                        row("a", "red", 2, 10))), none());

        assertEquals("a", result.drivers.get(0).id);
        assertEquals("b", result.drivers.get(1).id);
        assertEquals("c", result.drivers.get(2).id);
        assertEquals(1, result.drivers.get(0).seconds);
        assertEquals(1, result.drivers.get(1).thirds);
    }

    @Test
    public void moreThirdPlacesBeatEqualPointsAfterWinsAndSeconds() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("c", "red", 1, 0), row("d", "red", 2, 0),
                        row("b", "red", 4, 10), row("a", "red", 3, 10))), none());

        assertEquals("a", result.drivers.get(0).id);
        assertEquals("b", result.drivers.get(1).id);
    }

    @Test
    public void deeperPlacesCountAfterThat() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("b", "red", 6, 10), row("a", "red", 5, 10))), none());

        assertEquals("a", result.drivers.get(0).id);
        assertEquals(1, result.drivers.get(0).placeCount(5));
        assertEquals(0, result.drivers.get(0).placeCount(6 + 100));
    }

    @Test
    public void earlierBestResultBreaksAFullTie() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("a", "red", 1, 25), row("b", "red", 2, 18)),
                        round(2, row("b", "red", 1, 25), row("a", "red", 2, 18))), none());

        assertEquals(43.0, result.drivers.get(0).points, 0.0);
        assertEquals(43.0, result.drivers.get(1).points, 0.0);
        assertEquals("a", result.drivers.get(0).id);
        assertEquals(1, result.drivers.get(0).bestRound);
        assertEquals(2, result.drivers.get(1).bestRound);
    }

    @Test
    public void unclassifiedDriverTakesNoPlace() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("a", "red", 0, 0))), none());

        standingsCalculator.Entry a = result.drivers.get(0);

        assertEquals(0, a.wins);
        assertEquals(0, a.bestPlace);
        assertEquals(0, a.bestRound);
        assertEquals(1, a.races);
    }

    @Test
    public void aTieThatSurvivesIsBrokenByNameInAnyInputOrder() {
        standingsCalculator.Result first = standingsCalculator.compute(
                list(round(1, named("zed", "Zed", 0, 0), named("alpha", "Alpha", 0, 0))), none());
        standingsCalculator.Result second = standingsCalculator.compute(
                list(round(1, named("alpha", "Alpha", 0, 0), named("zed", "Zed", 0, 0))), none());

        assertEquals("alpha", first.drivers.get(0).id);
        assertEquals("alpha", second.drivers.get(0).id);
    }

    @Test
    public void constructorsSumBothCarsAndDriversFollowTheLatestTeam() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("a", "red", 1, 25), row("b", "red", 2, 18),
                                row("c", "mc", 3, 15)),
                        round(2, row("a", "mc", 1, 25))), none());

        assertEquals("red", result.constructors.get(0).id);
        assertEquals(43.0, result.constructors.get(0).points, 0.0);
        assertEquals(1, result.constructors.get(0).wins);
        assertEquals("mc", result.constructors.get(1).id);
        assertEquals(40.0, result.constructors.get(1).points, 0.0);
        assertEquals(1, result.constructors.get(1).wins);

        standingsCalculator.Entry a = result.drivers.get(0);

        assertEquals("a", a.id);
        assertEquals(50.0, a.points, 0.0);
        assertEquals("mc", a.teamId);
        assertEquals("MC", a.teamName);
    }

    @Test
    public void pointsAreSummedInHundredths() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("a", "red", 1, 0.1)), round(2, row("a", "red", 1, 0.1)),
                        round(3, row("a", "red", 1, 0.1))), none());

        assertEquals(0.3, result.drivers.get(0).points, 0.0);
    }

    @Test
    public void sprintsAloneGivePointsButNoRaceRounds() {
        standingsCalculator.Result result = standingsCalculator.compute(
                none(), list(round(1, row("a", "red", 1, 8))));

        assertEquals(8.0, result.drivers.get(0).points, 0.0);
        assertEquals(0, result.raceRounds);
        assertEquals(1, result.sprintRounds);
        assertEquals(0, result.drivers.get(0).races);
    }

    @Test
    public void missingTimesAreFoundOnlyWhereATimeIsExpected() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, full("w", 1, "Finished", false), full("s", 2, "Finished", false),
                        full("l", 15, "+1 Lap", false), full("r", 0, "Retired", false),
                        full("t", 3, "Finished", true))), none());

        assertTrue(result.hasTimeGaps());
        assertEquals(Arrays.asList("race round 1: w", "race round 1: s"), result.missingTime);
    }

    @Test
    public void completeTimesGiveNoGaps() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, full("w", 1, "Finished", true))), none());

        assertFalse(result.hasTimeGaps());
    }

    @Test
    public void emptyRoundsAndBadRowsAreReportedAndSkipped() {
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, row("a", "red", 1, 25), row(" ", "red", 2, 18)),
                        round(2)), none());

        assertEquals(1, result.raceRounds);
        assertEquals(1, result.drivers.size());
        assertTrue(result.issues.contains("race round 1: a row without a driver id"));
        assertTrue(result.issues.contains("race round 2 has no rows"));
    }

    @Test
    public void aDriverWithoutAConstructorStillScores() {
        standingsCalculator.Row loose = new standingsCalculator.Row("a", "A", "A", "", "", 1, 25,
                "Finished", true);
        standingsCalculator.Result result = standingsCalculator.compute(
                list(round(1, loose)), none());

        assertEquals(25.0, result.drivers.get(0).points, 0.0);
        assertTrue(result.constructors.isEmpty());
        assertTrue(result.issues.contains("race round 1: a has no constructor"));
    }

    @Test
    public void nullInputsGiveAnEmptyResult() {
        standingsCalculator.Result result = standingsCalculator.compute(null, null);

        assertTrue(result.isEmpty());
        assertEquals(0, result.raceRounds);
    }

    @Test
    public void classifiedPositionReadsTheTextFirst() {
        assertEquals(5, standingsCalculator.classifiedPosition("5", 0));
        assertEquals(7, standingsCalculator.classifiedPosition(" 7 ", 0));
        assertEquals(0, standingsCalculator.classifiedPosition("R", 3));
        assertEquals(0, standingsCalculator.classifiedPosition("D", 4));
        assertEquals(3, standingsCalculator.classifiedPosition("", 3));
        assertEquals(3, standingsCalculator.classifiedPosition(null, 3));
        assertEquals(0, standingsCalculator.classifiedPosition(null, 0));
    }
}
