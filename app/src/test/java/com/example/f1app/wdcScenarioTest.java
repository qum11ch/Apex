package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class wdcScenarioTest {

    // 100, 90 and 10 points; one more event after the next one (25 points)
    private static wdcScenario.Input twoFight(int target) {
        return new wdcScenario.Input(new int[]{100, 90, 10}, target, 1, 0,
                new int[]{0, 1}, false, true, false, 25, 1);
    }

    @Test
    public void sprintWeekendGivesUpTo33Points() {
        int[] gains = wdcScenario.gains(true);

        assertEquals(0, gains[0]);
        assertEquals(33, gains[gains.length - 1]);
        assertTrue(java.util.Arrays.binarySearch(gains, 26) >= 0);
    }

    @Test
    public void raceWeekendGivesUpTo25Points() {
        int[] gains = wdcScenario.gains(false);

        assertEquals(25, gains[gains.length - 1]);
        assertTrue(java.util.Arrays.binarySearch(gains, 12) >= 0);
    }

    @Test
    public void positionsMatchThePointsTable() {
        assertEquals(4, wdcScenario.positionAtLeast(11));
        assertEquals(0, wdcScenario.positionAtLeast(0));
        assertEquals(-1, wdcScenario.positionAtLeast(26));
        assertEquals(6, wdcScenario.positionAtMost(8));
        assertEquals(7, wdcScenario.positionAtMost(7));
        assertEquals(0, wdcScenario.positionAtMost(0));
        assertEquals(12, wdcScenario.racePoints(4));
    }

    @Test
    public void holderNeedsAResultAndTheRivalMustStayPointless() {
        wdcScenario.Result r = wdcScenario.analyze(twoFight(0));

        assertEquals(wdcScenario.KIND_HOLDER, r.kind);
        assertNotNull(r.lock);
        assertEquals(15, r.lock.own);
        assertEquals(1, r.lock.caps.size());
        assertEquals(1, r.lock.caps.get(0).driver);
        assertEquals(0, r.lock.caps.get(0).max);
        assertEquals(-1, r.lockSafeOwn);
        assertEquals(10, r.gap);
    }

    @Test
    public void chaserNeedsToBeatTheHolderByTheGapPlusOne() {
        wdcScenario.Result r = wdcScenario.analyze(twoFight(1));

        assertEquals(wdcScenario.KIND_CHASER, r.kind);
        assertEquals(11, r.needMore);
        assertEquals(12, r.take.own);
        assertEquals(1, r.take.caps.get(0).max);
        assertEquals(25, r.takeBest.own);
        assertEquals(14, r.takeBest.caps.get(0).max);
        assertNull(r.lock);
        assertEquals(6, r.averagePerEvent);
    }

    @Test
    public void lastEventWithABigLeadNeedsNothingFromTheRivals() {
        wdcScenario.Input in = new wdcScenario.Input(new int[]{200, 100, 50}, 0, 1, 0,
                new int[]{0, 1}, false, true, false, 0, 0);
        wdcScenario.Result r = wdcScenario.analyze(in);

        assertEquals(0, r.lock.own);
        assertTrue(r.lock.caps.isEmpty());
        assertEquals(0, r.lockSafeOwn);
    }

    @Test
    public void placeCannotBeLockedWhenManyEventsRemain() {
        wdcScenario.Input in = new wdcScenario.Input(new int[]{100, 99}, 0, 1, 0,
                new int[]{0, 1}, false, true, false, 200, 8);
        wdcScenario.Result r = wdcScenario.analyze(in);

        assertNull(r.lock);
        assertEquals(9, r.eventsLeft);
        assertEquals(1, r.averagePerEvent);
    }

    @Test
    public void decidedPlaceAndFinishedSeasonHaveTheirOwnKinds() {
        wdcScenario.Input settled = new wdcScenario.Input(new int[]{300, 100}, 0, 1, -1,
                new int[0], true, true, false, 0, 0);
        wdcScenario.Input over = new wdcScenario.Input(new int[]{300, 100}, 0, 1, -1,
                new int[0], true, false, false, 0, 0);

        assertEquals(wdcScenario.KIND_SETTLED, wdcScenario.analyze(settled).kind);
        assertEquals(wdcScenario.KIND_OVER, wdcScenario.analyze(over).kind);
    }

    @Test
    public void codeIsThreeLettersWithoutAccents() {
        assertEquals("PER", wdcScenario.code("P\u00e9rez"));
        assertEquals("HUL", wdcScenario.code("H\u00fclkenberg"));
        assertEquals("VER", wdcScenario.code("Verstappen"));
        assertEquals("ZHO", wdcScenario.code("Zhou"));
    }
}
