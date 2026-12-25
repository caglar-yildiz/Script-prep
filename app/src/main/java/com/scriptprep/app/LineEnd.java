package com.scriptprep.app;

import java.util.List;
import java.util.Locale;

/**
 * Tells from the words heard so far whether the actor has reached the end of a line, so that a
 * pause in the middle of it never moves the scene on. The iPhone app has the same rules in
 * MemoCore's LineEnd.
 */
final class LineEnd {
    /** The end of the line has not been heard. */
    static final int NOT_YET = -1;
    /** The last words were heard: only a breath to be sure nothing follows. */
    static final int SURE_MILLIS = 400;
    /** Something was said where the last words belong, but it was not quite them. */
    static final int LIKELY_MILLIS = 900;

    /** Share of the line that must have been heard, in order, before its end counts. */
    private static final double ENOUGH = 0.6;
    /** How many of the last words are looked at, and how many of those must have been heard. */
    private static final int LAST_WORDS = 3;
    private static final int LAST_WORDS_HEARD = 2;
    /** From this many words on, up to two misheard words at the very end are forgiven. */
    private static final int LONG_LINE = 5;
    private static final int FORGIVEN = 2;

    private LineEnd() {}

    /**
     * How long to wait, with no new words, before moving on; {@link #NOT_YET} while the actor is
     * still inside the line.
     */
    static int pauseAfter(String line, String heard, Locale language) {
        List<String> said = HandsFree.words(heard, language);
        if (said.isEmpty()) {
            return NOT_YET;
        }
        List<String> wanted = HandsFree.words(withoutDirections(line), language);
        if (wanted.isEmpty()) {
            wanted = HandsFree.words(line, language);
        }
        if (wanted.isEmpty()) {
            return LIKELY_MILLIS;
        }
        int count = wanted.size();
        int[][] matches = new int[count + 1][said.size() + 1];
        for (int i = 1; i <= count; i++) {
            for (int j = 1; j <= said.size(); j++) {
                matches[i][j] = Math.max(matches[i - 1][j], matches[i][j - 1]);
                if (alike(wanted.get(i - 1), said.get(j - 1))) {
                    matches[i][j] = Math.max(matches[i][j], matches[i - 1][j - 1] + 1);
                }
            }
        }
        int best = matches[count][said.size()];
        if (best == 0) {
            return NOT_YET;
        }
        // The earliest place in the line that explains what was heard: a repeated word is taken for
        // its first occurrence, so the end is not assumed too soon.
        int reached = count;
        while (matches[reached - 1][said.size()] == best) {
            reached--;
        }
        int lastMatch = said.size();
        while (matches[reached][lastMatch - 1] == best) {
            lastMatch--;
        }
        int missing = count - reached;
        int unknown = said.size() - lastMatch;
        if (missing == 0 && count == 2 && best == 1) {
            return LIKELY_MILLIS;
        }
        if (best < ENOUGH * count) {
            return NOT_YET;
        }
        if (missing == 0) {
            int before = Math.max(0, count - LAST_WORDS);
            int atEnd = best - matches[before][lastMatch];
            return atEnd >= Math.min(LAST_WORDS_HEARD, count) ? SURE_MILLIS : NOT_YET;
        }
        return count >= LONG_LINE && missing <= FORGIVEN && unknown >= missing ? LIKELY_MILLIS : NOT_YET;
    }

    /** Directions inside a line, such as (gülerek), are not spoken. */
    private static String withoutDirections(String line) {
        return line.replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " ");
    }

    /** The same word, give or take a letter in four (two at most) for recognition slips. */
    private static boolean alike(String wanted, String said) {
        if (wanted.equals(said)) {
            return true;
        }
        int allowed = Math.min(2, Math.min(wanted.length(), said.length()) / 4);
        return allowed > 0 && Math.abs(wanted.length() - said.length()) <= allowed
            && distance(wanted, said) <= allowed;
    }

    private static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int[] row = new int[b.length() + 1];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int change = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                row[j] = Math.min(previous[j - 1] + change, Math.min(previous[j], row[j - 1]) + 1);
            }
            previous = row;
        }
        return previous[b.length()];
    }
}
