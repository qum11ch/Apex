package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class qualifyingFirebaseTest {

    private static qualifyingFirebase.Row row(String q1, String q2, String q3) {
        qualifyingFirebase.Row row = new qualifyingFirebase.Row();
        row.q1 = q1;
        row.q2 = q2;
        row.q3 = q3;
        return row;
    }

    private static List<qualifyingFirebase.Row> rows(qualifyingFirebase.Row... items) {
        List<qualifyingFirebase.Row> list = new ArrayList<>();
        for (qualifyingFirebase.Row item : items) list.add(item);
        return list;
    }

    @Test
    public void noRowsAreNeverUsable() {
        assertFalse(qualifyingFirebase.usable(null, false));
        assertFalse(qualifyingFirebase.usable(new ArrayList<>(), false));
        assertFalse(qualifyingFirebase.usable(new ArrayList<>(), true));
    }

    @Test
    public void emptyTimesWithoutOverrideSendTheCallerToJolpica() {
        assertFalse(qualifyingFirebase.usable(
                rows(row("", "", ""), row("", "", "")), false));
    }

    @Test
    public void emptyTimesWithOverrideAreTrusted() {
        assertTrue(qualifyingFirebase.usable(rows(row("", "", "")), true));
    }

    @Test
    public void oneRealTimeIsEnough() {
        assertTrue(qualifyingFirebase.usable(
                rows(row("", "", ""), row("1:27.470", "", "")), false));
    }

    @Test
    public void placeholdersAreNotTimes() {
        assertFalse(qualifyingFirebase.isTime(null));
        assertFalse(qualifyingFirebase.isTime(""));
        assertFalse(qualifyingFirebase.isTime("  "));
        assertFalse(qualifyingFirebase.isTime("--"));
        assertFalse(qualifyingFirebase.isTime("null"));
        assertTrue(qualifyingFirebase.isTime("1:27.470"));
    }

    @Test
    public void familyNameIsTheLastWord() {
        assertEquals("Russell", qualifyingFirebase.familyName("George Russell"));
        assertEquals("Antonelli", qualifyingFirebase.familyName("Andrea Kimi Antonelli"));
        assertEquals("Hamilton", qualifyingFirebase.familyName(" Hamilton "));
        assertEquals("", qualifyingFirebase.familyName(null));
    }

    @Test
    public void positionsAreOrderedNumerically() {
        assertTrue(qualifyingFirebase.positionNumber("2")
                < qualifyingFirebase.positionNumber("10"));
        assertEquals(Integer.MAX_VALUE, qualifyingFirebase.positionNumber(""));
        assertEquals(Integer.MAX_VALUE, qualifyingFirebase.positionNumber(null));
    }
}
