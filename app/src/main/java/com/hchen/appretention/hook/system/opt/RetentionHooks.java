package com.hchen.appretention.hook.system.opt;

import static com.hchen.appretention.log.AppRetentionXposedLog.logW;

import com.hchen.appretention.hook.util.CapabilityHooks;
import com.hchen.appretention.hook.util.GateHook;
import com.hchen.appretention.hook.util.KillGateDefaults;
import com.hchen.appretention.hook.util.PolicyConfig;
import com.hchen.appretention.hook.util.ProcessTarget;
import com.hchen.hooktool.utils.SystemPropTool;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Capability-based AOSP retention, shared by Android 10 through 17. */
public final class RetentionHooks {
    private RetentionHooks() {
    }

    private static final String TAG = "RetentionHooks";
    private static final String PROCESS = "com.android.server.am.ProcessRecord";
    private static final String PROCESS_LIST = "com.android.server.am.ProcessList";

    public static void init() {
        if (!SystemPropTool.getProp("persist.hchen.retention.force_stop_only", true)) return;
        boolean recents = SystemPropTool.getProp("persist.hchen.retention.protect_recents", true);
        int processHooks = 0;
        for (String name : new String[]{"kill", "killLocked"}) {
            processHooks += CapabilityHooks.install(TAG, PROCESS, name, method -> {
                KillLayout layout = KillLayout.process(method.getParameterTypes());
                if (layout == null || method.getReturnType() != void.class) return null;
                return (m, self, args) -> ProcessTarget.isProtected(self) && layout.block(args, recents)
                    ? null : GateHook.PROCEED;
            });
        }
        if (processHooks == 0) logW(TAG, "No known ProcessRecord kill capability; retention is partial.");

        for (String name : new String[]{"killPackageProcessesLocked", "killPackageProcessesLSP", "killPackageProcesses"}) {
            CapabilityHooks.install(TAG, PROCESS_LIST, name, method -> {
                KillLayout layout = KillLayout.packageKill(method.getParameterTypes());
                Class<?> result = method.getReturnType();
                if (layout == null || (result != void.class && result != boolean.class)) return null;
                Object blocked = KillGateDefaults.defaultValue(result);
                return (m, self, args) -> {
                    if (args.length < 2 || !(args[0] instanceof String pkg)
                        || !(args[1] instanceof Integer appId) || appId < 10000 || appId > 19999
                        || !PolicyConfig.isProtected(pkg)) return GateHook.PROCEED;
                    return layout.block(args, recents) ? blocked : GateHook.PROCEED;
                };
            });
        }
        if (recents) installRecents();
        if (SystemPropTool.getProp("persist.hchen.retention.disable_freezer", true)) installFreezer();
    }

    private static void installRecents() {
        for (String owner : new String[]{
            "com.android.server.wm.ActivityStackSupervisor",
            "com.android.server.wm.ActivityTaskSupervisor"
        }) {
            for (String name : new String[]{"cleanUpRemovedTaskLocked", "cleanUpRemovedTask"}) {
                CapabilityHooks.install(TAG, owner, name, method -> {
                    String[] types = Arrays.stream(method.getParameterTypes())
                        .map(Class::getName).toArray(String[]::new);
                    if (method.getReturnType() != void.class || !RecentTaskPolicy.cleanupSignature(types)) return null;
                    return (m, self, args) -> {
                        if (args.length == 3 && Boolean.TRUE.equals(args[1]) && Boolean.TRUE.equals(args[2])
                            && PolicyConfig.isProtected(ProcessTarget.taskPackage(args[0]))) {
                            // This is specifically killProcess, not removeFromRecents.
                            // Let service cleanup (including stopWithTask) still run.
                            args[1] = Boolean.FALSE;
                        }
                        return GateHook.PROCEED;
                    };
                });
            }
        }
        CapabilityHooks.install(TAG, "com.android.server.am.ActivityManagerService$LocalService",
            "killProcessesForRemovedTask", method -> {
                Class<?>[] types = method.getParameterTypes();
                if (method.getReturnType() != void.class || types.length != 1
                    || (types[0] != ArrayList.class && types[0] != List.class)) return null;
                return (m, self, args) -> {
                    if (args.length == 1 && args[0] instanceof List<?> selected) {
                        ArrayList<?> remaining = RecentTaskPolicy.withoutProtected(selected, ProcessTarget::isProtected);
                        if (remaining != null) args[0] = remaining;
                    }
                    return GateHook.PROCEED;
                };
            });
    }

    private static void installFreezer() {
        for (String name : new String[]{"freezeAppAsyncLSP", "freezeAppAsyncAtEarliestLSP"}) {
            CapabilityHooks.install(TAG, "com.android.server.am.CachedAppOptimizer", name, method -> {
                if (method.getReturnType() != void.class
                    || (!CapabilityHooks.parameters(method, PROCESS)
                        && !CapabilityHooks.parameters(method, PROCESS, "long"))) return null;
                return (m, self, args) -> args.length > 0 && ProcessTarget.isProtected(args[0])
                    ? null : GateHook.PROCEED;
            });
        }
        // Never hook unfreeze, forced freeze, or freezer-error recovery.
    }
}
