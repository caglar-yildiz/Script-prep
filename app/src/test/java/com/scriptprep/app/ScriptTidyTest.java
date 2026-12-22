package com.scriptprep.app;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

public class ScriptTidyTest {
    @Test
    public void takesTheRolesOfSpokenLinesOnly() {
        assertEquals(Arrays.asList("ORGON", "M. LOYAL"), ScriptTidy.rolesOf(Arrays.asList(
            "SAHNE IV",
            "*M. LOYAL, MADAM PERNELLE, ORGON.*",
            "ORGON: Bu adam da ne istiyor?",
            "(Kapı çalınır: biri gelir.)",
            "M. LOYAL: Günaydın, hemşire hanım.",
            "ORGON: Buyurun.",
            "efendiyle görüşmek istiyorum, lûtfen: haber verirmisiniz?")));
    }

    @Test
    public void sendsNoHeadingOrJointDirectionOnAsAKnownRole() {
        assertEquals(Arrays.asList("WARREN"), ScriptTidy.rolesOf(Arrays.asList(
            "SAHNE: Karanlık bir salon.",
            "FİNAL BÖLÜMÜ: Adada son gün",
            "BLORE ve VERA aynı anda: Hayır!",
            "Arthur Richmond'ı: hatırlıyor musunuz?",
            "WARREN: Bunu kim yazdı?")));
    }
}
