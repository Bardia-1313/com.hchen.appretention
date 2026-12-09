package com.hchen.appretention.hook.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class KillGateDefaultsTest {
    @Test
    public void defaultValueMatchesTheReturnType() {
        assertNull(KillGateDefaults.defaultValue(void.class));
        assertNull(KillGateDefaults.defaultValue(String.class));
        assertEquals(Boolean.FALSE, KillGateDefaults.defaultValue(boolean.class));
        assertEquals(0, KillGateDefaults.defaultValue(int.class));
        assertEquals(0L, KillGateDefaults.defaultValue(long.class));
        assertEquals((byte) 0, KillGateDefaults.defaultValue(byte.class));
    }

    @Test
    public void argumentExtractionNeverThrows() {
        assertEquals(5, KillGateDefaults.intArg(5, -1));
        assertEquals(-1, KillGateDefaults.intArg("5", -1));
        assertEquals(-1, KillGateDefaults.intArg(null, -1));
        assertEquals(7L, KillGateDefaults.longArg(7, 0L));
        assertTrue(KillGateDefaults.booleanArg(true, false));
        assertFalse(KillGateDefaults.booleanArg("true", false));
        assertEquals("a", KillGateDefaults.stringArg("a", "b"));
        assertEquals("b", KillGateDefaults.stringArg(1, "b"));
    }

    private void sample(String a, int b, boolean c, boolean d) {
    }

    @Test
    public void parameterSearchHonoursTheStartIndex() throws Exception {
        java.lang.reflect.Method method = KillGateDefaultsTest.class
            .getDeclaredMethod("sample", String.class, int.class, boolean.class, boolean.class);
        assertEquals(2, KillGateDefaults.firstBooleanParameter(method, 0));
        assertEquals(3, KillGateDefaults.firstBooleanParameter(method, 3));
        assertEquals(-1, KillGateDefaults.firstBooleanParameter(method, 4));
        assertEquals(0, KillGateDefaults.firstParameterOfType(method, CharSequence.class, 0));
    }
}
