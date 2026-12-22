package com.scriptprep.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Locale;

public class RoleNamesTest {
    @Test
    public void readsCapitalsByTheRulesOfTheLanguage() {
        assertEquals("Hikmet Efendi", RoleNames.proper("HİKMET EFENDİ", new Locale("tr")));
        assertEquals("Irina", RoleNames.proper("IRINA", Locale.ENGLISH));
        assertEquals("Lady Bracknell", RoleNames.proper("Lady Bracknell", Locale.ENGLISH));
    }
}
