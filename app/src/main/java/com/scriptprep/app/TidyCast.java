package com.scriptprep.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The last step of tidying scanned pages: the names that start speeches are checked once more,
 * against each other and the play's list of characters, so a misread name ("WARR3N") joins the
 * right character and a heading ("SAHNE"), words of a sentence ("husus var") or a direction about
 * several characters ("BLORE ve VERA aynı anda") never becomes a role. Collecting the names and
 * applying the answer live here; the question itself goes to the Worker in {@link ScriptTidy}.
 */
final class TidyCast {
    /** The Worker takes up to 150 names; a play has far fewer speakers. */
    static final int MAX_NAMES = 150;
    private static final int EXAMPLES = 2;
    private static final int EXAMPLE_LENGTH = 150;
    private static final int CAST_ROWS = 40;

    enum Kind { CHARACTER, SAME, HEADING, SENTENCE, DIRECTION }

    /** A name that starts speeches, how often, and the start of its first speeches. */
    static final class Name {
        final String name;
        int count;
        final List<String> examples = new ArrayList<>();

        Name(String name) {
            this.name = name;
        }
    }

    /** What the check said about one name: the name to use for a character, or what it is instead. */
    static final class Decision {
        final Kind kind;
        final String as;

        Decision(Kind kind, String as) {
            this.kind = kind;
            this.as = as;
        }
    }

    private TidyCast() {}

    /**
     * The name a tidied row starts with ("ORGON: text"), or null for a heading, a direction, the
     * list of characters or plain text. Loose on purpose: whatever looks like a speaker is checked.
     */
    static String speaker(String row) {
        if (row.startsWith("*") || row.startsWith("(")) {
            return null;
        }
        int colon = row.indexOf(": ");
        if (colon < 1 || colon > 40) {
            return null;
        }
        String name = row.substring(0, colon).trim();
        if (name.isEmpty() || !Character.isLetter(name.codePointAt(0)) || name.matches(".*[.;!?\"“”].*")
            || name.split("\\s+").length > 6) {
            return null;
        }
        return name;
    }

    private static String speech(String row) {
        return row.substring(row.indexOf(": ") + 2).trim();
    }

    /** Every name that starts a speech on a tidied play page, in the order they first speak. */
    static List<Name> names(List<ScriptTidy.Page> pages) {
        Map<String, Name> found = new LinkedHashMap<>();
        for (ScriptTidy.Page page : pages) {
            if (!page.tidied || !page.play) {
                continue;
            }
            for (String row : page.rows) {
                String name = speaker(row);
                if (name == null) {
                    continue;
                }
                Name entry = found.get(name);
                if (entry == null) {
                    if (found.size() >= MAX_NAMES) {
                        continue;
                    }
                    entry = new Name(name);
                    found.put(name, entry);
                }
                entry.count++;
                String text = speech(row);
                if (entry.examples.size() < EXAMPLES && !text.isEmpty()) {
                    entry.examples.add(text.length() > EXAMPLE_LENGTH ? text.substring(0, EXAMPLE_LENGTH) : text);
                }
            }
        }
        return new ArrayList<>(found.values());
    }

    /** The rows the tidying wrapped in asterisks: the list of characters and who is on stage. */
    static List<String> castList(List<ScriptTidy.Page> pages) {
        List<String> rows = new ArrayList<>();
        for (ScriptTidy.Page page : pages) {
            if (!page.tidied || !page.play) {
                continue;
            }
            for (String row : page.rows) {
                if (row.length() > 2 && row.startsWith("*") && row.endsWith("*")) {
                    String text = row.substring(1, row.length() - 1).trim();
                    rows.add(text.length() > 300 ? text.substring(0, 300) : text);
                    if (rows.size() == CAST_ROWS) {
                        return rows;
                    }
                }
            }
        }
        return rows;
    }

    static Kind kind(String value) {
        switch (value == null ? "" : value) {
            case "same":
                return Kind.SAME;
            case "heading":
                return Kind.HEADING;
            case "sentence":
                return Kind.SENTENCE;
            case "direction":
                return Kind.DIRECTION;
            default:
                return Kind.CHARACTER;
        }
    }

    /**
     * The pages with the check's answer applied: a misread name takes the right one, a heading
     * becomes a heading row (with what followed it as a direction), words of a sentence go back
     * onto the speech they were cut from, and a direction about several characters becomes that
     * direction followed by the speech once for each of them. Pages the tidying did not touch, and
     * names the answer does not mention, stay as they are.
     */
    static List<ScriptTidy.Page> apply(List<ScriptTidy.Page> pages, Map<String, Decision> decisions) {
        List<String> characters = new ArrayList<>();
        for (Decision decision : decisions.values()) {
            if (decision.kind == Kind.CHARACTER && !characters.contains(decision.as)) {
                characters.add(decision.as);
            }
        }
        List<ScriptTidy.Page> result = new ArrayList<>();
        List<String> previous = null;
        for (ScriptTidy.Page page : pages) {
            if (!page.tidied || !page.play) {
                result.add(page);
                continue;
            }
            List<String> rows = new ArrayList<>();
            for (String row : page.rows) {
                String name = speaker(row);
                Decision decision = name == null ? null : decisions.get(name);
                if (decision == null) {
                    rows.add(row);
                    continue;
                }
                String text = speech(row);
                switch (decision.kind) {
                    case CHARACTER:
                    case SAME:
                        rows.add(decision.as + ": " + text);
                        break;
                    case HEADING:
                        rows.add(name);
                        if (!text.isEmpty()) {
                            rows.add("(" + text + ")");
                        }
                        break;
                    case SENTENCE: {
                        List<String> target = rows.isEmpty() ? previous : rows;
                        int last = target == null ? -1 : target.size() - 1;
                        if (last >= 0 && speaker(target.get(last)) != null) {
                            target.set(last, target.get(last) + " " + row);
                        } else {
                            rows.add(row);
                        }
                        break;
                    }
                    case DIRECTION: {
                        List<String> speakers = speakersIn(name, characters);
                        rows.add("(" + name + ")");
                        if (speakers.isEmpty()) {
                            if (!text.isEmpty()) {
                                rows.add("(" + text + ")");
                            }
                        } else {
                            for (String speaker : speakers) {
                                rows.add(speaker + ": " + text);
                            }
                        }
                        break;
                    }
                    default:
                        rows.add(row);
                }
            }
            ScriptTidy.Page changed = new ScriptTidy.Page(true, rows, true);
            result.add(changed);
            previous = rows;
        }
        return result;
    }

    /** The characters a direction names, in its order: "BLORE ve VERA aynı anda" gives BLORE, VERA. */
    static List<String> speakersIn(String direction, List<String> characters) {
        Locale turkish = Locale.forLanguageTag("tr");
        String text = " " + direction.toUpperCase(turkish).replaceAll("[\\s,;]+", " ") + " ";
        List<int[]> places = new ArrayList<>();
        for (int i = 0; i < characters.size(); i++) {
            String name = " " + characters.get(i).toUpperCase(turkish).replaceAll("\\s+", " ") + " ";
            int at = text.indexOf(name);
            if (at >= 0) {
                places.add(new int[] {at, i});
            }
        }
        places.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        List<String> found = new ArrayList<>();
        for (int[] place : places) {
            found.add(characters.get(place[1]));
        }
        return found;
    }
}
