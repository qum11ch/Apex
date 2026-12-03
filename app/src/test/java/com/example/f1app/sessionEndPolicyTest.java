package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class sessionEndPolicyTest {

    private static final long MIN = sessionEndPolicy.MINUTE_MS;

    @Test
    public void raceWindowMatchesTheAgreedValues() {
        sessionEndPolicy.Policy race = sessionEndPolicy.of("race_event");

        assertNotNull(race);
        assertEquals(75 * MIN, race.firstCheckMs);
        assertEquals(150 * MIN, race.deadlineMs);
        assertEquals(105 * MIN, race.offlineMs);
        assertEquals("results", race.endpoint);
    }

    @Test
    public void sprintAndQualifyingValues() {
        sessionEndPolicy.Policy sprint = sessionEndPolicy.of("sprint_event");
        sessionEndPolicy.Policy quali = sessionEndPolicy.of("quali_event");

        assertEquals(35 * MIN, sprint.offlineMs);
        assertEquals("sprint", sprint.endpoint);
        assertEquals(65 * MIN, quali.offlineMs);
        assertEquals("qualifying", quali.endpoint);
    }

    @Test
    public void practiceAndSprintQualiHaveNoResultsCheck() {
        assertFalse(sessionEndPolicy.of("first_practice_event").checksResults());
        assertFalse(sessionEndPolicy.of("third_practice_event").checksResults());
        assertFalse(sessionEndPolicy.of("sprint_quali_event").usesOpenF1());
        assertEquals(50 * MIN, sessionEndPolicy.of("sprint_quali_event").deadlineMs);
    }

    @Test
    public void unknownSessionKeepsTheOldTiming() {
        assertNull(sessionEndPolicy.of("warmup_event"));
        assertNull(sessionEndPolicy.of(null));
    }

    @Test
    public void nextCheckIsFiveMinutesButNeverPastTheDeadline() {
        sessionEndPolicy.Policy race = sessionEndPolicy.of("race_event");

        assertEquals(105 * MIN, sessionEndPolicy.nextCheckAt(100 * MIN, 0, race));
        assertEquals(150 * MIN, sessionEndPolicy.nextCheckAt(148 * MIN, 0, race));
    }

    @Test
    public void deadlineHasATolerance() {
        sessionEndPolicy.Policy race = sessionEndPolicy.of("race_event");

        assertFalse(sessionEndPolicy.deadlineReached(149 * MIN, 0, race));
        assertTrue(sessionEndPolicy.deadlineReached(150 * MIN - 1000, 0, race));
    }

    @Test
    public void firstAlarmIsNowWhenTheWindowIsAlreadyOpen() {
        sessionEndPolicy.Policy race = sessionEndPolicy.of("race_event");

        assertEquals(75 * MIN, sessionEndPolicy.firstAlarmAt(10 * MIN, 0, race));
        assertEquals(90 * MIN, sessionEndPolicy.firstAlarmAt(90 * MIN, 0, race));
    }

    @Test
    public void openF1AsksForTheChequeredFlagInTheSessionWindow() {
        String url = openF1FinishCheck.url(0, sessionEndPolicy.of("race_event"));

        assertTrue(url.startsWith("https://api.openf1.org/v1/race_control?flag=CHEQUERED"));
        assertTrue(url.contains("&date%3E=1970-01-01T00:00:00"));
        assertTrue(url.contains("&date%3C1970-01-01T04:00:00"));
        assertFalse(url.contains("qualifying_phase"));
    }

    @Test
    public void qualifyingWaitsForTheThirdSegment() {
        String url = openF1FinishCheck.url(0, sessionEndPolicy.of("quali_event"));

        assertTrue(url.contains("&qualifying_phase=3"));
    }
}
