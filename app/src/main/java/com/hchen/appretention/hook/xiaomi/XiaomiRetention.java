package com.hchen.appretention.hook.xiaomi;

import com.hchen.appretention.hook.system.opt.KillLayout;
import com.hchen.appretention.hook.util.CapabilityHooks;
import com.hchen.appretention.hook.util.GateHook;
import com.hchen.appretention.hook.util.GuardedHooks;
import com.hchen.appretention.hook.util.KillGateDefaults;
import com.hchen.appretention.hook.util.PolicyConfig;
import com.hchen.appretention.hook.util.ProcessTarget;
import com.hchen.collect.HookEntrance;
import com.hchen.hooktool.utils.SystemPropTool;

/**
 * MIUI/HyperOS capabilities, without a float-based OS-version lock.
 * The killOnce int is a kill level on some ROMs, NOT reliably policy 1/7.
 * Only the verified reason slot is used; the launcher/task-removal path runs.
 */
@HookEntrance(targetPackage = "android", targetBrand = "Xiaomi",
    targetSdks = {29, 30, 31, 32, 33, 34, 35, 36, 37})
public class XiaomiRetention extends GuardedHooks {
    private static final String CLEANER = "com.android.server.am.ProcessCleanerBase";

    @Override
    public void init() {
        if (!SystemPropTool.getProp("persist.hchen.retention.force_stop_only", true)
            || !SystemPropTool.getProp("persist.hchen.retention.oem_kill_gate", true)) return;
        boolean recents = SystemPropTool.getProp("persist.hchen.retention.protect_recents", true);
        guard("Xiaomi legacy reasoned kills", () -> installLegacyReasons(recents));
        guard("Xiaomi killOnce", () -> CapabilityHooks.install(TAG, CLEANER, "killOnce", method -> {
            if (!CapabilityHooks.parameters(method, "com.android.server.am.ProcessRecord",
                "int", "java.lang.String", "boolean", "com.android.server.am.ProcessManagerService",
                "java.lang.String", "android.os.Handler", "android.content.Context")
                || !killReturnType(method.getReturnType())) return null;
            Object blocked = KillGateDefaults.defaultValue(method.getReturnType());
            return (m, self, args) -> args.length == 8 && args[2] instanceof String reason
                && blockReason(reason, recents) && ProcessTarget.isProtected(args[0])
                ? blocked : GateHook.PROCEED;
        }));
        guard("Xiaomi reasoned force-stop", () ->
            CapabilityHooks.install(TAG, CLEANER, "tryToForceStopPackage", method -> {
                if (!CapabilityHooks.parameters(method, "java.lang.String", "int", "java.lang.String")
                    || !killReturnType(method.getReturnType())) return null;
                Object blocked = KillGateDefaults.defaultValue(method.getReturnType());
                return (m, self, args) -> args.length == 3 && args[0] instanceof String pkg
                    && args[2] instanceof String reason && blockReason(reason, recents)
                    && PolicyConfig.isProtected(pkg) ? blocked : GateHook.PROCEED;
            }));
        // Never hook generic ActivityManager.forceStopPackage or Process signals.
        // PowerKeeper/SecurityCenter do not need separate blanket API hooks.
    }

    private void installLegacyReasons(boolean recents) {
        for (String name : new String[]{"kill", "killLocked"}) {
            CapabilityHooks.install(TAG, "com.android.server.am.ProcessRecord", name, method -> {
                KillLayout layout = KillLayout.process(method.getParameterTypes());
                if (layout == null || method.getReturnType() != void.class) return null;
                return (m, self, args) -> ProcessTarget.isProtected(self)
                    && layout.blockNamedCleanup(args, reason -> blockReason(reason, recents))
                    ? null : GateHook.PROCEED;
            });
        }
    }

    private static boolean killReturnType(Class<?> type) {
        return type == void.class || type == boolean.class || type == int.class || type == long.class;
    }

    static boolean blockReason(String reason, boolean protectRecents) {
        if (reason == null) return false;
        if (protectRecents && (reasonLabel(reason, "SwipeUpClean") || reasonLabel(reason, "OneKeyClean")))
            return true;
        // Known idle/age cleanup only. ForceClean, thermal, excessive power,
        // abnormal-process recovery, and unknown reasons are deliberately absent.
        return "AutoIdleKill".equals(reason) || "AutoSleepClean".equals(reason)
            || "AutoLockOffClean".equals(reason) || "AutoLockOffCleanByPriority".equals(reason);
    }

    private static boolean reasonLabel(String reason, String label) {
        // Accept only the known label, optionally followed by a numeric task ID.
        // Arbitrary "startsWith" would also match a future recovery reason.
        if (reason.equals(label)) return true;
        if (!reason.startsWith(label + ":")) return false;
        int start = label.length() + 1;
        if (start == reason.length()) return false;
        for (int i = start; i < reason.length(); i++) {
            char value = reason.charAt(i);
            if (value < '0' || value > '9') return false;
        }
        return true;
    }
}
