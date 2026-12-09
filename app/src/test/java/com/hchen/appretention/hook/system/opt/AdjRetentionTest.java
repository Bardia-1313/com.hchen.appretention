package com.hchen.appretention.hook.system.opt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AdjRetentionTest {
    private static class ModernState {
        private int mCurAdj = 950;
        private int mCurRawAdj = 950;
    }

    private static class LegacyState {
        private int curAdj = 999;
        private int curRawAdj = 999;
    }

    @Test
    public void neverWeakensForegroundServiceOrSystemPriority() {
        for (int value : new int[]{-1000, -900, 0, 100, 200, 500, 600, 700, 800, 899}) {
            assertEquals(value, AdjRetention.retainedAdj(value, true));
            assertEquals(value, AdjRetention.retainedAdj(value, false));
        }
    }

    @Test
    public void clampsOnlyGenuineCachedPriorities() {
        for (int value = 900; value <= 999; value++) {
            assertEquals(700, AdjRetention.retainedAdj(value, true));
            assertEquals(800, AdjRetention.retainedAdj(value, false));
        }
        assertEquals(1001, AdjRetention.retainedAdj(1001, true));
        assertEquals(Integer.MAX_VALUE, AdjRetention.retainedAdj(Integer.MAX_VALUE, true));
    }

    @Test
    public void adjustsModernAndLegacyFieldsWithoutAConstructorHook() {
        ModernState modern = new ModernState();
        LegacyState legacy = new LegacyState();
        assertTrue(AdjRetention.adjustState(modern, true));
        assertEquals(700, modern.mCurAdj);
        assertEquals(700, modern.mCurRawAdj);
        assertTrue(AdjRetention.adjustState(legacy, false));
        assertEquals(800, legacy.curAdj);
        assertEquals(800, legacy.curRawAdj);
    }

    @Test
    public void alreadyProtectedStateIsNotRepeatedlyModified() {
        ModernState state = new ModernState();
        assertTrue(AdjRetention.adjustState(state, true));
        assertFalse(AdjRetention.adjustState(state, true));
    }

    @Test
    public void strongRawPriorityPreventsAnInconsistentRewrite() {
        ModernState state = new ModernState();
        state.mCurRawAdj = 100;
        assertFalse(AdjRetention.adjustState(state, true));
        assertEquals(950, state.mCurAdj);
        assertEquals(100, state.mCurRawAdj);
    }

    @Test
    public void absentOrRenamedStateFailsOpen() {
        assertFalse(AdjRetention.adjustState(null, true));
        assertFalse(AdjRetention.adjustState(new Object(), true));
    }
}
