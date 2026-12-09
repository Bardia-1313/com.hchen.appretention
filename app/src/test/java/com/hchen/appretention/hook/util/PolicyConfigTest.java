package com.hchen.appretention.hook.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PolicyConfigTest {
    private static boolean isProtected(String config, String pkg) {
        return PolicyConfig.isProtected(PolicyConfig.parse(config), pkg);
    }

    @Test
    public void missingConfigProtectsEverything() {
        assertTrue(isProtected(null, "com.example.app"));
        assertEquals(PolicyConfig.MODE_ALL, PolicyConfig.parse(null).mode);
    }

    @Test
    public void listModeProtectsOnlyIncludedPackages() {
        String config = "retention.mode=list\nretention.include=com.a, com.b;com.c\n";
        assertTrue(isProtected(config, "com.a"));
        assertTrue(isProtected(config, "com.c"));
        assertFalse(isProtected(config, "com.other"));
    }

    @Test
    public void excludeWinsOverIncludeInEveryMode() {
        String list = "retention.mode=list\nretention.include=com.a,com.b\nretention.exclude=com.b\n";
        assertTrue(isProtected(list, "com.a"));
        assertFalse(isProtected(list, "com.b"));
        String all = "retention.mode=all\nretention.exclude=com.x\n";
        assertFalse(isProtected(all, "com.x"));
        assertTrue(isProtected(all, "com.y"));
    }

    @Test
    public void parserIgnoresCommentsBlankLinesAndUnknownKeys() {
        String config = "# comment\r\n// another\r\n\r\nunknown.key=1\r\nRETENTION.MODE = Force_Stop_Only\r\n";
        PolicyConfig.Snapshot snapshot = PolicyConfig.parse(config);
        assertEquals(PolicyConfig.MODE_FORCE_STOP_ONLY, snapshot.mode);
        assertTrue(snapshot.include.isEmpty());
        assertTrue(snapshot.exclude.isEmpty());
    }

    @Test
    public void unknownModeFallsBackToAll() {
        assertEquals(PolicyConfig.MODE_ALL, PolicyConfig.parse("retention.mode=bogus").mode);
    }

    @Test
    public void unknownAndSystemPackagesAreNeverProtected() {
        assertFalse(isProtected(null, null));
        assertFalse(isProtected(null, ""));
        assertFalse(isProtected("retention.include=android", "android"));
        assertFalse(PolicyConfig.isProtected(null));
    }

    @Test
    public void exclusionRemainsEffectiveInTheLegacyModeAlias() {
        String config = "retention.mode=force_stop_only\nretention.exclude=com.example.app";
        assertFalse(isProtected(config, "com.example.app"));
        assertTrue(isProtected(config, "com.example.other"));
    }
}
