package com.scriptprep.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Scene {
    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");
    private static final String ROLE_PATTERN = "[\\p{L}][\\p{L}\\p{M}\\p{N} #.’'ʼ-]{0,39}";
    private static final Pattern ROLE = Pattern.compile(ROLE_PATTERN);
    private static final Pattern CUE = Pattern.compile(
        "^(" + ROLE_PATTERN + "?)\\s*(\\([^()]*\\))?(?:\\s*:\\s*|\\s+[-‒–—−]\\s*|\\s*[‒–—−]\\s*)(.*)$"
    );
    private static final Pattern BOLD_CUE = Pattern.compile("^\\*\\*(.+?)\\*\\*\\s*(.*)$");
    private static final Pattern ROLE_NOTE = Pattern.compile("^(.+?)\\s*(\\([^()]*\\))$");
    private static final String NUMBER =
        "(?:\\d+|[IVXLCDM]+|BIR|IKI|U[CÇ]|DORT|BES|ALTI|YEDI|SEKIZ|DOKUZ|ON|"
        + "BIRINCI|IKINCI|UCUNCU|DORDUNCU|BESINCI|ALTINCI|YEDINCI|SEKIZINCI|DOKUZUNCU|ONUNCU|"
        + "ONE|TWO|THREE|FOUR|FIVE|SIX|SEVEN|EIGHT|NINE|TEN|FIRST|SECOND|THIRD|"
        + "PRIMERO|PRIMER|SEGUNDO|TERCERO|TERCER|CUARTO|QUINTO|"
        + "ERSTER|ERSTE|ZWEITER|ZWEITE|DRITTER|DRITTE|VIERTER|VIERTE|FUNFTER|FUNFTE|"
        + "PREMIER|PREMIERE|DEUXIEME|TROISIEME|QUATRIEME|CINQUIEME|"
        + "PRIMEIRO|PRIMEIRA|SEGUNDA|TERCEIRO|TERCEIRA|QUARTO|QUARTA|"
        + "PRIMO|SECONDO|TERZO|QUINTO)";
    private static final Pattern ACT = titledHeading("PERDE|ACT|ACTO|AKT|AUFZUG|ACTE|ATO|ATTO");
    private static final Pattern STAGE = titledHeading("SAHNE|SCENE|TABLO|ESCENA|CUADRO|SZENE|AUFTRITT|BILD|TABLEAU|CENA|QUADRO|SCENA");
    private static final Pattern TRADITIONAL = Pattern.compile("^(?:MUKADDIME|MUHAVERE|FASIL|BITIS)[.:]?$");
    private static final Pattern SCREEN = Pattern.compile(
        "^(?:\\d+[A-Z]?\\s+)?(?:INT\\.?/EXT|I/E|IC\\s*/\\s*DIS|INT|EXT|EST|IC|DIS)[.\\s]+.+$"
    );
    private static final Pattern END = Pattern.compile(
        "^(?:(?:[IVXLCDM]+|\\d+)\\.?\\s+)?(?:PERDE SONU|SAHNE SONU|END OF (?:ACT|SCENE).*|"
        + "BLACKOUT|CURTAIN|FADE OUT|(?:CUT|DISSOLVE|FADE) TO|SON|END|KARARIR|"
        + "FIN|TELON|OSCURO|ENDE|VORHANG|RIDEAU|NOIR|FIM|PANO|FINE|SIPARIO|BUIO)[.!:]?$"
    );
    /** A screenplay heading marked with a period or slash: "İç. Mutfak", "INT./EXT. CAR". */
    private static final Pattern SCREEN_MARKED = Pattern.compile(
        "^(?:\\d+[A-Z]?\\s+)?(?:INT\\.?/EXT|I/E|IC\\s*/\\s*DIS|INT|EXT|EST|IC|DIS)[./].+$"
    );
    /** End markers that cannot be an ordinary short line, so any case will do. */
    private static final Pattern END_PHRASE = Pattern.compile(
        "^(?:(?:[IVXLCDM]+|\\d+)\\.?\\s+)?(?:PERDE SONU|SAHNE SONU|END OF (?:ACT|SCENE).*|"
        + "FADE OUT|(?:CUT|DISSOLVE|FADE) TO|KARARIR)[.!:]?$"
    );
    private static final Pattern EXERCISE = Pattern.compile("^ETKINLIK\\s+\\d+\\b");
    private static final Pattern LINK = Pattern.compile("https?://", Pattern.CASE_INSENSITIVE);
    /** A dash at the start of a row, before a role name: "- AHMET: Text", "— AHMET — Text". */
    private static final Pattern LEADING_DASH = Pattern.compile("^[-‒–—−]\\s*(?=\\p{L}|\\*\\*)");
    /**
     * Labels that come before a colon in front matter and directions ("Yer: Bir köy kahvesi"),
     * folded to capitals without accents. Such a row is kept as a direction, not a role.
     */
    private static final Set<String> LABELS = new java.util.HashSet<>(java.util.Arrays.asList(
        "NOT", "NOTLAR", "DIKKAT", "UYARI", "ORNEK", "KAYNAK", "YAZAN", "YAZAR", "CEVIREN", "CEVIRI",
        "KISILER", "OYUN KISILERI", "OYUNUN KISILERI", "DEKOR", "ZAMAN", "YER", "MEKAN", "KONU", "SURE",
        "NOTE", "NOTES", "AUTHOR", "TRANSLATOR", "TRANSLATION", "CHARACTERS", "CAST", "SETTING", "TIME",
        "PLACE", "SOURCE", "NOTA", "NOTAS", "PERSONAJES", "LUGAR", "TIEMPO", "ANMERKUNG", "PERSONEN", "ORT",
        "ZEIT", "PERSONNAGES", "LIEU", "TEMPS", "PERSONAGENS", "TEMPO", "PERSONAGGI", "LUOGO"));
    private static final Pattern PAGE = Pattern.compile("^(?:(?:SAYFA|PAGE|PAGINA|SEITE)\\s+)?\\d{1,4}(?:\\s*/\\s*\\d{1,4}|\\.)?$");
    /**
     * Where a page the app numbered begins: "Sayfa 14", "Page 14", "Seite 14", "Página 14". It is
     * a page number to the parser, so app versions without pages skip it like any other.
     */
    private static final Pattern PAGE_MARKER = Pattern.compile("^(?:SAYFA|PAGE|PAGINA|SEITE)\\s+(\\d{1,4})$");
    /** About one printed page of a play, in letters (Unicode code points). */
    static final int PAGE_LETTERS = 1500;
    /** A short line still takes a row on paper, so every line counts as at least this many letters. */
    static final int LINE_LETTERS = 75;

    /** Joins an act and a scene heading in a section title, as in "I. PERDE · 2. Sahne". */
    static final String SECTION_JOIN = " · ";

    final List<Line> lines;
    final List<String> roles;
    final List<Section> sections;
    /** The row of the source text each line starts on (its heading, if it opens a section); only after parse. */
    private final int[] rows;

    private Scene(List<Line> lines, List<Section> sections) {
        this(lines, sections, null);
    }

    private Scene(List<Line> lines, List<Section> sections, int[] rows) {
        this.rows = rows;
        this.lines = Collections.unmodifiableList(new ArrayList<>(lines));
        Set<String> uniqueRoles = new LinkedHashSet<>();
        for (Line line : lines) {
            uniqueRoles.add(line.role);
        }
        roles = Collections.unmodifiableList(new ArrayList<>(uniqueRoles));
        this.sections = Collections.unmodifiableList(new ArrayList<>(sections));
    }

    /** The given lines, in script order and without duplicates. */
    Scene subset(java.util.Collection<Integer> indices) {
        List<Line> chosen = new ArrayList<>();
        for (int index : new java.util.TreeSet<>(indices)) {
            if (index >= 0 && index < lines.size()) {
                chosen.add(lines.get(index));
            }
        }
        return new Scene(chosen, Collections.emptyList());
    }

    Scene forSection(int index) {
        if (index < 0 || index >= sections.size()) {
            return this;
        }
        Section section = sections.get(index);
        return new Scene(lines.subList(section.start, section.end), Collections.emptyList());
    }

    /** The lines that pass a test, in order, as a scene of their own. */
    Scene only(java.util.function.Predicate<Line> keep) {
        List<Line> kept = new ArrayList<>();
        for (Line line : lines) {
            if (keep.test(line)) {
                kept.add(line);
            }
        }
        return new Scene(kept, Collections.emptyList());
    }

    static Scene parseSolo(String source, String narrator, boolean byLine) {
        String[] rows = source.replace('\u00a0', ' ').split("\\r\\n|[\\r\\n]", -1);
        List<Line> lines = new ArrayList<>();
        StringBuilder paragraph = new StringBuilder();
        for (String raw : rows) {
            if (pageMarkerNumber(raw) > 0) {
                continue;
            }
            String text = raw.replace("**", "").trim();
            if (text.length() > 2 && text.startsWith("*") && text.endsWith("*")) {
                text = text.substring(1, text.length() - 1).trim();
            }
            if (!text.isEmpty()) {
                if (paragraph.length() > 0) {
                    paragraph.append(' ');
                }
                paragraph.append(text);
            }
            if (byLine || text.isEmpty()) {
                addSoloLine(lines, narrator, paragraph);
            }
        }
        addSoloLine(lines, narrator, paragraph);
        if (lines.isEmpty()) {
            return new Scene(lines, Collections.emptyList());
        }
        return new Scene(lines, Collections.singletonList(new Section("", 0, lines.size())));
    }

    private static void addSoloLine(List<Line> lines, String narrator, StringBuilder paragraph) {
        if (paragraph.length() > 0) {
            lines.add(new Line(narrator, paragraph.toString(), "", Collections.emptyList(), 0));
            paragraph.setLength(0);
        }
    }

    static Scene parse(String source) {
        String[] rows = source.replace('\u00a0', ' ').split("\\r\\n|[\\r\\n]");
        Map<String, Integer> standaloneCounts = new LinkedHashMap<>();
        // How often each name is written as a cue; a name in a weak cue counts once it repeats.
        Map<String, Integer> cueCounts = new LinkedHashMap<>();
        List<Cue> found = new ArrayList<>();
        for (String raw : rows) {
            String row = raw.trim();
            if (heading(row) == null && !isNote(row) && !isPageNumber(row) && !isNonScript(row)) {
                Cue cue = cueOf(row);
                if (cue != null && !cue.label) {
                    cueCounts.merge(roleKey(cue.name), 1, Integer::sum);
                    found.add(cue);
                } else if (cue == null) {
                    Cue alone = standaloneCue(withoutLeadingDash(row));
                    if (alone != null) {
                        standaloneCounts.merge(roleKey(alone.name), 1, Integer::sum);
                    }
                }
            }
        }
        boolean hasExplicitCues = false;
        // A weak style used by two or more characters who speak more than once is how this text
        // writes cues, so a character in that style who speaks only once counts too.
        Map<Integer, Set<String>> repeatingByStyle = new LinkedHashMap<>();
        for (Cue cue : found) {
            boolean repeats = cueCounts.get(roleKey(cue.name)) > 1;
            hasExplicitCues |= !cue.weak || repeats;
            if (cue.weak && repeats) {
                repeatingByStyle.computeIfAbsent(cue.style, style -> new LinkedHashSet<>()).add(roleKey(cue.name));
            }
        }
        Set<Integer> trustedStyles = new LinkedHashSet<>();
        for (Map.Entry<Integer, Set<String>> style : repeatingByStyle.entrySet()) {
            if (style.getValue().size() > 1) {
                trustedStyles.add(style.getKey());
            }
        }

        Parser parser = new Parser();
        boolean previousBlank = true;
        for (int i = 0; i < rows.length; i++) {
            String row = rows[i].trim();
            if (row.isEmpty()) {
                previousBlank = true;
                continue;
            }
            int marked = pageMarkerNumber(row);
            if (marked > 0) {
                parser.page = marked;
                continue;
            }
            if (isPageNumber(row) || isNonScript(row)) {
                continue;
            }
            if (parser.continuesNote()) {
                Cue strong = cueOf(row);
                if (heading(row) == null && (strong == null || strong.weak || strong.label)) {
                    parser.addText(row);
                    previousBlank = false;
                    continue;
                }
                // A bracket left open by a typo or a lost line ends before a heading or a clear cue.
                parser.closeNote();
            }

            String heading = heading(row);
            if (heading != null) {
                parser.startSection(heading, i);
            } else if (isNote(row)) {
                parser.addText(row);
            } else {
                Cue cue = cueOf(row);
                if (cue != null && cue.label) {
                    parser.addText("(" + balanced(row) + ")");
                    previousBlank = false;
                    continue;
                }
                if (cue != null && cue.weak && cueCounts.get(roleKey(cue.name)) < 2
                    && !parser.hasRole(cue.name) && !trustedStyles.contains(cue.style)) {
                    cue = null;
                }
                if (cue == null) {
                    Cue candidate = standaloneCue(withoutLeadingDash(row));
                    if (candidate != null && !parser.awaitingDialogue() && nextIsDialogue(rows, i)
                        && (!hasExplicitCues || previousBlank
                            || standaloneCounts.get(roleKey(candidate.name)) > 1
                            || parser.hasRole(candidate.name))) {
                        cue = candidate;
                    }
                }
                if (cue == null) {
                    parser.addText(row);
                } else {
                    parser.startCue(cue, i);
                }
            }
            previousBlank = false;
        }
        return parser.finish();
    }

    static boolean isHeading(String text) {
        return heading(text) != null;
    }

    static boolean isPageNumber(String text) {
        return PAGE.matcher(fold(text.trim())).matches();
    }

    static boolean isRoleName(String candidate) {
        return ROLE.matcher(candidate).matches() && !candidate.endsWith(".")
            && candidate.split("\\s+").length <= 5;
    }

    private static Pattern titledHeading(String label) {
        return Pattern.compile("^(?:(?:" + label + ")(?:\\s+" + NUMBER + ")?|"
            + NUMBER + "\\.?\\s+(?:" + label + "))(?:\\s*[:.‒–—−-]\\s*.*)?$");
    }

    private static String heading(String row) {
        String plain = row;
        if (plain.startsWith("**") && plain.endsWith("**") && plain.length() > 4) {
            plain = plain.substring(2, plain.length() - 2).trim();
        }
        String folded = fold(plain);
        if (ACT.matcher(folded).matches() || STAGE.matcher(folded).matches()
            || TRADITIONAL.matcher(folded).matches()) {
            return plain;
        }
        // "İç çeker." and "Dış kapı açılır." are directions; a screenplay heading is in capitals
        // or marks İÇ/DIŞ/INT/EXT with a period.
        if (SCREEN.matcher(folded).matches()
            && (isCapitals(plain) || SCREEN_MARKED.matcher(folded).matches())) {
            return plain;
        }
        // "Son." can be a whole line of dialogue; "SON" and "Perde sonu" end a scene.
        if (END.matcher(folded).matches() && (isCapitals(plain) || END_PHRASE.matcher(folded).matches())) {
            return plain;
        }
        return null;
    }

    private static String fold(String value) {
        return java.text.Normalizer.normalize(value.toUpperCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "");
    }

    private static String roleKey(String value) {
        return value.toLowerCase(TURKISH).replaceAll("\\s+", " ");
    }

    private static boolean isNonScript(String row) {
        String plain = row.replace("**", "");
        if (EXERCISE.matcher(fold(plain)).find()) {
            return true;
        }
        Matcher link = LINK.matcher(plain);
        if (!link.find()) {
            return false;
        }
        Matcher role = CUE.matcher(plain);
        return !role.matches() || role.end(1) > link.start();
    }

    private static boolean isNote(String row) {
        return row.startsWith("(") || row.startsWith("[") || isItalic(row);
    }

    private static boolean isItalic(String row) {
        return row.length() > 2 && row.startsWith("*") && !row.startsWith("**")
            && row.endsWith("*");
    }

    private static Cue explicitCue(String row) {
        Matcher bold = BOLD_CUE.matcher(row);
        if (bold.matches()) {
            String name = bold.group(1).trim();
            String remaining = bold.group(2).trim();
            Matcher marked = CUE.matcher(name);
            if (marked.matches() && marked.group(3).isEmpty()) {
                name = marked.group(1).trim();
                remaining = (marked.group(2) == null ? "" : marked.group(2) + " ") + remaining;
            }
            Matcher note = ROLE_NOTE.matcher(name);
            if (note.matches()) {
                name = note.group(1).trim();
                remaining = note.group(2) + " " + remaining;
            }
            if (isRoleName(name)) {
                return new Cue(name, remaining.replaceFirst("^[:‒–—−-]\\s*", ""), Cue.STRONG,
                    LABELS.contains(fold(name)));
            }
        }

        Matcher separated = CUE.matcher(row);
        if (separated.matches()) {
            String name = separated.group(1).trim();
            String separator = row.substring(separated.end(separated.group(2) == null ? 1 : 2),
                separated.start(3)).trim();
            boolean colon = separator.startsWith(":");
            int colonAt = row.indexOf(':', separated.end(1));
            if (colon && colonAt > 0 && colonAt + 1 < row.length()
                && Character.isDigit(row.charAt(colonAt - 1)) && Character.isDigit(row.charAt(colonAt + 1))) {
                // "Saat 12:30'da gel." is a clock time, not a name and a line.
                return null;
            }
            int style = Cue.STRONG;
            // Printed plays often end the name with a period before the dash: "ORGON. — Text".
            if (!isRoleName(name) && name.endsWith(".") && separated.group(2) == null && !colon) {
                String bare = name.substring(0, name.length() - 1).trim();
                if (isRoleName(bare) && !bare.equals(bare.toLowerCase(TURKISH))) {
                    style = isCapitals(bare) ? Cue.STRONG : Cue.PERIOD_DASH;
                    name = bare;
                }
            }
            if (isRoleName(name)) {
                // A dash after an ordinary word is as likely a sentence as a cue: "Evet - dedi Ali".
                if (style == Cue.STRONG && !colon && !isCapitals(name)) {
                    style = Cue.DASH;
                }
                String aside = separated.group(2);
                return new Cue(name, (aside == null ? "" : aside + " ") + separated.group(3), style,
                    colon && LABELS.contains(fold(name)));
            }
        }
        return null;
    }

    /**
     * The cue a row starts with, if any. A dash before the name ("- AHMET: Text") is allowed;
     * the cue is then weak unless the name is in capitals.
     */
    private static Cue cueOf(String row) {
        Cue cue = explicitCue(row);
        String bare = withoutLeadingDash(row);
        if (cue != null || bare.equals(row)) {
            return cue;
        }
        cue = explicitCue(bare);
        if (cue == null) {
            return null;
        }
        return new Cue(cue.name, cue.text, cue.weak || !isCapitals(cue.name) ? Cue.LEADING_DASH : Cue.STRONG,
            cue.label);
    }

    private static String withoutLeadingDash(String row) {
        return LEADING_DASH.matcher(row).replaceFirst("");
    }

    private static boolean isCapitals(String name) {
        return name.equals(name.toUpperCase(TURKISH)) && !name.equals(name.toLowerCase(TURKISH));
    }

    private static Cue standaloneCue(String row) {
        Matcher note = ROLE_NOTE.matcher(row);
        String name = row;
        String aside = "";
        if (note.matches()) {
            name = note.group(1).trim();
            aside = note.group(2);
        }
        if (!isRoleName(name) || !name.equals(name.toUpperCase(TURKISH))
            || name.equals(name.toLowerCase(TURKISH))) {
            return null;
        }
        return new Cue(name, aside);
    }

    private static boolean nextIsDialogue(String[] rows, int index) {
        for (int i = index + 1; i < rows.length; i++) {
            String next = rows[i].trim();
            if (next.isEmpty() || isPageNumber(next) || isNote(next) || isNonScript(next)) {
                continue;
            }
            return !isHeading(next) && cueOf(next) == null && standaloneCue(withoutLeadingDash(next)) == null;
        }
        return false;
    }

    private static final class Cue {
        static final int STRONG = 0;
        /** "Ali - Text": an ordinary word before a dash. */
        static final int DASH = 1;
        /** "Orgon. — Text" with the name not in capitals. */
        static final int PERIOD_DASH = 2;
        /** "– Ahmet: Text": a dash before a name not in capitals. */
        static final int LEADING_DASH = 3;

        final String name;
        final String text;
        /** How the cue is written; any style but {@link #STRONG} could be an ordinary sentence. */
        final int style;
        /** Taken as a cue only when the name repeats or its style is how the text writes cues. */
        final boolean weak;
        /** "Yer:", "Not:": a label kept as a direction. */
        final boolean label;

        Cue(String name, String text) {
            this(name, text, STRONG, false);
        }

        Cue(String name, String text, int style, boolean label) {
            this.name = name;
            this.text = text;
            this.style = style;
            this.weak = style != STRONG;
            this.label = label;
        }
    }

    private static final class Parser {
        final List<Line> lines = new ArrayList<>();
        final List<Section> sections = new ArrayList<>();
        final Map<String, String> names = new LinkedHashMap<>();
        final List<String> notes = new ArrayList<>();
        final StringBuilder dialogue = new StringBuilder();
        final StringBuilder note = new StringBuilder();
        final StringBuilder noteDelimiters = new StringBuilder();
        String act = "";
        String section = "";
        String role;
        int sectionStart;
        /** The page of the rows being read: the last page marker above them, or 0. */
        int page;
        /** Where the line being read starts and the page it starts on. */
        int lineRow;
        int linePage;
        /** The first heading row after the last cue, where the next line's page would begin; -1 if none. */
        int headingRow = -1;
        final List<Integer> rows = new ArrayList<>();

        boolean continuesNote() {
            return noteDelimiters.length() > 0;
        }

        /** Closes brackets left open, keeping what was in them as a note. */
        void closeNote() {
            for (int i = noteDelimiters.length() - 1; i >= 0; i--) {
                note.append(noteDelimiters.charAt(i));
            }
            noteDelimiters.setLength(0);
            String closed = note.toString().replaceAll("\\s+([)\\]])", "$1").trim();
            note.setLength(0);
            if (!closed.isEmpty()) {
                notes.add(closed);
            }
            appendSpace(dialogue);
        }

        boolean awaitingDialogue() {
            return role != null && dialogue.length() == 0;
        }

        boolean hasRole(String name) {
            return names.containsKey(roleKey(name));
        }

        void startSection(String title, int row) {
            String folded = fold(title);
            // An end marker closes the page's last scene; the next scene's heading opens a page.
            if (headingRow < 0 && !END.matcher(folded).matches()) {
                headingRow = row;
            }
            if (ACT.matcher(folded).matches()) {
                if (!fold(act).equals(folded)) {
                    finishSection();
                    act = title;
                    section = title;
                }
            } else if (END.matcher(folded).matches()) {
                finishSection();
                section = act;
            } else {
                String next = act.isEmpty() ? title : act + SECTION_JOIN + title;
                if (!fold(section).equals(fold(next))) {
                    finishSection();
                    section = next;
                }
            }
        }

        void startCue(Cue cue, int row) {
            flushDialogue();
            String key = roleKey(cue.name);
            if (!names.containsKey(key)) {
                names.put(key, cue.name);
            }
            role = names.get(key);
            lineRow = headingRow >= 0 ? headingRow : row;
            linePage = page;
            headingRow = -1;
            addText(cue.text);
        }

        void addText(String text) {
            if (isItalic(text) && !continuesNote()) {
                notes.add(text.substring(1, text.length() - 1));
                return;
            }
            if (role == null && !isNote(text) && !continuesNote()) {
                if (!section.isEmpty() && !text.isEmpty()) {
                    notes.add(text);
                }
                return;
            }
            for (int i = 0; i < text.length(); i++) {
                char character = text.charAt(i);
                if (character == '(' || character == '[') {
                    noteDelimiters.append(character == '(' ? ')' : ']');
                    note.append(character);
                } else if (continuesNote()) {
                    note.append(character);
                    int last = noteDelimiters.length() - 1;
                    if (character == noteDelimiters.charAt(last)) {
                        noteDelimiters.setLength(last);
                        if (!continuesNote()) {
                            notes.add(note.toString());
                            note.setLength(0);
                            appendSpace(dialogue);
                        }
                    }
                } else if (role != null) {
                    dialogue.append(character);
                }
            }
            if (continuesNote()) {
                appendSpace(note);
            } else {
                appendSpace(dialogue);
            }
        }

        void flushDialogue() {
            String spoken = dialogue.toString().trim().replaceAll("[ \\t]+", " ");
            if (role != null && !spoken.isEmpty()) {
                lines.add(new Line(role, spoken, section, notes, linePage));
                rows.add(lineRow);
                notes.clear();
            }
            dialogue.setLength(0);
        }

        void finishSection() {
            if (note.length() > 0) {
                notes.add(note.toString().trim());
                note.setLength(0);
                noteDelimiters.setLength(0);
            }
            flushDialogue();
            if (lines.size() > sectionStart) {
                if (!notes.isEmpty()) {
                    Line last = lines.get(lines.size() - 1);
                    List<String> allNotes = new ArrayList<>(last.notes);
                    allNotes.addAll(notes);
                    lines.set(lines.size() - 1, new Line(last.role, last.text, last.section, allNotes, last.page));
                }
                sections.add(new Section(section, sectionStart, lines.size()));
            }
            sectionStart = lines.size();
            role = null;
            notes.clear();
        }

        Scene finish() {
            finishSection();
            int[] starts = new int[rows.size()];
            for (int i = 0; i < starts.length; i++) {
                starts[i] = rows.get(i);
            }
            return new Scene(lines, sections, starts);
        }

        private static void appendSpace(StringBuilder value) {
            if (value.length() > 0 && value.charAt(value.length() - 1) != ' ') {
                value.append(' ');
            }
        }
    }

    /**
     * Writes lines back as script text that {@link #parse} reads into the same lines: headings
     * on their own rows, "ROLE: text" for dialogue and each line's notes in parentheses after it.
     */
    static String toText(List<Line> lines) {
        return toText(lines, null);
    }

    /**
     * Like {@link #toText(List)}, with a page marker in the text's language (an ISO 639-1 code)
     * where each line's page begins, so the pages stay where they were.
     */
    static String toText(List<Line> lines, String languageCode) {
        StringBuilder text = new StringBuilder();
        String act = "";
        String section = "";
        int page = 0;
        for (Line line : lines) {
            if (line.page > 0 && line.page != page) {
                blankLine(text);
                text.append(pageMarker(languageCode, line.page)).append('\n');
                page = line.page;
            }
            if (!line.section.equals(section)) {
                int split = line.section.indexOf(SECTION_JOIN);
                String lineAct = split < 0 ? line.section : line.section.substring(0, split);
                String scene = split < 0 ? "" : line.section.substring(split + SECTION_JOIN.length());
                boolean actHeading = split >= 0 || ACT.matcher(fold(lineAct)).matches();
                if (actHeading && !lineAct.equals(act)) {
                    blankLine(text);
                    text.append(lineAct).append('\n');
                    act = lineAct;
                }
                String own = actHeading ? scene : line.section;
                if (!own.isEmpty()) {
                    blankLine(text);
                    text.append(own).append('\n');
                }
                text.append('\n');
                section = line.section;
            }
            // The parser gives a line every note that follows it until the next cue.
            text.append(line.role).append(": ").append(balanced(line.text.trim())).append('\n');
            for (String note : line.notes) {
                String clean = balanced(note.trim());
                if (clean.isEmpty()) {
                    continue;
                }
                boolean wrapped = (clean.startsWith("(") && clean.endsWith(")"))
                    || (clean.startsWith("[") && clean.endsWith("]"));
                text.append(wrapped ? clean : "(" + clean + ")").append('\n');
            }
        }
        return text.toString().trim();
    }

    // ---------------------------------------------------------------- Pages

    /**
     * Whether the app has numbered this text's pages. Its first line then has a page; a page
     * number typed further down, or one from the source, does not number the text.
     */
    boolean hasPages() {
        return !lines.isEmpty() && lines.get(0).page > 0;
    }

    /** The highest page of these lines, or 0 without pages. */
    int lastPage() {
        int last = 0;
        for (Line line : lines) {
            last = Math.max(last, line.page);
        }
        return last;
    }

    /**
     * The first line on the page, or on the next page with lines when a page lost all of its lines
     * to edits; -1 when the lines end before it or the text has no pages.
     */
    int firstLineOf(int page) {
        if (!hasPages()) {
            return -1;
        }
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).page >= page) {
                return i;
            }
        }
        return -1;
    }

    /** The page marker row for a page in the text's language (ISO 639-1); English when unknown. */
    static String pageMarker(String languageCode, int page) {
        String word;
        switch (languageCode == null ? "" : languageCode) {
            case "tr" -> word = "Sayfa";
            case "de" -> word = "Seite";
            case "es", "pt" -> word = "Página";
            case "it" -> word = "Pagina";
            default -> word = "Page";
        }
        return word + " " + page;
    }

    /** The page a page marker row opens, or 0 when the row is not one. */
    static int pageMarkerNumber(String row) {
        Matcher marker = PAGE_MARKER.matcher(fold(row.trim()));
        if (!marker.matches()) {
            return 0;
        }
        return Integer.parseInt(marker.group(1));
    }

    /**
     * The text with pages: unchanged when the app already numbered them, otherwise numbered by
     * {@link #paginate}. A text keeps its numbers from then on, so the whole cast can say
     * "page 14" and mean the same lines after anyone's edits.
     */
    static String withPages(String text, String languageCode) {
        return parse(text).hasPages() ? text : paginate(text, languageCode);
    }

    /**
     * Numbers the pages afresh. A page holds about {@link #PAGE_LETTERS} letters of lines, a line
     * is never split, and every scene starts on a new page. A marker row goes where each page
     * begins; page markers already in the text are taken out. The lines read exactly as before:
     * if they did not, the text is returned unchanged.
     */
    static String paginate(String text, String languageCode) {
        return paginate(text, languageCode, PAGE_LETTERS);
    }

    /** {@link #paginate(String, String)} with pages of the given size, for tests. */
    static String paginate(String text, String languageCode, int pageLetters) {
        String[] source = text.split("\\r\\n|[\\r\\n]", -1);
        List<String> rows = new ArrayList<>();
        for (String row : source) {
            if (pageMarkerNumber(row) == 0) {
                rows.add(row);
            }
        }
        String plain = String.join("\n", rows);
        Scene scene = parse(plain);
        if (scene.lines.isEmpty()) {
            return text;
        }
        int[] pages = pagesOf(scene, pageLetters);
        Map<Integer, Integer> markers = new LinkedHashMap<>();
        for (int i = 0; i < pages.length; i++) {
            if (i == 0 || pages[i] != pages[i - 1]) {
                // Page 1 starts at the top, so a title and cast list before the first line are on it.
                markers.putIfAbsent(i == 0 ? 0 : scene.rows[i], pages[i]);
            }
        }
        StringBuilder numbered = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            Integer page = markers.get(i);
            if (page != null) {
                numbered.append(pageMarker(languageCode, page)).append('\n');
            }
            numbered.append(rows.get(i));
            if (i < rows.size() - 1) {
                numbered.append('\n');
            }
        }
        String result = numbered.toString();
        Scene check = parse(result);
        if (check.lines.size() != scene.lines.size()) {
            return text;
        }
        for (int i = 0; i < pages.length; i++) {
            Line before = scene.lines.get(i);
            Line after = check.lines.get(i);
            if (after.page != pages[i] || !after.role.equals(before.role) || !after.text.equals(before.text)
                || !after.section.equals(before.section) || !after.notes.equals(before.notes)) {
                return text;
            }
        }
        return result;
    }

    /** The page of each line when the pages are numbered afresh (see {@link #paginate}). */
    static int[] pagesOf(Scene scene, int pageLetters) {
        Set<Integer> sectionStarts = new java.util.HashSet<>();
        for (Section section : scene.sections) {
            sectionStarts.add(section.start);
        }
        int[] pages = new int[scene.lines.size()];
        int page = 1;
        int used = 0;
        for (int i = 0; i < pages.length; i++) {
            int letters = letters(scene.lines.get(i));
            if (i > 0 && (sectionStarts.contains(i) || used + letters > pageLetters)) {
                page++;
                used = 0;
            }
            pages[i] = page;
            used += letters;
        }
        return pages;
    }

    /** How much of a page a line takes: its role, words and notes, and at least one row's worth. */
    static int letters(Line line) {
        int count = codePoints(line.role) + codePoints(line.text);
        for (String note : line.notes) {
            count += codePoints(note);
        }
        return Math.max(LINE_LETTERS, count);
    }

    private static int codePoints(String value) {
        return value.codePointCount(0, value.length());
    }

    /**
     * An unclosed bracket would make the parser read every following row as part of one note,
     * so brackets that do not pair up are dropped.
     */
    static String balanced(String value) {
        StringBuilder open = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character == '(' || character == '[') {
                open.append(character == '(' ? ')' : ']');
            } else if (character == ')' || character == ']') {
                if (open.length() == 0 || open.charAt(open.length() - 1) != character) {
                    return value.replaceAll("[()\\[\\]]", "").replaceAll("\\s+", " ").trim();
                }
                open.setLength(open.length() - 1);
            }
        }
        return open.length() == 0 ? value : value.replaceAll("[()\\[\\]]", "").replaceAll("\\s+", " ").trim();
    }

    private static void blankLine(StringBuilder text) {
        if (text.length() > 0 && !text.toString().endsWith("\n\n")) {
            text.append('\n');
        }
    }

    static final class Line {
        final String role;
        final String text;
        final String section;
        final List<String> notes;
        /** The page the app gave the line, counted from 1; 0 when the text has no pages. */
        final int page;

        private Line(String role, String text, String section, List<String> notes, int page) {
            this.role = role;
            this.text = text;
            this.section = section;
            this.notes = Collections.unmodifiableList(new ArrayList<>(notes));
            this.page = page;
        }

        /**
         * A line written or changed by the user in the line editor. It keeps the page it is on, and a
         * new line takes the page of the line before it, so no other page moves.
         */
        static Line of(String role, String text, String section, List<String> notes, int page) {
            return new Line(role, text, section, notes, page);
        }
    }

    static final class Section {
        final String title;
        final int start;
        final int end;

        private Section(String title, int start, int end) {
            this.title = title;
            this.start = start;
            this.end = end;
        }
    }
}
