package com.example.f1app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class qualifyingFirebasePickTest {

    @Test
    public void theKeyWrittenWithACapitalWins() {
        assertEquals("1:27.470", qualifyingFirebase.pick("1:27.470", "1:00.000"));
    }

    @Test
    public void theLowerCaseKeyIsUsedWhenTheCapitalOneIsEmpty() {
        assertEquals("1:28.095", qualifyingFirebase.pick(null, "1:28.095"));
        assertEquals("1:28.095", qualifyingFirebase.pick("", "1:28.095"));
        assertEquals("1:28.095", qualifyingFirebase.pick("   ", "1:28.095"));
    }

    @Test
    public void noValueAtAllGivesAnEmptyText() {
        assertEquals("", qualifyingFirebase.pick(null, null));
        assertEquals("", qualifyingFirebase.pick("", ""));
    }

    @Test
    public void spacesAreCutAndNumbersBecomeText() {
        assertEquals("1:27.470", qualifyingFirebase.pick(" 1:27.470 ", null));
        assertEquals("90", qualifyingFirebase.pick(null, 90.0));
    }

    @Test
    public void theTimeOfARound20NodeIsFound() {
        // the node of the Brazilian Grand Prix 2026: q1, q2, q3 and nothing with a capital
        String q1 = qualifyingFirebase.pick(null, "1:30.939");
        String q2 = qualifyingFirebase.pick(null, "1:29.207");
        String q3 = qualifyingFirebase.pick(null, "1:27.470");

        qualifyingFirebase.Row row = new qualifyingFirebase.Row();
        row.driverId = "norris";
        row.name = "Lando Norris";
        row.position = "1";
        row.q1 = q1;
        row.q2 = q2;
        row.q3 = q3;

        assertEquals(true, qualifyingFirebase.usable(java.util.Collections.singletonList(row), false));
    }
}
