package com.scriptprep.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** A copy of the site's ready texts, read the way the app reads them. */
public class ReadyTextsTest {
    private static final Path ROOT = Paths.get("src/test/resources/ready");

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(ROOT.resolve(path)), StandardCharsets.UTF_8);
    }

    private static ReadyTexts load(ScriptLanguage language) throws Exception {
        return ReadyTexts.parse(language, read(language.code + "/catalog.json"), read(language.code + "/speeches.json"));
    }

    @Test
    public void everyPlayParsesIntoItsScenesLinesAndRoles() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (ScriptLanguage language : ReadyTexts.LANGUAGES) {
            ReadyTexts texts = load(language);
            assertFalse(texts.plays.isEmpty());
            for (ReadyTexts.Play play : texts.plays) {
                Scene scene = Scene.parse(read(language.code + "/plays/" + play.slug + ".txt"));
                if (scene.sections.size() != play.sections.size()) {
                    wrong.add(play.slug + ": " + scene.sections.size() + " scenes, not " + play.sections.size());
                    continue;
                }
                for (int i = 0; i < play.sections.size(); i++) {
                    ReadyTexts.Section expected = play.sections.get(i);
                    Scene section = scene.forSection(i);
                    Set<String> roles = new LinkedHashSet<>(section.roles);
                    if (section.lines.size() != expected.lines || !roles.equals(new LinkedHashSet<>(expected.cast))) {
                        Set<String> odd = new LinkedHashSet<>(roles);
                        odd.removeAll(expected.cast);
                        Set<String> lost = new LinkedHashSet<>(expected.cast);
                        lost.removeAll(roles);
                        wrong.add(play.slug + " " + expected.act + "/" + expected.number + ": " + section.lines.size()
                            + " lines, not " + expected.lines + "; extra " + odd + ", missing " + lost);
                    }
                }
            }
        }
        assertTrue(wrong.size() + " wrong:\n" + String.join("\n", wrong), wrong.isEmpty());
    }

    @Test
    public void everySceneIsInItsPlayOrHasItsOwnText() throws Exception {
        for (ScriptLanguage language : ReadyTexts.LANGUAGES) {
            ReadyTexts texts = load(language);
            for (ReadyTexts.ShortScene scene : texts.scenes) {
                if (scene.play == null) {
                    Scene parsed = Scene.parse(read(language.code + "/scenes/" + scene.id + ".txt"));
                    assertEquals(scene.id, scene.lines, parsed.lines.size());
                    assertEquals(scene.id, scene.cast, parsed.roles);
                } else {
                    ReadyTexts.Section section = texts.play(scene.play).sections.get(scene.section);
                    assertEquals(scene.id, section.lines, scene.lines);
                }
            }
            for (ReadyTexts.Play play : texts.plays) {
                for (ReadyTexts.Pick pick : play.picks) {
                    assertTrue(play.slug, pick.monologue == null ? pick.section >= 0 && pick.section < play.sections.size()
                        : texts.monologue(pick.monologue) != null);
                }
            }
        }
    }

    @Test
    public void everyMonologueHasPartsToLearn() throws Exception {
        for (ScriptLanguage language : ReadyTexts.LANGUAGES) {
            for (ReadyTexts.Monologue monologue : load(language).monologues) {
                assertFalse(monologue.id, monologue.parts.isEmpty());
                int lines = 0;
                for (ReadyTexts.Part part : monologue.parts) {
                    lines += part.lines.size();
                }
                assertEquals(monologue.id, lines,
                    TextCategory.POEM_OR_MONOLOGUE.parse(monologue.text(), "A").lines.size());
            }
        }
    }

    @Test
    public void searchIgnoresAccentsAndTurkishLetters() throws Exception {
        ReadyTexts texts = load(ScriptLanguage.TURKISH);
        assertEquals("marti", texts.plays("marti", null).get(0).slug);
        assertEquals("marti", texts.plays("MARTI çehov", null).get(0).slug);
        assertTrue(texts.plays("olmayan oyun", null).isEmpty());
        assertEquals(texts.plays.size(), texts.plays("  ", null).size());
    }

    @Test
    public void everyFilterFindsSomethingInTurkish() throws Exception {
        ReadyTexts texts = load(ScriptLanguage.TURKISH);
        for (ReadyTexts.Filter filter : ReadyTexts.Filter.of(ReadyTexts.Kind.PLAYS)) {
            assertFalse(filter.name(), texts.plays("", filter).isEmpty());
        }
        for (ReadyTexts.Filter filter : ReadyTexts.Filter.of(ReadyTexts.Kind.SCENES)) {
            assertFalse(filter.name(), texts.scenes("", filter).isEmpty());
        }
        for (ReadyTexts.Filter filter : ReadyTexts.Filter.of(ReadyTexts.Kind.MONOLOGUES)) {
            assertFalse(filter.name(), texts.monologues("", filter).isEmpty());
        }
    }
}
