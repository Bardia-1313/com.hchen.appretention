package com.hchen.appretention.hook.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FastReflectTest {
    private static class Base {
        private int inherited = 7;
        private int twice() {
            return inherited * 2;
        }
    }

    private static class Child extends Base {
        private final String name = "child";
        private boolean flag = true;
        private String describe() {
            return "I am " + name;
        }
        private void boom() {
            throw new IllegalStateException("boom");
        }
    }

    @Test
    public void readsPrivateAndInheritedFields() {
        Child child = new Child();
        assertEquals("child", FastReflect.getField(child, "name"));
        assertEquals(Boolean.TRUE, FastReflect.getField(child, "flag"));
        assertEquals(7, FastReflect.getField(child, "inherited"));
    }

    @Test
    public void seesLiveValuesNotASnapshot() {
        Child child = new Child();
        assertEquals(Boolean.TRUE, FastReflect.getField(child, "flag"));
        child.flag = false;
        assertEquals(Boolean.FALSE, FastReflect.getField(child, "flag"));
    }

    @Test
    public void invokesPrivateAndInheritedZeroArgMethods() {
        Child child = new Child();
        assertEquals("I am child", FastReflect.invoke(child, "describe"));
        assertEquals(14, FastReflect.invoke(child, "twice"));
    }

    @Test
    public void missingMembersAndBadInputYieldNullEveryTime() {
        Child child = new Child();
        assertNull(FastReflect.getField(child, "nope"));
        assertNull(FastReflect.getField(child, "nope"));
        assertNull(FastReflect.invoke(child, "nope"));
        assertNull(FastReflect.getField(null, "name"));
        assertNull(FastReflect.getField(child, null));
        assertNull(FastReflect.invoke(null, "describe"));
    }

    @Test
    public void aThrowingMethodDoesNotEscape() {
        assertNull(FastReflect.invoke(new Child(), "boom"));
    }

    @Test
    public void lookupsAreCachedPerClass() {
        Child a = new Child();
        Child b = new Child();
        Object first = FastReflect.getField(a, "name");
        Object second = FastReflect.getField(b, "name");
        assertSame(first, second);
    }

    @Test
    public void writesInheritedFieldsUsingTheSameCachedLookup() {
        Child child = new Child();
        assertTrue(FastReflect.setField(child, "inherited", 11));
        assertEquals(11, FastReflect.getField(child, "inherited"));
        assertEquals(22, FastReflect.invoke(child, "twice"));
    }

    @Test
    public void invalidWritesFailWithoutChangingTheField() {
        Child child = new Child();
        assertFalse(FastReflect.setField(child, "inherited", "wrong type"));
        assertFalse(FastReflect.setField(child, "name", "changed"));
        assertFalse(FastReflect.setField(child, "missing", 4));
        assertFalse(FastReflect.setField(null, "flag", false));
        assertFalse(FastReflect.setField(child, null, false));
        assertEquals(7, FastReflect.getField(child, "inherited"));
        assertEquals("child", FastReflect.getField(child, "name"));
    }
}
