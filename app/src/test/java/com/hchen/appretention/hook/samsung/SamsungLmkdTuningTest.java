package com.hchen.appretention.hook.samsung;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SamsungLmkdTuningTest {
    @Test
    public void lowAndMediumTuningStaysBounded() {
        assertEquals(900, SamsungLmkdTuning.tunedValue("LMK_LOW_ADJ", 600));
        assertEquals(800, SamsungLmkdTuning.tunedValue("LMK_MEDIUM_ADJ", 700));
        assertEquals(950, SamsungLmkdTuning.tunedValue("LMK_LOW_ADJ", 950));
    }

    @Test
    public void criticalAndNativeControlsAreNeverChanged() {
        for (String name : new String[]{"LMK_CRITICAL_ADJ", "LMK_ENABLE_USERSPACE_LMK",
            "LMK_PSI_CRITICAL_TH", "LMK_CRITICAL_UPGRADE", "unknown", null}) {
            assertEquals(250, SamsungLmkdTuning.tunedValue(name, 250));
        }
    }

    @Test
    public void unrecognizedValuesPassThrough() {
        assertEquals(-1000, SamsungLmkdTuning.tunedValue("LMK_LOW_ADJ", -1000));
        assertEquals(1001, SamsungLmkdTuning.tunedValue("LMK_MEDIUM_ADJ", 1001));
    }
}
