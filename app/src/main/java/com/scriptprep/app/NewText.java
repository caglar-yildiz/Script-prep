package com.scriptprep.app;

import java.util.Locale;
import java.util.regex.Pattern;

/** What the app works out by itself about a text that was just added: its name and its kind. */
final class NewText {
    /** Names cameras and scanners give, which say nothing about the text. */
    private static final Pattern EMPTY_NAME = Pattern.compile(
        "(?iu)(?:img|dsc|scan|scn|doc|document|dokument|documento|belge|tarama|file|dosya|untitled|adsız)?");
    private static final int VERSE_LENGTH = 60;

    private NewText() {}

    /** "03_hamlet-perde-1_final" → "Hamlet perde 1 final"; empty when nothing of a name is left. */
    static String tidyName(String fileName, Locale locale) {
        String name = fileName.trim()
            .replaceAll("\\s*\\(\\d{1,3}\\)$", "")
            .replaceFirst("^\\d+\\s*[-_.)]+\\s*(?=\\D)", "")
            .replaceAll("[-_ ]*\\d{6,}", " ")
            .replaceAll("[-_]+", " ")
            .replaceAll("(?<=\\p{L})\\.(?=\\p{L})", " ")
            .replaceAll("\\s+", " ").trim();
        if (EMPTY_NAME.matcher(name).matches()) {
            return "";
        }
        boolean shouted = name.indexOf(' ') > 0 && name.equals(name.toUpperCase(locale))
            && !name.equals(name.toLowerCase(locale));
        if (shouted) {
            name = name.toLowerCase(locale);
        }
        int first = name.offsetByCodePoints(0, 1);
        return name.substring(0, first).toUpperCase(locale) + name.substring(first);
    }

    /** A scene when characters speak in it; otherwise verse in short lines or a speech in paragraphs. */
    static TextCategory kind(String text) {
        Scene scene = Scene.parse(text);
        if (scene.roles.size() > 1 || scene.roles.size() == 1 && scene.lines.size() > 1) {
            return TextCategory.ROLE_REHEARSAL;
        }
        int lines = 0;
        int characters = 0;
        for (String line : text.split("\n")) {
            if (!line.trim().isEmpty()) {
                lines++;
                characters += line.trim().length();
            }
        }
        return lines >= 4 && characters / lines < VERSE_LENGTH ? TextCategory.POEM_OR_MONOLOGUE : TextCategory.SPEECH;
    }
}
