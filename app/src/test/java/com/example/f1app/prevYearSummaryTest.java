package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class prevYearSummaryTest {

    @Test
    public void keyFollowsTheAgreedFormat() {
        assertEquals("prev_year_summary_2025_yas_marina",
                prevYearSummary.key(2025, "yas_marina"));
    }

    @Test
    public void bestTimeFallsBackFromQ3ToQ1() {
        assertEquals("1:22.0", prevYearSummary.bestTime("1:24.0", "1:23.0", "1:22.0"));
        assertEquals("1:23.0", prevYearSummary.bestTime("1:24.0", "1:23.0", ""));
        assertEquals("1:24.0", prevYearSummary.bestTime("1:24.0", "--", null));
        assertEquals("", prevYearSummary.bestTime("", "", ""));
    }

    @Test
    public void onlyAWinnerAndATimedPoleAreFinal() {
        prevYearSummary.Summary summary = new prevYearSummary.Summary();
        assertFalse(summary.isComplete());

        summary.winnerDriver = "Verstappen";
        summary.poleDriver = "Norris";
        assertFalse(summary.isComplete());

        summary.poleTime = "1:22.328";
        assertTrue(summary.isComplete());
    }

    @Test
    public void familyNameIsTheLastWord() {
        assertEquals("Norris", prevYearSummary.familyName("Lando Norris"));
        assertEquals("", prevYearSummary.familyName(null));
    }
}