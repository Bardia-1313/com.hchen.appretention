package com.hchen.appretention.hook.samsung;

import com.hchen.appretention.hook.util.CapabilityHooks;
import com.hchen.appretention.hook.util.GateHook;
import com.hchen.appretention.hook.util.GuardedHooks;
import com.hchen.appretention.hook.util.ProcessTarget;
import com.hchen.collect.HookEntrance;
import com.hchen.hooktool.utils.SystemPropTool;

/**
 * Optional One UI capabilities on top of the shared AOSP retention layer.
 * ROM-specific methods missing from a build are reported, never guessed.
 */
@HookEntrance(targetPackage = "android", targetBrand = "samsung",
    targetSdks = {29, 30, 31, 32, 33, 34, 35, 36, 37})
public class SamsungRetention extends GuardedHooks {
    private static final String PROCESS = "com.android.server.am.ProcessRecord";

    @Override
    public void init() {
        if (SystemPropTool.getProp("persist.hchen.retention.force_stop_only", true)) {
            guard("Samsung cached protection", () ->
                CapabilityHooks.install(TAG, "com.android.server.am.BGProtectManager", "IsProtected", method -> {
                    if (method.getReturnType() != boolean.class
                        || !CapabilityHooks.parameters(method, PROCESS)) return null;
                    return (m, self, args) -> eligible(args) ? Boolean.TRUE : GateHook.PROCEED;
                }));
            installCachedCleanup("activeLaunchKillCheck", PROCESS);
            installCachedCleanup("killTimeOverEmptyProcess", PROCESS, "int", "long");
        }
        if (SystemPropTool.getProp("persist.hchen.oneui.lmkd.tune", false))
            guard("optional Samsung LMKD tuning", SamsungLmkdTuning::init);
        // Chimera construction, MARs/Freecess state, NAND swap, thermal/CPU
        // recovery and critical LMKD thresholds all keep their native behavior.
    }

    private void installCachedCleanup(String name, String... parameters) {
        guard(name, () -> CapabilityHooks.install(TAG, "com.android.server.am.DynamicHiddenApp", name, method -> {
            if (method.getReturnType() != void.class || !CapabilityHooks.parameters(method, parameters)) return null;
            return (m, self, args) -> eligible(args) ? null : GateHook.PROCEED;
        }));
    }

    private static boolean eligible(Object[] args) {
        return args.length > 0 && ProcessTarget.isProtected(args[0]) && ProcessTarget.isCached(args[0]);
    }
}
