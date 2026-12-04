package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class sessionTimeCheckTest {

    private static standingsCalculator.Row row(String id, int position, String status,
                                               boolean hasTime) {
        return new standingsCalculator.Row(id, id, id.substring(0, 3).toUpperCase(), "team",
                "Team", position, 0, status, hasTime);
    }

    @Test
    public void winnerNeedsTime() {
        assertTrue(sessionTimeCheck.needsTime(1, "Finished"));
        assertTrue(sessionTimeCheck.needsTime(1, null));
        assertTrue(sessionTimeCheck.isGap(1, "Finished", false));
        assertFalse(sessionTimeCheck.isGap(1, "Finished", true));
    }

    @Test
    public void classifiedFinisherNeedsTime() {
        assertTrue(sessionTimeCheck.needsTime(2, "Finished"));
        assertTrue(sessionTimeCheck.needsTime(7, "finished"));
        assertTrue(sessionTimeCheck.needsTime(7, "  Finished  "));
        assertTrue(sessionTimeCheck.isGap(2, "Finished", false));
        assertFalse(sessionTimeCheck.isGap(2, "Finished", true));
    }

    @Test
    public void lappedRetiredAndNotStartedNeedNoTime() {
        assertFalse(sessionTimeCheck.needsTime(11, "Lapped"));
        assertFalse(sessionTimeCheck.needsTime(0, "Retired"));
        assertFalse(sessionTimeCheck.needsTime(0, "Did not start"));
        assertFalse(sessionTimeCheck.needsTime(0, "Finished"));
        assertFalse(sessionTimeCheck.needsTime(5, null));
        assertFalse(sessionTimeCheck.isGap(11, "Lapped", false));
        assertFalse(sessionTimeCheck.isGap(0, "Retired", false));
    }

    @Test
    public void protocolWithoutFinishTimesHasGaps() {
        // The shape of the 2026 Canadian Grand Prix in the database: no time on any row.
        List<standingsCalculator.Row> rows = Arrays.asList(
                row("antonelli", 1, "Finished", false),
                row("hamilton", 2, "Finished", false),
                row("maxverstappen", 3, "Finished", false),
                row("leclerc", 4, "Finished", false),
                row("hadjar", 5, "Lapped", false),
                row("norris", 0, "Retired", false),
                row("arvidlindblad", 0, "Did not start", false)
        );

        assertTrue(sessionTimeCheck.hasGaps(rows));
        assertEquals(Arrays.asList("antonelli", "hamilton", "maxverstappen", "leclerc"),
                sessionTimeCheck.gaps(rows));
    }

    @Test
    public void completeProtocolHasNoGaps() {
        List<standingsCalculator.Row> rows = Arrays.asList(
                row("norris", 1, "Finished", true),
                row("piastri", 2, "Finished", true),
                row("russell", 3, "Finished", true),
                row("stroll", 14, "Lapped", false),
                row("albon", 0, "Retired", false)
        );

        assertFalse(sessionTimeCheck.hasGaps(rows));
        assertTrue(sessionTimeCheck.gaps(rows).isEmpty());
    }

    @Test
    public void oneGapInAnOtherwiseCompleteProtocolIsFound() {
        List<standingsCalculator.Row> rows = Arrays.asList(
                row("norris", 1, "Finished", true),
                row("piastri", 2, "Finished", false),
                row("russell", 3, "Finished", true)
        );

        assertEquals(Collections.singletonList("piastri"), sessionTimeCheck.gaps(rows));
    }

    @Test
    public void emptyAndMissingProtocolsHaveNoGaps() {
        assertFalse(sessionTimeCheck.hasGaps(new ArrayList<standingsCalculator.Row>()));
        assertFalse(sessionTimeCheck.hasGaps(null));
        assertTrue(sessionTimeCheck.gaps(null).isEmpty());
    }

    @Test
    public void nullRowsAreSkipped() {
        List<standingsCalculator.Row> rows = Arrays.asList(
                null,
                row("norris", 1, "Finished", true)
        );

        assertFalse(sessionTimeCheck.hasGaps(rows));
    }
}
