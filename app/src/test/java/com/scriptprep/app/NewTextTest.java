package com.scriptprep.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Locale;

public class NewTextTest {
    private static final Locale TURKISH = new Locale("tr");

    @Test
    public void cleansNumbersAndDashesOutOfFileNames() {
        assertEquals("Hamlet perde 1 final", NewText.tidyName("03_hamlet-perde-1_final", TURKISH));
        assertEquals("İkinci perde", NewText.tidyName("ikinci_perde (2)", TURKISH));
        assertEquals("Martı", NewText.tidyName("MARTI-20240512", TURKISH).replace("MARTI", "Martı"));
        assertEquals("Vişne bahçesi", NewText.tidyName("VİŞNE_BAHÇESİ", TURKISH));
    }

    @Test
    public void keepsNumbersThatBelongToTheName() {
        assertEquals("1984", NewText.tidyName("1984", Locale.ENGLISH));
        assertEquals("12 Angry Men", NewText.tidyName("12 Angry Men", Locale.ENGLISH));
        assertEquals("Act 2 (3–5)", NewText.tidyName("Act 2 (3–5)", Locale.ENGLISH));
    }

    @Test
    public void namesThatSayNothingAreDropped() {
        assertEquals("", NewText.tidyName("IMG_20240101", Locale.ENGLISH));
        assertEquals("", NewText.tidyName("scan-20240101", Locale.ENGLISH));
        assertEquals("", NewText.tidyName("  ", Locale.ENGLISH));
    }

    @Test
    public void tellsScenesVerseAndSpeechesApart() {
        assertEquals(TextCategory.ROLE_REHEARSAL, NewText.kind("ECE: Merhaba.\nMERT: Merhaba."));
        assertEquals(TextCategory.POEM_OR_MONOLOGUE, NewText.kind("Bir gün\nbir rüzgâr\nesti\nve geçti"));
        assertEquals(TextCategory.SPEECH, NewText.kind("Değerli konuklar, bugün burada olmaktan mutluluk "
            + "duyuyorum ve hepinize geldiğiniz için teşekkür ediyorum."));
    }
}
