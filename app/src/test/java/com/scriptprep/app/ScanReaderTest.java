package com.scriptprep.app;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

public class ScanReaderTest {
    @Test
    public void takesTheRolesOfSpokenLinesOnly() {
        assertEquals(Arrays.asList("ORGON", "M. LOYAL"), ScanReader.rolesOf(Arrays.asList(
            "SAHNE IV",
            "*M. LOYAL, MADAM PERNELLE, ORGON.*",
            "ORGON: Bu adam da ne istiyor?",
            "(Kapı çalınır: biri gelir.)",
            "M. LOYAL: Günaydın, hemşire hanım.",
            "ORGON: Buyurun.",
            "efendiyle görüşmek istiyorum, lûtfen: haber verirmisiniz?")));
    }
}
