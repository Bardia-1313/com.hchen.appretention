package com.hchen.appretention;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import com.hchen.appretention.hook.EntranceMap;

import org.junit.Test;

import java.util.Arrays;
import java.util.Map;

public class HookRoutingTest {
    @Test
    public void oneAndOnlyOneCoreEntryMatchesEveryRequestedSdk() {
        Map<String, EntranceMap> registry = EntranceMap.get();
        for (int sdk = 29; sdk <= 37; sdk++) {
            int count = 0;
            for (Map.Entry<String, EntranceMap> entry : registry.entrySet()) {
                if (!entry.getKey().endsWith(".AndroidCompat")) continue;
                for (int target : entry.getValue().mTargetSdks) if (target == sdk) count++;
            }
            assertEquals(1, count);
        }
    }

    @Test
    public void xiaomiEntryHasNoHyperOsFloatVersionLock() {
        EntranceMap entry = EntranceMap.get().get("com.hchen.appretention.hook.xiaomi.XiaomiRetention");
        assertNotNull(entry);
        assertEquals("Xiaomi", entry.mTargetBrand);
        assertEquals(Float.valueOf(-1f), Float.valueOf(entry.mTargetOS));
        assertEquals("android", entry.mTargetPackage);
        assertEquals(9, entry.mTargetSdks.length);
    }

    @Test
    public void samsungAndCoreHaveTheSameSdkCoverage() {
        EntranceMap core = EntranceMap.get().get("com.hchen.appretention.hook.system.AndroidCompat");
        EntranceMap samsung = EntranceMap.get().get("com.hchen.appretention.hook.samsung.SamsungRetention");
        assertNotNull(core);
        assertNotNull(samsung);
        assertEquals(Arrays.toString(core.mTargetSdks), Arrays.toString(samsung.mTargetSdks));
    }

    @Test
    public void oldBlanketOemAndPerVersionEntriesAreGone() {
        for (String name : EntranceMap.get().keySet()) {
            assertFalse(name.endsWith(".PowerKeeper"));
            assertFalse(name.endsWith(".SecurityCenter"));
            assertFalse(name.endsWith(".HyperV2"));
            assertFalse(name.endsWith(".AndroidW"));
            assertFalse(name.endsWith(".OneUi"));
        }
    }
}
