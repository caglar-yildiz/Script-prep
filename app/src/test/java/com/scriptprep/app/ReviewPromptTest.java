package com.scriptprep.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The same cases as the iOS ReviewPromptTests, so both apps ask at the same moments. */
public class ReviewPromptTest {
    private static final long INSTALLED = 1_780_000_000_000L;

    private static long day(int days) {
        return INSTALLED + days * ReviewPrompt.DAY_MILLIS;
    }

    @Test
    public void asksAfterThreeRehearsalsOverThreeDays() {
        assertTrue(ReviewPrompt.shouldAsk(3, INSTALLED, 0, day(3)));
        assertTrue(ReviewPrompt.shouldAsk(8, INSTALLED, 0, day(40)));
    }

    @Test
    public void waitsForEnoughRehearsals() {
        assertFalse(ReviewPrompt.shouldAsk(0, INSTALLED, 0, day(30)));
        assertFalse(ReviewPrompt.shouldAsk(2, INSTALLED, 0, day(30)));
    }

    @Test
    public void waitsThreeDaysAfterTheFirstUse() {
        assertFalse(ReviewPrompt.shouldAsk(5, INSTALLED, 0, INSTALLED));
        assertFalse(ReviewPrompt.shouldAsk(5, INSTALLED, 0, day(3) - 1));
        // A clock set back before the first use never asks.
        assertFalse(ReviewPrompt.shouldAsk(5, INSTALLED, 0, day(-1)));
    }

    @Test
    public void neverAsksWithoutAKnownFirstUse() {
        assertFalse(ReviewPrompt.shouldAsk(5, 0, 0, day(30)));
    }

    @Test
    public void asksAgainOnlyAfterOneHundredTwentyDays() {
        assertFalse(ReviewPrompt.shouldAsk(5, INSTALLED, day(10), day(129)));
        assertTrue(ReviewPrompt.shouldAsk(5, INSTALLED, day(10), day(130)));
        // A clock set back before the last request waits.
        assertFalse(ReviewPrompt.shouldAsk(5, INSTALLED, day(10), day(5)));
    }
}
