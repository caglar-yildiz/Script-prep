package com.scriptprep.app;

import java.util.Collection;

/**
 * Ensemble rehearsal is free in one group; being in more groups at once is part of Premium. A
 * group has no member limit. Groups a user joined before this rule stay theirs.
 */
final class GroupLimit {
    static final int FREE_GROUPS = 1;

    private GroupLimit() {
    }

    /**
     * Whether the user may create or join one more group.
     *
     * @param current ids of the groups the user is in now
     * @param target the group being joined, or null for a new one
     */
    static boolean mayAdd(boolean premium, Collection<String> current, String target) {
        if (premium || (target != null && current.contains(target))) {
            return true;
        }
        return current.size() < FREE_GROUPS;
    }
}
