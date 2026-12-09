package com.hchen.appretention.hook.system.opt;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RetentionRulesTest {
    @Test
    public void blocksOnlyKnownRoutineCountAndAgeReasons() {
        for (int sub : new int[]{2, 3, 4}) assertTrue(RetentionRules.block(13, sub, "x", null, true));
        for (int sub : new int[]{1, 5, 6, 7, 30, 999})
            assertFalse(RetentionRules.block(13, sub, "cached #2", null, true));
    }

    @Test
    public void recentsProtectionIsIndependentOfForceStop() {
        assertTrue(RetentionRules.block(10, 22, "remove task", null, true));
        assertFalse(RetentionRules.block(10, 22, "remove task", null, false));
        for (int sub : new int[]{0, 21, 23, 24, 25, 999})
            assertFalse(RetentionRules.block(10, sub, "cached #2", null, true));
    }

    @Test
    public void crashesPermissionsUpdatesAndLowMemoryAlwaysProceed() {
        for (int reason : new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 11, 12, 14, 15, 16, 999}) {
            assertFalse(RetentionRules.block(reason, 2, "cached #2", null, true));
            assertFalse(RetentionRules.block(reason, 22, "remove task", null, true));
        }
    }

    @Test
    public void android17MemoryLimiterIsNotMisclassifiedAsCachedTrimming() {
        assertFalse(RetentionRules.block(13, 0, "MemoryLimiter:AnonSwap", null, true));
        assertFalse(RetentionRules.block(13, 2, "cached #1", "MemoryLimiter:AnonSwap limit exceeded", true));
    }

    @Test
    public void recoveryDescriptionsOverrideRoutineCodes() {
        for (String text : new String[]{"thermal", "ANR", "permission revoked", "force stop",
            "force-stop", "force_stop", "Java crash", "package update", "uninstall",
            "low memory", "excessive CPU", "OOM kill"}) {
            assertFalse(RetentionRules.block(13, 2, text, null, true));
            assertFalse(RetentionRules.block(13, 2, "cached #1", text, true));
        }
    }

    @Test
    public void legacyTextHasStrictBoundaries() {
        for (String text : new String[]{"cached #12", "empty #0", "too many cached",
            "too many empty", "empty for too long", "empty for 1800s"}) {
            assertTrue(RetentionRules.block(-1, -1, text, null, true));
            assertTrue(RetentionRules.block(13, 0, text, null, false));
        }
        for (String text : new String[]{"cached #", "cached #1 update", "cached #x", "empty for s",
            "empty for 2mins", "too many cached recovery", "kill background", "", null}) {
            assertFalse(RetentionRules.block(-1, -1, text, null, true));
        }
    }

    @Test
    public void legacyRecentsRespectsTheSwitch() {
        assertTrue(RetentionRules.block(-1, -1, "remove task", null, true));
        assertFalse(RetentionRules.block(-1, -1, "remove task", null, false));
    }

    @Test
    public void unknownReasonsFailOpenEvenWithMissingText() {
        assertFalse(RetentionRules.block(13, 0, null, null, true));
        assertFalse(RetentionRules.block(-1, -1, null, null, true));
        assertFalse(RetentionRules.block(500, 2, "cached #1", null, true));
    }
}
