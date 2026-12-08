package com.scriptprep.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

public class PagesTest {
    /** A made-up line of about {@code letters} letters, so tests can fill pages. */
    private static String words(int letters, int seed) {
        String[] pool = {"bugün", "yarın", "kapı", "pencere", "deniz", "rüzgâr", "masa", "mektup", "saat", "yol"};
        StringBuilder text = new StringBuilder();
        int i = seed;
        while (text.length() < letters) {
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(pool[i++ % pool.length]);
        }
        return text.append('.').toString();
    }

    private static String play(int scenes, int linesPerScene, int letters) {
        StringBuilder text = new StringBuilder("BİR OYUN\nKişiler: AYŞE, MEHMET\n\n");
        int seed = 0;
        for (int s = 1; s <= scenes; s++) {
            text.append(s).append(". Sahne\n");
            for (int l = 0; l < linesPerScene; l++) {
                text.append(l % 2 == 0 ? "AYŞE" : "MEHMET").append(": ").append(words(letters, seed++)).append('\n');
                if (l % 5 == 4) {
                    text.append("(Bir süre susar.)\n");
                }
            }
            text.append('\n');
        }
        return text.toString();
    }

    private static void assertSameLines(Scene expected, Scene actual) {
        assertEquals(expected.lines.size(), actual.lines.size());
        for (int i = 0; i < expected.lines.size(); i++) {
            Scene.Line a = expected.lines.get(i);
            Scene.Line b = actual.lines.get(i);
            assertEquals(a.role, b.role);
            assertEquals(a.text, b.text);
            assertEquals(a.section, b.section);
            assertEquals(a.notes, b.notes);
        }
        assertEquals(expected.sections.size(), actual.sections.size());
    }

    @Test
    public void numbersPagesWithoutChangingHowTheTextReads() {
        String text = play(4, 30, 120);
        String numbered = Scene.paginate(text, "tr");
        Scene before = Scene.parse(text);
        Scene after = Scene.parse(numbered);

        assertSameLines(before, after);
        assertTrue(after.hasPages());
        assertFalse(before.hasPages());
        assertEquals(1, after.lines.get(0).page);
        assertTrue(numbered.startsWith("Sayfa 1\n"));
        assertTrue(after.lastPage() > 4);
    }

    @Test
    public void fillsAPageToAboutAPrintedPageAndStartsEveryScene() {
        Scene scene = Scene.parse(Scene.paginate(play(3, 40, 150), "tr"));

        int page = 1;
        int letters = 0;
        for (int i = 0; i < scene.lines.size(); i++) {
            Scene.Line line = scene.lines.get(i);
            assertTrue(line.page == page || line.page == page + 1);
            if (line.page != page) {
                // The page that ended was full enough that this line did not fit, or a scene began.
                boolean sceneStart = !line.section.equals(scene.lines.get(i - 1).section);
                assertTrue(sceneStart || letters + Scene.letters(line) > Scene.PAGE_LETTERS);
                page = line.page;
                letters = 0;
            }
            letters += Scene.letters(line);
            assertTrue(letters <= Scene.PAGE_LETTERS);
        }
        for (Scene.Section section : scene.sections) {
            if (section.start > 0) {
                assertTrue(scene.lines.get(section.start).page > scene.lines.get(section.start - 1).page);
            }
        }
    }

