package com.hchen.appretention.hook.system.opt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class RecentTaskPolicyTest {
    @Test
    public void recognizesOnlyKnownTaskAndFlagOrder() {
        assertTrue(RecentTaskPolicy.cleanupSignature(new String[]{"com.android.server.wm.Task", "boolean", "boolean"}));
        assertTrue(RecentTaskPolicy.cleanupSignature(new String[]{"com.android.server.wm.TaskRecord", "boolean", "boolean"}));
        assertFalse(RecentTaskPolicy.cleanupSignature(new String[]{"int", "boolean", "boolean"}));
        assertFalse(RecentTaskPolicy.cleanupSignature(new String[]{"com.android.server.wm.Task", "int", "boolean"}));
        assertFalse(RecentTaskPolicy.cleanupSignature(new String[]{"com.android.server.wm.Task", "boolean", "boolean", "boolean"}));
        assertFalse(RecentTaskPolicy.cleanupSignature(null));
    }

    @Test
    public void filtersProtectedOnlyWithoutMutatingFrameworkList() {
        List<String> input = Collections.unmodifiableList(Arrays.asList("a", "b", "c"));
        assertEquals(Arrays.asList("a", "c"), RecentTaskPolicy.withoutProtected(input, "b"::equals));
        assertEquals(Arrays.asList("a", "b", "c"), input);
    }

    @Test
    public void doesNotAllocateReplacementWhenNothingIsProtected() {
        assertNull(RecentTaskPolicy.withoutProtected(Arrays.asList("a", "b"), p -> false));
        assertNull(RecentTaskPolicy.withoutProtected(Collections.emptyList(), p -> true));
    }

    @Test
    public void allProtectedProducesEmptyKillListNotCancelledTaskRemoval() {
        ArrayList<String> remaining = RecentTaskPolicy.withoutProtected(Arrays.asList("a", "b"), p -> true);
        assertTrue(remaining.isEmpty());
    }

    @Test
    public void eachPredicateIsEvaluatedOnlyOnce() {
        AtomicInteger calls = new AtomicInteger();
        RecentTaskPolicy.withoutProtected(Arrays.asList("a", "b", "c"), p -> {
            calls.incrementAndGet();
            return !"a".equals(p);
        });
        assertEquals(3, calls.get());
    }
}
