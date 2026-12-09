package com.hchen.appretention.hook.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CapabilityHooksTest {
    private static class Base {
        public void operation(int value) {
        }
        public void operation(String value) {
        }
    }

    private static class Child extends Base {
        @Override
        public void operation(int value) {
        }
        public void operation(long value) {
        }
    }

    @Test
    public void routesEveryRequestedApiButNotUnknownFutureVersions() {
        for (int sdk = 29; sdk <= 37; sdk++) assertTrue(CapabilityHooks.supportedSdk(sdk));
        assertFalse(CapabilityHooks.supportedSdk(28));
        assertFalse(CapabilityHooks.supportedSdk(38));
        assertFalse(CapabilityHooks.supportedSdk(-1));
    }

    @Test
    public void fullSignatureMatchesIncludePrimitiveTypesAndOrder() {
        assertTrue(CapabilityHooks.parameters(new Class<?>[]{String.class, int.class}, "java.lang.String", "int"));
        assertFalse(CapabilityHooks.parameters(new Class<?>[]{String.class, Integer.class}, "java.lang.String", "int"));
        assertFalse(CapabilityHooks.parameters(new Class<?>[]{int.class, String.class}, "java.lang.String", "int"));
        assertFalse(CapabilityHooks.parameters((Class<?>[]) null, "int"));
    }

    @Test
    public void inheritedOverloadsAreDeduplicated() {
        assertEquals(3, CapabilityHooks.namedMethods(Child.class, "operation").size());
        assertEquals(0, CapabilityHooks.namedMethods(Child.class, "missing").size());
    }

    @Test
    public void methodMatchingDoesNotUsePrefixOrSubstring() throws Exception {
        assertTrue(CapabilityHooks.parameters(Child.class.getDeclaredMethod("operation", long.class), "long"));
        assertFalse(CapabilityHooks.parameters(Child.class.getDeclaredMethod("operation", long.class), "int"));
        assertEquals(0, CapabilityHooks.namedMethods(Child.class, "oper").size());
    }

    @Test
    public void xiaomiFamilyIncludesRedmiAndPocoWithoutRomVersionParsing() {
        assertTrue(CapabilityHooks.matchesBrand("Xiaomi", "Xiaomi", "Redmi"));
        assertTrue(CapabilityHooks.matchesBrand("Xiaomi", "unknown", "POCO"));
        assertTrue(CapabilityHooks.matchesBrand("Xiaomi", " xIaOmI ", null));
        assertFalse(CapabilityHooks.matchesBrand("Xiaomi", "Samsung", "samsung"));
    }

    @Test
    public void samsungAndUnknownBrandMatchingStayStrict() {
        assertTrue(CapabilityHooks.matchesBrand("samsung", "SAMSUNG", "unknown"));
        assertTrue(CapabilityHooks.matchesBrand("Any", null, null));
        assertFalse(CapabilityHooks.matchesBrand("samsung", null, null));
        assertFalse(CapabilityHooks.matchesBrand("samsung", "not-samsung", "Xiaomi"));
        assertFalse(CapabilityHooks.matchesBrand(null, "samsung", "samsung"));
    }
}
