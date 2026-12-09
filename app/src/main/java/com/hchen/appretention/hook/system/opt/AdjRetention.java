package com.hchen.appretention.hook.system.opt;

import com.hchen.appretention.hook.util.CapabilityHooks;
import com.hchen.appretention.hook.util.FastReflect;
import com.hchen.appretention.hook.util.GateHook;
import com.hchen.appretention.hook.util.ProcessTarget;
import com.hchen.hooktool.utils.SystemPropTool;

import java.lang.reflect.Method;

/**
 * O(1) adjustment of genuinely cached application processes only.
 * No package scan, LRU sort, executor, additional AMS lock, or native LMKD
 * suppression. Existing foreground/service priorities can never be weakened.
 */
public final class AdjRetention {
    private AdjRetention() {
    }

    private static final String TAG = "AdjRetention";
    private static final String PROCESS = "com.android.server.am.ProcessRecord";

    public static void init() {
        if (!SystemPropTool.getProp("persist.hchen.adj.opt.enable", true)) return;
        for (String name : new String[]{"applyOomAdjLocked", "applyOomAdjLSP"}) {
            CapabilityHooks.install(TAG, "com.android.server.am.OomAdjuster", name, method -> {
                if (!supported(method)) return null;
                return (m, self, args) -> {
                    if (args.length == 0 || !ProcessTarget.isProtected(args[0])) return GateHook.PROCEED;
                    Object process = args[0];
                    String pkg = ProcessTarget.packageName(process);
                    Object nameValue = FastReflect.getField(process, "processName");
                    if (!(nameValue instanceof String processName)) return GateHook.PROCEED;
                    adjustState(ProcessTarget.state(process), pkg.equals(processName));
                    return GateHook.PROCEED;
                };
            });
        }
    }

    private static boolean supported(Method method) {
        return method.getReturnType() == boolean.class && (
            CapabilityHooks.parameters(method, PROCESS, "boolean", "long", "long")
                || CapabilityHooks.parameters(method, PROCESS, "boolean", "long", "long", "int")
                || CapabilityHooks.parameters(method, PROCESS, "boolean", "long", "long", "int", "boolean"));
    }

    static int retainedAdj(int current, boolean mainProcess) {
        if (current < 900 || current > 999) return current;
        return mainProcess ? 700 : 800;
    }

    static boolean adjustState(Object state, boolean mainProcess) {
        String adjField = FastReflect.getField(state, "mCurAdj") instanceof Integer ? "mCurAdj" : "curAdj";
        String rawField = FastReflect.getField(state, "mCurRawAdj") instanceof Integer ? "mCurRawAdj" : "curRawAdj";
        Object currentValue = FastReflect.getField(state, adjField);
        Object rawValue = FastReflect.getField(state, rawField);
        if (!(currentValue instanceof Integer current) || !(rawValue instanceof Integer raw)
            || current < 900 || current > 999 || raw < 900 || raw > 999) return false;
        int adjusted = retainedAdj(current, mainProcess);
        if (!FastReflect.setField(state, rawField, retainedAdj(raw, mainProcess))) return false;
        if (FastReflect.setField(state, adjField, adjusted)) return true;
        FastReflect.setField(state, rawField, raw);
        return false;
    }
}
