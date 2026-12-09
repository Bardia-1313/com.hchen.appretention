package com.hchen.appretention.hook.samsung;

import static com.hchen.hooktool.core.CoreTool.findClass;

import com.hchen.appretention.hook.util.CapabilityHooks;
import com.hchen.appretention.hook.util.GateHook;

import java.util.HashMap;
import java.util.Map;

/** Opt-in, bounded low/medium-pressure tuning; critical recovery is never disabled. */
public final class SamsungLmkdTuning {
    private SamsungLmkdTuning() {
    }

    public static void init() {
        Class<?> type = findClass("com.android.server.am.DynamicHiddenApp$LmkdParameter");
        if (type == null || !type.isEnum()) return;
        Map<Integer, String> names = new HashMap<>();
        for (Object value : type.getEnumConstants()) {
            if (value instanceof Enum<?> entry
                && ("LMK_LOW_ADJ".equals(entry.name()) || "LMK_MEDIUM_ADJ".equals(entry.name()))) {
                names.put(entry.ordinal(), entry.name());
            }
        }
        CapabilityHooks.install("SamsungLmkdTuning", "com.android.server.am.ProcessList", "setLmkdParameter", method -> {
            if (!CapabilityHooks.parameters(method, "int", "int")
                || (method.getReturnType() != void.class && method.getReturnType() != boolean.class)) return null;
            return (m, self, args) -> {
                if (args.length == 2 && args[0] instanceof Integer ordinal && args[1] instanceof Integer current) {
                    args[1] = tunedValue(names.get(ordinal), current);
                }
                return GateHook.PROCEED;
            };
        });
    }

    static int tunedValue(String name, int current) {
        if (name == null || current < 0 || current > 1000) return current;
        return switch (name) {
            case "LMK_LOW_ADJ" -> Math.max(current, 900);
            case "LMK_MEDIUM_ADJ" -> Math.max(current, 800);
            default -> current;
        };
    }
}
