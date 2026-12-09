package com.hchen.appretention.hook.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ProcessTargetTest {
    private static class LegacyProcess {
        private int curAdj = 950;
    }

    private static class State {
        private int mCurAdj = 980;
    }

    private static class ModernProcess {
        private final State mState = new State();
    }

    @Test
    public void onlyOrdinaryApplicationUidsAreEligible() {
        for (int uid : new int[]{10000, 10123, 19999, 110123, 1010123})
            assertTrue(ProcessTarget.isApplicationUid(uid));
        for (int uid : new int[]{-1, 0, 1000, 9999, 20000, 29999, 99000, 199000})
            assertFalse(ProcessTarget.isApplicationUid(uid));
    }

    @Test
    public void legacyAndModernStateLayoutsAreRead() {
        assertEquals(Integer.valueOf(950), ProcessTarget.adj(new LegacyProcess()));
        assertEquals(Integer.valueOf(980), ProcessTarget.adj(new ModernProcess()));
        assertTrue(ProcessTarget.isCached(new LegacyProcess()));
    }

    @Test
    public void unknownTargetsFailOpen() {
        assertNull(ProcessTarget.adj(null));
        assertNull(ProcessTarget.packageName(new Object()));
        assertFalse(ProcessTarget.isProtected(new Object()));
        assertFalse(ProcessTarget.isCached(new Object()));
        assertNull(ProcessTarget.taskPackage(null));
    }
}
