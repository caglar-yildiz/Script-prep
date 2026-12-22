package com.scriptprep.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class GroupLimitTest {
    @Test
    public void firstGroupIsFree() {
        assertTrue(GroupLimit.mayAdd(false, Collections.emptyList(), null));
        assertTrue(GroupLimit.mayAdd(false, Collections.emptyList(), "a"));
    }

    @Test
    public void secondGroupNeedsPremium() {
        assertFalse(GroupLimit.mayAdd(false, Collections.singletonList("a"), null));
        assertFalse(GroupLimit.mayAdd(false, Collections.singletonList("a"), "b"));
        assertTrue(GroupLimit.mayAdd(true, Arrays.asList("a", "b", "c"), "d"));
    }

    @Test
    public void openingAGroupYouAreInIsAlwaysAllowed() {
        assertTrue(GroupLimit.mayAdd(false, Arrays.asList("a", "b"), "b"));
    }
}
