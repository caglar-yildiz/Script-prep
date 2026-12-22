package com.scriptprep.app;

import java.util.List;
import java.util.Map;

/** Which ensemble take plays; plain Java, so it is tested on the JVM. */
final class RecordingChoice {
    private RecordingChoice() {
    }

    /** The uid in a local recording's file name ({lineKey}_{uid}.m4a), or null. */
    static String uidOf(String fileName) {
        int split = fileName.indexOf('_');
        if (!fileName.endsWith(".m4a") || split <= 0 || split >= fileName.length() - 5) {
            return null;
        }
        return fileName.substring(split + 1, fileName.length() - 4);
    }

    /**
     * Whose takes of a character play: among the members who play it now, the one who recorded
     * it last; if none of them recorded it, whoever recorded it last. Ties go to the smaller uid,
     * so every device picks the same voice.
     *
     * @param newestByUid uid → time of that member's newest take of the character
     * @param holders uids of the members who play the character now, or null when unknown
     */
    static String preferredVoice(Map<String, Long> newestByUid, List<String> holders) {
        String best = null;
        boolean bestHolds = false;
        long bestTime = Long.MIN_VALUE;
        for (Map.Entry<String, Long> entry : newestByUid.entrySet()) {
            boolean holds = holders != null && holders.contains(entry.getKey());
            long time = entry.getValue();
            boolean better;
            if (best == null || holds != bestHolds) {
                better = best == null || holds;
            } else if (time != bestTime) {
                better = time > bestTime;
            } else {
                better = entry.getKey().compareTo(best) < 0;
            }
            if (better) {
                best = entry.getKey();
                bestHolds = holds;
                bestTime = time;
            }
        }
        return best;
    }
}
