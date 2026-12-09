package com.hchen.appretention.hook.system.opt;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class KillLayoutTest {
    private static final Class<?>[] PACKAGE = {
        String.class, int.class, int.class, int.class, boolean.class, boolean.class,
        boolean.class, boolean.class, boolean.class, boolean.class, int.class, int.class, String.class
    };

    private static Object[] packageArgs() {
        return new Object[]{"com.example.app", 10123, 0, 900, false, true,
            true, false, false, false, 13, 2, "cached #2"};
    }

    @Test
    public void legacyQShapeIsRecognized() {
        KillLayout layout = KillLayout.process(new Class<?>[]{String.class, boolean.class});
        assertNotNull(layout);
        assertTrue(layout.block(new Object[]{"remove task", false}, true));
        assertFalse(layout.block(new Object[]{"force stop", true}, true));
    }

    @Test
    public void oneReasonShapeKeepsCorrectArgumentIndexes() {
        KillLayout layout = KillLayout.process(new Class<?>[]{String.class, int.class, boolean.class});
        assertNotNull(layout);
        assertTrue(layout.block(new Object[]{"cached #2", 13, false}, true));
        assertFalse(layout.block(new Object[]{"cached #2", 3, false}, true));
    }

    @Test
    public void modernShapesUseLeadingTextNotTrailingBooleans() {
        KillLayout four = KillLayout.process(new Class<?>[]{String.class, int.class, int.class, boolean.class});
        KillLayout five = KillLayout.process(new Class<?>[]{String.class, int.class, int.class, boolean.class, boolean.class});
        assertTrue(four.block(new Object[]{"remove task", 10, 22, false}, true));
        assertTrue(five.block(new Object[]{"remove task", 10, 22, false, true}, true));
        assertFalse(five.block(new Object[]{"force stop", 10, 21, false, false}, true));
    }

    @Test
    public void detailedModernShapesPreserveMemoryLimiter() {
        KillLayout five = KillLayout.process(new Class<?>[]{String.class, String.class, int.class, int.class, boolean.class});
        KillLayout six = KillLayout.process(new Class<?>[]{String.class, String.class, int.class, int.class, boolean.class, boolean.class});
        assertTrue(five.block(new Object[]{"cached #2", "cache count", 13, 2, false}, true));
        assertTrue(six.block(new Object[]{"cached #2", "cache count", 13, 2, false, true}, true));
        assertFalse(six.block(new Object[]{"cached #2", "MemoryLimiter:AnonSwap", 13, 2, false, true}, true));
    }

    @Test
    public void inventedAndAmbiguousSignaturesAreRejected() {
        assertNull(KillLayout.process(new Class<?>[]{String.class, int.class, int.class, String.class}));
        assertNull(KillLayout.process(new Class<?>[]{int.class, String.class}));
        assertNull(KillLayout.process(new Class<?>[]{String.class}));
        assertNull(KillLayout.process(null));
        assertNull(KillLayout.packageKill(new Class<?>[]{String.class, int.class, String.class}));
    }

    @Test
    public void malformedArgumentsNeverBecomeAutomaticKills() {
        KillLayout layout = KillLayout.process(new Class<?>[]{String.class, int.class, int.class, boolean.class});
        assertFalse(layout.block(null, true));
        assertFalse(layout.block(new Object[]{"cached #1"}, true));
        assertFalse(layout.block(new Object[]{"cached #1", null, 2, false}, true));
        assertFalse(layout.block(new Object[]{"cached #1", 13, 2, null}, true));
        assertFalse(layout.block(new Object[]{1, 13, 2, false}, true));
    }

    @Test
    public void packageLayoutKeepsQueryAndLifecycleFlags() {
        KillLayout layout = KillLayout.packageKill(PACKAGE);
        assertNotNull(layout);
        assertTrue(layout.block(packageArgs(), true));
        for (int index : new int[]{7, 8, 9}) {
            Object[] args = packageArgs();
            args[index] = true;
            assertFalse(layout.block(args, true));
        }
        for (int index : new int[]{5, 6}) {
            Object[] args = packageArgs();
            args[index] = false;
            assertFalse(layout.block(args, true));
        }
    }

    @Test
    public void legacyPackageFlagsAndDescriptionAreRecognized() {
        Class<?>[] types = {String.class, int.class, int.class, int.class, boolean.class,
            boolean.class, boolean.class, boolean.class, boolean.class, String.class};
        KillLayout layout = KillLayout.packageKill(types);
        assertNotNull(layout);
        assertTrue(layout.block(new Object[]{"com.example", 10123, 0, 900, false,
            true, true, false, false, "cached #2"}, true));
        assertFalse(layout.block(new Object[]{"com.example", 10123, 0, 900, false,
            false, true, false, true, "force stop"}, true));
    }

    @Test
    public void packageReasonCodesAreNotConfusedWithAppIds() {
        KillLayout layout = KillLayout.packageKill(PACKAGE);
        Object[] args = packageArgs();
        args[10] = 10;
        args[11] = 21;
        assertFalse(layout.block(args, true));
        args[11] = 22;
        assertTrue(layout.block(args, true));
        assertFalse(layout.block(args, false));
    }

    @Test
    public void layoutOwnsItsParameterSnapshot() {
        Class<?>[] types = {String.class, int.class, int.class, boolean.class};
        KillLayout layout = KillLayout.process(types);
        types[1] = String.class;
        assertTrue(layout.block(new Object[]{"cached #2", 13, 2, false}, true));
    }

    @Test
    public void namedOemCleanupDoesNotMaskRecoveryOrForceStop() {
        KillLayout layout = KillLayout.process(new Class<?>[]{String.class, int.class, int.class, boolean.class});
        assertTrue(layout.blockNamedCleanup(new Object[]{"AutoIdleKill", 13, 0, false}, "AutoIdleKill"::equals));
        assertFalse(layout.blockNamedCleanup(new Object[]{"AutoIdleKill", 3, 0, false}, s -> true));
        assertFalse(layout.blockNamedCleanup(new Object[]{"AutoIdleKill", 10, 21, false}, s -> true));
        assertFalse(layout.blockNamedCleanup(new Object[]{"AutoIdleKill", 13, 6, false}, s -> true));
        assertFalse(layout.blockNamedCleanup(new Object[]{"MemoryLimiter:AnonSwap", 13, 0, false}, s -> true));
        assertFalse(layout.blockNamedCleanup(null, s -> true));
    }

    @Test
    public void namedOemFallbackAlsoAcceptsLegacyQButNotPackageLayouts() {
        KillLayout q = KillLayout.process(new Class<?>[]{String.class, boolean.class});
        assertTrue(q.blockNamedCleanup(new Object[]{"AutoIdleKill", false}, "AutoIdleKill"::equals));
        assertFalse(q.blockNamedCleanup(new Object[]{"ANR", false}, s -> true));
        assertFalse(KillLayout.packageKill(PACKAGE).blockNamedCleanup(packageArgs(), s -> true));
    }
}
