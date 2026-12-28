package com.scriptprep.app;

/**
 * What has been heard of one line, over any number of listening rounds. Some recognisers begin
 * their running text again after a pause; what they had before it is kept.
 */
final class HeardText {
    private String kept = "";
    private String running = "";

    void clear() {
        kept = "";
        running = "";
    }

    /** The recogniser's running text; true when it says something new. */
    boolean partial(String text) {
        String next = text.trim();
        if (next.isEmpty() || next.equals(running)) {
            return false;
        }
        if (startsOver(running, next)) {
            keepRunning();
        }
        running = next;
        return true;
    }

    /** The recogniser's last word on what was said since the running text began. */
    void result(String text) {
        partial(text);
        keepRunning();
    }

    /** Listening ended without a result: the running text is all there is. */
    void keepRunning() {
        kept = (kept + " " + running).trim();
        running = "";
    }

    String all() {
        return (kept + " " + running).trim();
    }

    /** A much shorter text with another beginning is a new one, not a correction. */
    private static boolean startsOver(String before, String now) {
        String[] old = before.split("\\s+");
        String[] fresh = now.split("\\s+");
        return old.length >= 3 && fresh.length * 2 <= old.length && !old[0].equalsIgnoreCase(fresh[0]);
    }
}
