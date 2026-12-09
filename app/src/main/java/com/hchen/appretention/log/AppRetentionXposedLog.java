package com.hchen.appretention.log;
import com.hchen.hooktool.HCData;
import com.hchen.hooktool.HCInit;
import com.hchen.hooktool.log.LogExpand;
import de.robv.android.xposed.XposedBridge;

/**
 * Thin logging façade over {@link XposedBridge#log}. Each level method
 * also persists the line through {@link SaveLog#saveLogContent} so logs
 * survive process crashes and can be retrieved for debugging.
 *
 * <p>Implementation note: previously every level had four overloaded
 * overloads duplicating the same tag/format/build logic. They now all
 * funnel into {@link #emit} which keeps the code path identical while
 * halving the surface area.</p>
 */
public final class AppRetentionXposedLog {
    private AppRetentionXposedLog() {
    }

    public static final int LEVEL_E = HCInit.LOG_E;
    public static final int LEVEL_W = HCInit.LOG_W;
    public static final int LEVEL_I = HCInit.LOG_I;
    public static final int LEVEL_D = HCInit.LOG_D;

    // ---- E -----------------------------------------------------------------
    public static void logE(String tag, String log) {
        emit(LEVEL_E, tag, log, null, true);
    }

    public static void logE(String tag, Throwable e) {
        emit(LEVEL_E, tag, null, e, true);
    }

    public static void logE(String tag, String log, String stackTrace) {
        emit(LEVEL_E, tag, log, null, stackTrace, true);
    }

    public static void logE(String tag, String log, Throwable e) {
        emit(LEVEL_E, tag, log, e, true);
    }

    public static void logENoSave(String tag, String log) {
        emit(LEVEL_E, tag, log, null, false);
    }

    public static void logENoSave(String tag, Throwable e) {
        emit(LEVEL_E, tag, null, e, false);
    }

    public static void logENoSave(String tag, String log, Throwable e) {
        emit(LEVEL_E, tag, log, e, false);
    }

    // ---- W -----------------------------------------------------------------
    public static void logW(String tag, String log) {
        emit(LEVEL_W, tag, log, null, true);
    }

    public static void logW(String tag, Throwable e) {
        emit(LEVEL_W, tag, null, e, true);
    }

    public static void logW(String tag, String log, String stackTrace) {
        emit(LEVEL_W, tag, log, null, stackTrace, true);
    }

    public static void logW(String tag, String log, Throwable e) {
        emit(LEVEL_W, tag, log, e, true);
    }

    // ---- I -----------------------------------------------------------------
    public static void logI(String log) {
        emit(LEVEL_I, "Any", log, null, true);
    }

    public static void logI(String tag, String log) {
        emit(LEVEL_I, tag, log, null, true);
    }

    public static void logI(String tag, String log, String stackTrace) {
        emit(LEVEL_I, tag, log, null, stackTrace, true);
    }

    public static void logI(String tag, String log, Throwable e) {
        emit(LEVEL_I, tag, log, e, true);
    }

    public static void logINoSave(String tag, String log) {
        emit(LEVEL_I, tag, log, null, false);
    }

    // ---- D -----------------------------------------------------------------
    public static void logD(String tag, String log) {
        emit(LEVEL_D, tag, log, null, true);
    }

    public static void logD(String tag, Throwable e) {
        emit(LEVEL_D, tag, null, e, true);
    }

    public static void logD(String tag, String log, String stackTrace) {
        emit(LEVEL_D, tag, log, null, stackTrace, true);
    }

    public static void logD(String tag, String log, Throwable e) {
        emit(LEVEL_D, tag, log, e, true);
    }

    // ---- Core ---------------------------------------------------------------

    /**
     * All levels funnel through this method to avoid the four-fold
     * overload explosion of the original implementation.
     */
    private static void emit(int level, String tag, String log, Throwable e, boolean save) {
        if (HCData.getLogLevel() < level) return;
        String tagPrefix = getXposedTag() + "[" + HCData.getTargetPackageName() + "][" + tag + "]["
            + levelChar(level) + "]: ";
        String message = log == null ? LogExpand.printStackTrace(e) : log;
        String full = tagPrefix + message;
        String stack = e == null ? null : LogExpand.printStackTrace(e);
        String persisted = stack == null ? full : full + "\n[Stack Info]: " + stack;
        XposedBridge.log(persisted);
        if (save) {
            SaveLog.saveLogContent(tag, persisted);
        }
    }

    /**
     * Overload for callers that already have a pre-formatted stack trace
     * (e.g. from a remote crash event). Keeps the same persistence policy.
     */
    private static void emit(int level, String tag, String log, Throwable ignored,
                             String stackTrace, boolean save) {
        if (HCData.getLogLevel() < level) return;
        String tagPrefix = getXposedTag() + "[" + HCData.getTargetPackageName() + "][" + tag + "]["
            + levelChar(level) + "]: ";
        String full = tagPrefix + (log == null ? "" : log)
            + (stackTrace == null ? "" : "\n[Stack Info]: " + stackTrace);
        XposedBridge.log(full);
        if (save) {
            SaveLog.saveLogContent(tag, full);
        }
    }

    private static String getXposedTag() {
        return "[" + HCData.getTag() + "]";
    }

    private static String levelChar(int level) {
        if (level == LEVEL_E) return "E";
        if (level == LEVEL_W) return "W";
        if (level == LEVEL_I) return "I";
        if (level == LEVEL_D) return "D";
        return "?";
    }
}
