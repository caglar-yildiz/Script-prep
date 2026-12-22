package com.scriptprep.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public class RecordingChoiceTest {
    private static Map<String, Long> takes(Object... uidAndTime) {
        Map<String, Long> result = new HashMap<>();
        for (int i = 0; i < uidAndTime.length; i += 2) {
            result.put((String) uidAndTime[i], ((Number) uidAndTime[i + 1]).longValue());
        }
        return result;
    }

    @Test
    public void newActorReplacesTheOneWhoGaveUpTheRole() {
        // X recorded the whole role first; Y took the role over and recorded it again.
        assertEquals("y", RecordingChoice.preferredVoice(takes("x", 100, "y", 200), Collections.singletonList("y")));
    }

    @Test
    public void currentActorWinsEvenWithOlderTakes() {
        // Someone who does not play the character recorded it later, by mistake.
        assertEquals("y", RecordingChoice.preferredVoice(takes("x", 300, "y", 200), Collections.singletonList("y")));
    }

    @Test
    public void newestTakeWinsWhenTheCastIsUnknown() {
        assertEquals("y", RecordingChoice.preferredVoice(takes("x", 100, "y", 200), null));
        assertEquals("x", RecordingChoice.preferredVoice(takes("x", 300, "y", 200), Collections.emptyList()));
    }

    @Test
    public void newestTakeWinsAmongActorsSharingARole() {
        assertEquals("b", RecordingChoice.preferredVoice(takes("a", 100, "b", 200, "c", 900), Arrays.asList("a", "b")));
    }

    @Test
    public void tiesGoToTheSameVoiceOnEveryDevice() {
        assertEquals("a", RecordingChoice.preferredVoice(takes("b", 100, "a", 100), null));
    }

    @Test
    public void readsTheUidFromAFileName() {
        assertEquals("uid123", RecordingChoice.uidOf("0a1b2c_uid123.m4a"));
        assertNull(RecordingChoice.uidOf("0a1b2c_uid123.m4a.part"));
        assertNull(RecordingChoice.uidOf("nouid.m4a"));
        assertNull(RecordingChoice.uidOf("_x.m4a"));
    }
}
