package com.scriptprep.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpeechMeterTest {
    @Test
    public void silenceIsZeroAndFullVoiceIsOne() {
        assertEquals(0, SpeechMeter.loudness(0), 0);
        assertEquals(1, SpeechMeter.loudness(0.6f), 0.001);
        assertTrue(SpeechMeter.loudness(0.02f) < SpeechMeter.loudness(0.1f));
    }

    @Test
    public void wordsLightUpWhole() {
        assertEquals(5, SpeechMeter.wordEnd("Sahne bitti", 2));
        assertEquals(11, SpeechMeter.wordEnd("Sahne bitti", 6));
        assertEquals(11, SpeechMeter.wordEnd("Sahne bitti", 99));
        assertEquals(0, SpeechMeter.wordEnd("", 3));
    }
}
