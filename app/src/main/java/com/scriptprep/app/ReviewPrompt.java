package com.scriptprep.app;

/**
 * When to ask for a store review: once the actor has run a few rehearsals to their last line over
 * a few days, and then not again for months. The store decides whether its review sheet appears
 * at all and never says whether the actor rated, so asking only marks the time.
 *
 * <p>iOS has the same rule in MemoCore's ReviewPrompt.swift.
 */
final class ReviewPrompt {
    /** Rehearsals run to the last line since the app last asked. */
    static final int COMPLETED_REHEARSALS = 3;
    /** Days since the app was first used. */
    static final int FIRST_USE_DAYS = 3;
    /** Days between two requests, well inside the stores' own limits. */
    static final int DAYS_BETWEEN_ASKS = 120;
    static final long DAY_MILLIS = 24L * 60 * 60 * 1000;

    private ReviewPrompt() {}

    /**
     * Whether to ask now. Times are milliseconds since 1970; a first use of 0 is unknown (never
     * ask), a last request of 0 is never asked.
     */
    static boolean shouldAsk(int completed, long firstUse, long lastAsked, long now) {
        if (completed < COMPLETED_REHEARSALS || firstUse <= 0 || now - firstUse < FIRST_USE_DAYS * DAY_MILLIS) {
            return false;
        }
        return lastAsked <= 0 || now - lastAsked >= DAYS_BETWEEN_ASKS * DAY_MILLIS;
    }
}
