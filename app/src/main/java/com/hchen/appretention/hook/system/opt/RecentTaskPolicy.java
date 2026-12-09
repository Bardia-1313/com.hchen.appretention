package com.hchen.appretention.hook.system.opt;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Task removal is not force-stop: retain only the selected processes, not the card. */
public final class RecentTaskPolicy {
    private RecentTaskPolicy() {
    }

    public static boolean cleanupSignature(String[] types) {
        return types != null && types.length == 3 && taskType(types[0])
            && "boolean".equals(types[1]) && "boolean".equals(types[2]);
    }

    private static boolean taskType(String type) {
        return "com.android.server.wm.Task".equals(type)
            || "com.android.server.wm.TaskRecord".equals(type);
    }

    /**
     * Null means unchanged. Otherwise returns a new list, never mutating a
     * framework-owned list. Each predicate is evaluated once for each item.
     */
    public static <T> ArrayList<T> withoutProtected(List<T> source, Predicate<T> protectedProcess) {
        ArrayList<T> remaining = null;
        for (int i = 0; i < source.size(); i++) {
            T process = source.get(i);
            if (protectedProcess.test(process)) {
                if (remaining == null) remaining = new ArrayList<>(source.subList(0, i));
            } else if (remaining != null) {
                remaining.add(process);
            }
        }
        return remaining;
    }
}
