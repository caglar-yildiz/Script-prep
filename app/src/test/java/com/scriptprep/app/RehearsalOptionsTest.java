package com.scriptprep.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.scriptprep.app.RehearsalOptions.Mode;

import org.junit.Test;

public class RehearsalOptionsTest {
    private final Scene scene = Scene.parse("ECE: Bir.\nMERT: İki.\nMERT: Üç.\nDOKTOR: Dört.\nMERT: Beş.\nECE: Altı.");

    @Test
    public void findsTheActorsNextLineAfterTheCurrentOne() {
        assertEquals(5, RehearsalOptions.nextOwnLine(scene.lines, "ECE", 0));
        assertEquals(5, RehearsalOptions.nextOwnLine(scene.lines, "ECE", 2));
        assertEquals(2, RehearsalOptions.nextOwnLine(scene.lines, "MERT", 1));
    }

    @Test
    public void hasNoNextLineAfterTheActorsLast() {
        assertEquals(-1, RehearsalOptions.nextOwnLine(scene.lines, "ECE", 5));
        assertEquals(-1, RehearsalOptions.nextOwnLine(scene.lines, "DOKTOR", 3));
        assertEquals(-1, RehearsalOptions.nextOwnLine(scene.lines, null, 0));
    }

    @Test
    public void listeningReadsEveryLineAndPractisingWaitsForTheActors() {
        assertTrue(RehearsalOptions.shouldSpeak(Mode.LISTEN, "ECE", "ECE"));
        assertTrue(RehearsalOptions.shouldSpeak(Mode.PRACTICE, "ECE", "MERT"));
        assertFalse(RehearsalOptions.shouldSpeak(Mode.PRACTICE, "ECE", "ECE"));
    }
}
