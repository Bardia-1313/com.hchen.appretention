package com.hchen.appretention.log;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;

public class SaveLogTest {
    @Test
    public void acceptsPlainLogNames() {
        assertTrue(SaveLog.isSafeFileName("AndroidV"));
        assertTrue(SaveLog.isSafeFileName("Kill_Event-2.v1"));
    }

    @Test
    public void rejectsTraversalAndSeparators() {
        assertFalse(SaveLog.isSafeFileName(null));
        assertFalse(SaveLog.isSafeFileName(""));
        assertFalse(SaveLog.isSafeFileName("."));
        assertFalse(SaveLog.isSafeFileName(".."));
        assertFalse(SaveLog.isSafeFileName("../../system/packages"));
        assertFalse(SaveLog.isSafeFileName("a/b"));
        assertFalse(SaveLog.isSafeFileName("a\\b"));
        assertFalse(SaveLog.isSafeFileName("a b"));
        assertFalse(SaveLog.isSafeFileName("a\b"));
        assertFalse(SaveLog.isSafeFileName("x".repeat(129)));
    }

    private static SaveLog.LogContentData payload(String id, String name, int lines, int lineLength) {
        SaveLog.LogContentData data = new SaveLog.LogContentData();
        data.mLogId = id;
        data.mLogFileName = name;
        data.mLogContentCache = new ArrayList<>();
        for (int i = 0; i < lines; i++) {
            data.mLogContentCache.add("x".repeat(lineLength));
        }
        return data;
    }

    @Test
    public void clipBoundsLongTextAndKeepsShortText() {
        assertNull(SaveLog.clip(null, 5));
        assertEquals("abc", SaveLog.clip("abc", 5));
        assertEquals("abcde", SaveLog.clip("abcde", 5));
        assertEquals("abcde...[truncated 3 chars]", SaveLog.clip("abcdefgh", 5));
    }

    @Test
    public void wellFormedPayloadIsValid() {
        assertTrue(payload("1234567890123", "AndroidV", 3, 40).isValid());
    }

    @Test
    public void malformedPayloadsAreRejected() {
        assertFalse(payload("1", "../evil", 1, 1).isValid());
        assertFalse(payload("1".repeat(65), "AndroidV", 1, 1).isValid());
        assertFalse(payload("1", "AndroidV", 2049, 1).isValid());
        assertFalse(payload("1", "AndroidV", 1, 32 * 1024 + 1).isValid());
        SaveLog.LogContentData noLines = payload("1", "AndroidV", 1, 1);
        noLines.mLogContentCache = null;
        assertFalse(noLines.isValid());
        SaveLog.LogContentData nullLine = payload("1", "AndroidV", 1, 1);
        nullLine.mLogContentCache.add(null);
        assertFalse(nullLine.isValid());
    }
}
