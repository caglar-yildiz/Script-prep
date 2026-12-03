package com.scriptprep.app;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RehearsalOptions {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}]*");

    enum Mode { LISTEN, PRACTICE }

    enum Visibility {
        FULL, HINT, INITIALS, HIDDEN;

        String visibleText(String line) {
            return switch (this) {
                case FULL -> line;
                case HINT -> hint(line);
                case INITIALS -> initials(line);
                case HIDDEN -> "";
            };
        }
    }

    private RehearsalOptions() {}

    static boolean shouldSpeak(Mode mode, String selectedRole, String lineRole) {
        return mode == Mode.LISTEN || !lineRole.equals(selectedRole);
    }

    /**
     * The next line of the actor's role after {@code position}, or -1 when there is none. In
     * practice it is the next line they say; in listen mode, where every line is read aloud, it is
     * the next line of their part, so a long wait can be skipped in both.
     */
    static int nextOwnLine(List<Scene.Line> lines, String selectedRole, int position) {
        for (int i = position + 1; i < lines.size(); i++) {
            if (lines.get(i).role.equals(selectedRole)) {
                return i;
            }
        }
        return -1;
    }

    private static String hint(String line) {
        Matcher words = WORD.matcher(line);
        if (!words.find()) {
            return "…";
        }
        int start = words.start();
        int end = words.end();
        if (!words.find()) {
            return line.substring(0, line.offsetByCodePoints(start, 1)) + "…";
        }
        return line.substring(0, end) + " …";
    }

    private static String initials(String line) {
        Matcher words = WORD.matcher(line);
        StringBuilder masked = new StringBuilder();
        int position = 0;
        while (words.find()) {
            int initialEnd = line.offsetByCodePoints(words.start(), 1);
            masked.append(line, position, initialEnd);
            if (initialEnd < words.end()) {
                masked.append('·');
            }
            position = words.end();
        }
        return masked.append(line, position, line.length()).toString();
    }
}
