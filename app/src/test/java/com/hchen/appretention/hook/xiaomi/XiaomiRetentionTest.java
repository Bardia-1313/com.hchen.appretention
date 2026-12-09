package com.hchen.appretention.hook.xiaomi;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class XiaomiRetentionTest {
    @Test
    public void recentsAndClearAllUseReasonNotAnAssumedPolicyInteger() {
        assertTrue(XiaomiRetention.blockReason("SwipeUpClean", true));
        assertTrue(XiaomiRetention.blockReason("OneKeyClean", true));
        assertTrue(XiaomiRetention.blockReason("SwipeUpClean:104", true));
    }

    @Test
    public void recentsSwitchIsRespected() {
        assertFalse(XiaomiRetention.blockReason("SwipeUpClean", false));
        assertFalse(XiaomiRetention.blockReason("OneKeyClean", false));
    }

    @Test
    public void ordinaryIdleCleanupRemainsProtected() {
        for (String reason : new String[]{"AutoIdleKill", "AutoSleepClean",
            "AutoLockOffClean", "AutoLockOffCleanByPriority"}) {
            assertTrue(XiaomiRetention.blockReason(reason, false));
        }
    }

    @Test
    public void manualStopThermalCriticalAndUnknownReasonsProceed() {
        for (String reason : new String[]{"ForceClean", "force stop", "AutoThermalKill",
            "AutoThermalKillAll1", "AutoPowerKill", "AutoSystemAbnormalClean",
            "lowMemory", "crash", "anr", "MemoryLimiter:AnonSwap", "Unknown", null}) {
            assertFalse(XiaomiRetention.blockReason(reason, true));
        }
    }

    @Test
    public void prefixCollisionCannotTurnARecoveryIntoARecentsKill() {
        assertFalse(XiaomiRetention.blockReason("SwipeUpCleanRecovery", true));
        assertFalse(XiaomiRetention.blockReason("SwipeUpClean:thermal", true));
        assertFalse(XiaomiRetention.blockReason("OneKeyClean:", true));
        assertFalse(XiaomiRetention.blockReason("OneKeyClean:3 force stop", true));
    }
}
