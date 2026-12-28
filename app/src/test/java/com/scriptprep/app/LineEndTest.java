package com.scriptprep.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Locale;

public class LineEndTest {
    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");
    private static final String LINE = "Bu kapıyı bir daha açarsan seni burada istemem.";

    private static int after(String line, String heard) {
        return LineEnd.pauseAfter(line, heard, TURKISH);
    }

    @Test
    public void aPauseInsideTheLineNeverEndsIt() {
        String[] words = {"bu", "kapıyı", "bir", "daha", "açarsan", "seni", "burada"};
        StringBuilder heard = new StringBuilder();
        for (String word : words) {
            heard.append(word).append(' ');
            assertEquals(heard.toString(), LineEnd.NOT_YET, after(LINE, heard.toString()));
        }
    }

    @Test
    public void theLastWordsEndTheLine() {
        assertEquals(LineEnd.SURE_MILLIS, after(LINE, "bu kapıyı bir daha açarsan seni burada istemem"));
        // Words lost on the way do not matter once the end is heard.
        assertEquals(LineEnd.SURE_MILLIS, after(LINE, "kapıyı bir daha seni burada istemem"));
        assertEquals(LineEnd.SURE_MILLIS, after("Işık söndü mü?", "isik sondu mu"));
    }

    @Test
    public void aMisheardEndingWaitsLonger() {
        assertEquals(LineEnd.LIKELY_MILLIS, after(LINE, "bu kapıyı bir daha açarsan seni burada iste mem"));
        assertEquals(LineEnd.SURE_MILLIS, after(LINE, "bu kapıyı bir daha açarsan seni burada istemen"));
    }

    @Test
    public void theLastWordAloneIsNotTheEnd() {
        assertEquals(LineEnd.NOT_YET, after(LINE, "istemem"));
        assertEquals(LineEnd.NOT_YET, after("Dün gece seni düşündüm sonra da ben", "dün gece seni ben"));
    }

    @Test
    public void repeatedWordsAreTakenForTheFirstOnes() {
        assertEquals(LineEnd.NOT_YET, after("Git. Git dedim. Git!", "git"));
        assertEquals(LineEnd.NOT_YET, after("Git. Git dedim. Git!", "git git dedim"));
        assertEquals(LineEnd.SURE_MILLIS, after("Git. Git dedim. Git!", "git git dedim git"));
        assertEquals(LineEnd.NOT_YET, after("Hayır, hayır, hayır!", "hayır hayır"));
    }

    @Test
    public void shortLines() {
        assertEquals(LineEnd.SURE_MILLIS, after("Evet.", "evet"));
        assertEquals(LineEnd.NOT_YET, after("Evet.", "şey"));
        assertEquals(LineEnd.NOT_YET, after("Tamam anne.", "tamam"));
        assertEquals(LineEnd.LIKELY_MILLIS, after("Tamam anne.", "anne"));
        assertEquals(LineEnd.NOT_YET, after("Evet.", ""));
    }

    @Test
    public void directionsAreNotSpoken() {
        assertEquals(LineEnd.SURE_MILLIS, after("Seni özledim. (kapıya doğru yürür)", "seni özledim"));
    }

    @Test
    public void textHeardBeforeAPauseIsKept() {
        HeardText heard = new HeardText();
        assertTrue(heard.partial("bu kapıyı"));
        assertFalse(heard.partial("bu kapıyı"));
        assertTrue(heard.partial("bu kapıyı bir daha"));
        assertTrue(heard.partial("açarsan seni"));
        assertEquals("bu kapıyı bir daha açarsan seni", heard.all());
        heard.result("açarsan seni burada");
        assertTrue(heard.partial("istemem"));
        assertEquals("bu kapıyı bir daha açarsan seni burada istemem", heard.all());
    }

    @Test
    public void aCorrectionReplacesTheRunningText() {
        HeardText heard = new HeardText();
        heard.partial("bu kapı bir");
        heard.partial("bu kapıyı bir daha");
        assertEquals("bu kapıyı bir daha", heard.all());
        heard.keepRunning();
        assertEquals("bu kapıyı bir daha", heard.all());
    }
}