    @Test
    public void countsAShortLineAsARowOnPaper() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 45; i++) {
            text.append(i % 2 == 0 ? "ALİ" : "VELİ").append(": Evet.\n");
        }
        Scene scene = Scene.parse(Scene.paginate(text.toString(), "tr"));

        int perPage = Scene.PAGE_LETTERS / Scene.LINE_LETTERS;
        assertEquals(1, scene.lines.get(perPage - 1).page);
        assertEquals(2, scene.lines.get(perPage).page);
        assertEquals(3, scene.lastPage());
    }

    @Test
    public void keepsAMonologueLongerThanAPageWhole() {
        String text = "HAMLET: " + words(4000, 0) + "\nOPHELIA: Efendim?\n";
        Scene scene = Scene.parse(Scene.paginate(text, "tr"));

        assertEquals(1, scene.lines.get(0).page);
        assertEquals(2, scene.lines.get(1).page);
    }

    @Test
    public void putsAPageThatOpensAnActBeforeItsHeadings() {
        String text = "I. PERDE\n1. Sahne\nAYŞE: Bir.\n(Çıkar.)\nII. PERDE\n1. Sahne\nYer: Bahçe\nMEHMET: İki.";
        String numbered = Scene.paginate(text, "tr");

        assertEquals("Sayfa 1\nI. PERDE\n1. Sahne\nAYŞE: Bir.\n(Çıkar.)\nSayfa 2\nII. PERDE\n1. Sahne\nYer: Bahçe\n"
            + "MEHMET: İki.", numbered);
    }

    @Test
    public void readsCuesOnTheirOwnRowTheSameWithPages() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            text.append(i % 2 == 0 ? "AYŞE" : "MEHMET").append('\n').append(words(90, i)).append("\n\n");
        }
        String numbered = Scene.paginate(text.toString(), "tr");

        assertSameLines(Scene.parse(text.toString()), Scene.parse(numbered));
        assertTrue(Scene.parse(numbered).lastPage() > 1);
    }

    @Test
    public void keepsTheNumbersWhenTheTextChanges() {
        String numbered = Scene.paginate(play(2, 30, 120), "tr");
        Scene first = Scene.parse(numbered);
        // A long line added on page 1 makes it longer than a page; nothing after it moves.
        String edited = numbered.replaceFirst("\nMEHMET: ", "\nAYŞE: " + words(1400, 3) + "\nMEHMET: ");

        assertEquals(edited, Scene.withPages(edited, "tr"));
        Scene second = Scene.parse(edited);
        assertEquals(first.lines.size() + 1, second.lines.size());
        assertEquals(first.lastPage(), second.lastPage());
        assertEquals(first.lines.get(first.lines.size() - 1).page, second.lines.get(second.lines.size() - 1).page);
    }

    @Test
    public void writesThePagesBackWithTheLines() {
        Scene scene = Scene.parse(Scene.paginate(play(2, 30, 120), "de"));
        List<Scene.Line> lines = new ArrayList<>(scene.lines);
        Scene.Line second = lines.get(1);
        // An inserted line takes the page of the line before it.
        lines.add(2, Scene.Line.of("AYŞE", "Neu.", second.section, Arrays.asList(), second.page));

        String text = Scene.toText(lines, "de");
        Scene again = Scene.parse(text);

        assertTrue(text.startsWith("Seite 1\n"));
        assertEquals(lines.size(), again.lines.size());
        for (int i = 0; i < lines.size(); i++) {
            assertEquals(lines.get(i).page, again.lines.get(i).page);
            assertEquals(lines.get(i).text, again.lines.get(i).text);
        }
    }

    @Test
    public void writesAndReadsTheMarkerInEveryLanguage() {
        assertEquals("Sayfa 3", Scene.pageMarker("tr", 3));
        assertEquals("Page 3", Scene.pageMarker("en", 3));
        assertEquals("Page 3", Scene.pageMarker("fr", 3));
        assertEquals("Seite 3", Scene.pageMarker("de", 3));
        assertEquals("Página 3", Scene.pageMarker("es", 3));
        assertEquals("Página 3", Scene.pageMarker("pt", 3));
        assertEquals("Pagina 3", Scene.pageMarker("it", 3));
        for (String row : Arrays.asList("Sayfa 3", "PAGE 3", "seite 3", "Página 3", "Pagina 3", " Sayfa  3 ")) {
            assertEquals(row, 3, Scene.pageMarkerNumber(row));
        }
        for (String row : Arrays.asList("3", "Sayfa", "Sayfa 3/9", "Sayfa 3.", "Sayfa üç", "AYŞE: Sayfa 3")) {
            assertEquals(row, 0, Scene.pageMarkerNumber(row));
        }
    }

    @Test
    public void numbersAfreshATextWhosePageNumbersCameFromItsSource() {
        String text = "AYŞE: Bir.\nSayfa 7\nMEHMET: İki.\n12\nAYŞE: Üç.";

        assertFalse(Scene.parse(text).hasPages());
        String numbered = Scene.withPages(text, "tr");

        assertEquals("Sayfa 1\nAYŞE: Bir.\nMEHMET: İki.\n12\nAYŞE: Üç.", numbered);
        assertEquals(Arrays.asList(1, 1, 1), pages(Scene.parse(numbered)));
    }

    @Test
    public void findsTheFirstLineOfAPage() {
        Scene scene = Scene.parse("Sayfa 1\nA: Bir.\nB: İki.\nSayfa 2\nA: Üç.\nSayfa 4\nB: Dört.");

        assertEquals(0, scene.firstLineOf(1));
        assertEquals(2, scene.firstLineOf(2));
        // Page 3 lost its lines to an edit: the next page with lines stands in for it.
        assertEquals(3, scene.firstLineOf(3));
        assertEquals(3, scene.firstLineOf(4));
        assertEquals(-1, scene.firstLineOf(5));
        assertEquals(4, scene.lastPage());
        assertEquals(-1, Scene.parse("A: Bir.").firstLineOf(1));
    }

    @Test
    public void keepsPagesInAScene() {
        Scene scene = Scene.parse(Scene.paginate(play(3, 30, 120), "tr"));
        Scene second = scene.forSection(1);

        assertTrue(second.hasPages());
        assertEquals(scene.lines.get(scene.sections.get(1).start).page, second.lines.get(0).page);
    }

    @Test
    public void leavesATextWithoutLinesAlone() {
        assertEquals("", Scene.paginate("", "tr"));
        assertEquals("Sadece bir başlık", Scene.withPages("Sadece bir başlık", "tr"));
    }

    @Test
    public void readsASoloTextWithoutItsPageMarkers() {
        Scene scene = Scene.parseSolo("Sayfa 1\nBir dize\nSayfa 2\nİki dize", "Sen", true);

        assertEquals(2, scene.lines.size());
        assertEquals("İki dize", scene.lines.get(1).text);
    }

    /** Texts the parser reads in tricky ways: cues on their own row, open brackets, dashes, labels. */
    private static final String[] TRICKY = {
        "AYŞE: Merhaba.\nMEHMET — Selam.\n\nDOKTOR\nNasılsınız?",
        "ORGON. — Sormayın.\nM. LOYAL. — Günaydın.",
        "ALİ: Gitti. — Peki dedim.\nVELİ: Tamam.",
        "I. PERDE\n1. Sahne\nAYŞE: Bir\niki üç.\n(Çıkar.)\nMEHMET: Dört.",
        "SAHNE I\nAYŞE: Bir (güler) iki.\nMEHMET: Üç.\n(Işıklar söner.)",
        "- AHMET: Gel buraya.\n— AYŞE — Geliyorum.\n– Ahmet: Çabuk ol.\n— AYŞE\nTamam.",
        "AHMET: Bak.\n— Gel buraya.\n— Bak: şurada.",
        "ALİ: Yarın\nSaat 12:30'da gel.\nASKER 2: 3 kişi geldi.",
        "I. PERDE\nYer: Bir köy kahvesi.\nAHMET: Çay!\nNot: Işık azalır.\nAYŞE: Geldi.",
        "Ali - Merhaba.\nVeli - Selam.\nAli - Nasılsın?\nVeli - İyiyim.",
        "Orgon. — Bir.\nCleante. — İki.\nOrgon. — Üç.\nCleante. — Dört.\nDorine. — Beş.",
        "Ali - Merhaba.\nAli - Nasılsın?\nASKER 2: 3 kişi geldi.\n- VELİ: Gel.",
        "AYŞE: Peki.\nİç çeker.\nAHMET: Ne oldu?",
        "SAHNE 1\nAHMET: Bir (güler\nSAHNE 2\nAYŞE: İki (oturur\nAHMET: Üç.",
        "AYŞE\n(fısıldar)\nGel.\n\nMEHMET\nGeliyorum.\n12\nAYŞE\nÇabuk.\nPERDE SONU\nII. PERDE\nMEHMET: Tamam.",
        "**AYŞE** Bir.\n*Kapı çalar.*\n**MEHMET:** İki.\nINT. MUTFAK - GECE\nAYŞE: Üç.\nSON",
    };

    @Test
    public void readsEveryTrickyTextTheSameWithAPageOnEveryLine() throws Exception {
        List<String> texts = new ArrayList<>(Arrays.asList(TRICKY));
        texts.addAll(sampleScripts());
        for (String text : texts) {
            // A page of one letter puts a marker before every line: the hardest place for one.
            String numbered = Scene.paginate(text, "tr", 1);
            Scene before = Scene.parse(text);
            Scene after = Scene.parse(numbered);
            assertSameLines(before, after);
            for (int i = 0; i < after.lines.size(); i++) {
                assertEquals(numbered, i + 1, after.lines.get(i).page);
            }
            // Writing the lines back keeps every page.
            assertEquals(pages(after), pages(Scene.parse(Scene.toText(after.lines, "tr"))));
        }
    }

    /** The sample scene of every interface language, as the app ships it. */
    private static List<String> sampleScripts() throws Exception {
        List<String> scripts = new ArrayList<>();
        File res = new File("src/main/res");
        Pattern sample = Pattern.compile("<string name=\"sample_script\">(.*?)</string>", Pattern.DOTALL);
        for (File folder : res.listFiles((dir, name) -> name.startsWith("values"))) {
            File strings = new File(folder, "strings.xml");
            if (!strings.exists()) {
                continue;
            }
            Matcher found = sample.matcher(new String(Files.readAllBytes(strings.toPath()), StandardCharsets.UTF_8));
            if (found.find()) {
                scripts.add(found.group(1).replace("\\n", "\n").replace("\\'", "'").replace("\\\"", "\"")
                    .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">"));
            }
        }
        assertEquals(7, scripts.size());
        return scripts;
    }

    /** The pages the iOS test pins for the same play, so both apps number a shared text alike. */
    private static final List<Integer> IOS_PAGES = Arrays.asList(
        1, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 3,
        3, 3, 3, 3, 3, 3, 3, 4, 4, 4, 4, 4, 4, 4, 4, 4, 5, 5, 5, 5,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 7, 7, 7, 7, 7, 7, 7, 7, 7, 8, 8,
        8, 8, 8, 8, 8, 8, 8, 9, 9, 9, 9, 9, 9, 9, 9, 9, 10, 10, 10, 10,
        11, 11, 11, 11, 11, 11, 11, 11, 11, 12, 12, 12, 12, 12, 12, 12, 12, 12, 13, 13,
        13, 13, 13, 13, 13, 13, 13, 14, 14, 14, 14, 14, 14, 14, 14, 14, 15, 15, 15, 15);

    @Test
    public void numbersTheSameTextLikeIos() {
        assertEquals(IOS_PAGES, pages(Scene.parse(Scene.paginate(play(3, 40, 150), "tr"))));
    }

    private static List<Integer> pages(Scene scene) {
        List<Integer> pages = new ArrayList<>();
        for (Scene.Line line : scene.lines) {
            pages.add(line.page);
        }
        return pages;
    }
}
