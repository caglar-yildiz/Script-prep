package com.scriptprep.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class TidyCastTest {
    private static ScriptTidy.Page page(String... rows) {
        return new ScriptTidy.Page(true, new ArrayList<>(Arrays.asList(rows)), true);
    }

    @Test
    public void findsSpeakersButNotHeadingsDirectionsOrText() {
        assertEquals("WARREN", TidyCast.speaker("WARREN: Bunu kim yazdı?"));
        assertEquals("husus var", TidyCast.speaker("husus var: kimse bilmiyor."));
        assertNull(TidyCast.speaker("*WARREN, VERA, BLORE*"));
        assertNull(TidyCast.speaker("(Karanlık: bir salon.)"));
        assertNull(TidyCast.speaker("Bir zamanlar. Dedi ki: gel"));
        assertNull(TidyCast.speaker("BİRİNCİ PERDE"));
    }

    @Test
    public void collectsNamesWithCountsExamplesAndTheCastList() {
        List<ScriptTidy.Page> pages = Arrays.asList(
            page("*WARREN, eski bir yargıç*", "WARREN: Bunu kim yazdı?", "EMMA: Bilmem."),
            new ScriptTidy.Page(false, new ArrayList<>(), true),
            new ScriptTidy.Page(true, Arrays.asList("NOT: tidied"), false),
            page("WARREN: İkinci.", "WARREN: Üçüncü.", "SAHNE: Karanlık bir salon."));
        List<TidyCast.Name> names = TidyCast.names(pages);
        assertEquals(3, names.size());
        assertEquals("WARREN", names.get(0).name);
        assertEquals(3, names.get(0).count);
        assertEquals(Arrays.asList("Bunu kim yazdı?", "İkinci."), names.get(0).examples);
        assertEquals("SAHNE", names.get(2).name);
        assertEquals(Arrays.asList("WARREN, eski bir yargıç"), TidyCast.castList(pages));
    }

    @Test
    public void appliesTheAnswer() {
        List<ScriptTidy.Page> pages = Arrays.asList(
            page("SAHNE: Karanlık bir salon.", "WARREN: Şimdi önemli bir", "husus var: kimse bilmiyor."),
            page("WARR3N: Evet.", "BLORE ve VERA aynı anda: Hayır!", "SES: Sessizlik!"),
            page("husus var: yalnız kaldı."));
        Map<String, TidyCast.Decision> decisions = new HashMap<>();
        decisions.put("WARREN", new TidyCast.Decision(TidyCast.Kind.CHARACTER, "WARREN"));
        decisions.put("BLORE", new TidyCast.Decision(TidyCast.Kind.CHARACTER, "BLORE"));
        decisions.put("VERA", new TidyCast.Decision(TidyCast.Kind.CHARACTER, "VERA"));
        decisions.put("WARR3N", new TidyCast.Decision(TidyCast.Kind.SAME, "WARREN"));
        decisions.put("SAHNE", new TidyCast.Decision(TidyCast.Kind.HEADING, "SAHNE"));
        decisions.put("husus var", new TidyCast.Decision(TidyCast.Kind.SENTENCE, "husus var"));
        decisions.put("BLORE ve VERA aynı anda",
            new TidyCast.Decision(TidyCast.Kind.DIRECTION, "BLORE ve VERA aynı anda"));
        List<ScriptTidy.Page> fixed = TidyCast.apply(pages, decisions);
        assertEquals(Arrays.asList("SAHNE", "(Karanlık bir salon.)",
            "WARREN: Şimdi önemli bir husus var: kimse bilmiyor."), fixed.get(0).rows);
        // Words cut at the top of a page go back onto the last speech of the page before.
        assertEquals(Arrays.asList("WARREN: Evet.", "(BLORE ve VERA aynı anda)", "BLORE: Hayır!", "VERA: Hayır!",
            "SES: Sessizlik! husus var: yalnız kaldı."), fixed.get(1).rows);
        assertEquals(Arrays.asList(), fixed.get(2).rows);
    }

    @Test
    public void findsTheCharactersADirectionNames() {
        assertEquals(Arrays.asList("MADAM PERNELLE", "ORGON"),
            TidyCast.speakersIn("Madam Pernelle ile ORGON birlikte", Arrays.asList("ORGON", "MADAM PERNELLE")));
        assertEquals(Arrays.asList(), TidyCast.speakersIn("HEPSİ birlikte", Arrays.asList("ORGON")));
    }
}
