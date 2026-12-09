package com.hchen.appretention.hook.system.crash;
import static com.hchen.appretention.data.method.SystemMethod.handleAppCrashInActivityController;
import static com.hchen.appretention.data.path.SystemClass.AppErrors;
import android.app.ApplicationErrorReport;
import android.content.Context;
import com.hchen.appretention.data.field.SystemField;
import com.hchen.appretention.hook.util.FastReflect;
import com.hchen.appretention.hook.util.GateHook;
import com.hchen.appretention.hook.util.KillGateDefaults;
import com.hchen.appretention.log.SaveLog;
import com.hchen.collect.HookEntrance;
import com.hchen.hooktool.HCBase;
import com.hchen.hooktool.utils.SystemPropTool;
import java.lang.reflect.Method;

/**
 * Crash-event observer.
 *
 * <p>Hooks {@code AppErrors#handleAppCrashInActivityController} so that
 * every Java crash on the device is recorded in the AppRetention log
 * file for post-mortem analysis. Native crashes are filtered out —
 * they take a different code path (tombstone files) and would just
 * duplicate the diagnostic info.</p>
 */
@HookEntrance(targetPackage = "android")
public class CrashEvent extends HCBase {
    private static final String PROP_ENABLE = "persist.hchen.crash.log.enable";
    /** One crash must not be able to flood the log with an unbounded message or trace. */
    private static final int MAX_MESSAGE_CHARS = 1024;
    private static final int MAX_STACK_CHARS = 8 * 1024;

    @Override
    public void init() {
        Class<?> appError = findClass(AppErrors);
        if (appError == null) {
            logE(TAG, "No such 'com.android.server.am.AppErrors'");
            return;
        }
        Method hookError = null;
        for (Method error : appError.getDeclaredMethods()) {
            if (!handleAppCrashInActivityController.equals(error.getName())) continue;
            if (error.getReturnType().equals(boolean.class)) {
                hookError = error;
                break;
            }
        }
        if (hookError == null) {
            logE(TAG, "No such method: 'handleAppCrashInActivityController' in 'com.android.server.am.AppErrors'");
            return;
        }
        GateHook.observe(TAG, hookError, (method, self, args, result) -> logCrash(self, args));
    }

    /** Crash logging can be switched off with {@code persist.hchen.crash.log.enable=false}. */
    @Override
    protected boolean isEnabled() {
        return SystemPropTool.getProp(PROP_ENABLE, true);
    }

    private void logCrash(Object appErrors, Object[] args) {
        if (args == null) return;
        Object proc = argAt(args, 0);
        // Argument slots shift between AOSP releases (and OEM ROMs), so every
        // extraction is type-guarded. The original used
        // `(long) Optional.orElse(...)` casts which throw
        // ClassCastException the moment a ROM passes e.g. a String
        // in the long slot — killing the crash log for the rest of
        // the process. The arguments come from this call only (GateHook), so
        // two simultaneous crashes can no longer swap their details.
        if (!(argAt(args, 1) instanceof ApplicationErrorReport.CrashInfo crashInfo)) return;
        String shortMsg = SaveLog.clip(KillGateDefaults.stringArg(argAt(args, 2), null), MAX_MESSAGE_CHARS);
        String longMsg = SaveLog.clip(KillGateDefaults.stringArg(argAt(args, 3), null), MAX_MESSAGE_CHARS);
        String stackTrace = SaveLog.clip(KillGateDefaults.stringArg(argAt(args, 4), null), MAX_STACK_CHARS);
        long timeMillis = KillGateDefaults.longArg(argAt(args, 5), -1L);
        int callingPid = KillGateDefaults.intArg(argAt(args, 6), -1);
        int callingUid = KillGateDefaults.intArg(argAt(args, 7), -1);
        // Filter out native crashes — they're recorded via tombstones.
        if ("Native crash".equals(crashInfo.exceptionClassName)) return;
        // AppErrors.mContext is the SYSTEM context, so
        // context.getPackageName() always printed "android" — useless
        // for identifying the crashing app. The real package lives on
        // the ProcessRecord (arg 0): info.packageName.
        String pkg = null;
        if (proc != null && FastReflect.getField(proc, SystemField.info) instanceof android.content.pm.ApplicationInfo appInfo) {
            pkg = appInfo.packageName;
        }
        if (pkg == null && FastReflect.getField(appErrors, SystemField.mContext) instanceof Context context) {
            pkg = context.getPackageName();
        }
        logE(TAG, "Intercepted application crash event."
            + "\n[Target Package]: " + (pkg == null ? "?" : pkg)
            + "\n[Process]: " + proc
            + "\n[Timestamp]: " + timeMillis + " ms"
            + "\n[Caller PID]: " + callingPid
            + "\n[Caller UID]: " + callingUid
            + "\n[Exception]: " + crashInfo.exceptionClassName
            + "\n[Short Msg]: " + shortMsg
            + "\n[Long Msg]: " + longMsg
            + "\n[Stack Trace]: " + stackTrace);
    }

    private static Object argAt(Object[] args, int index) {
        return index < args.length ? args[index] : null;
    }
}
