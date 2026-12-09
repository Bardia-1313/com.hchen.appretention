package com.hchen.appretention.hook.system.opt;

import java.util.Arrays;
import java.util.function.Predicate;

/**
 * Precomputed layouts for observed ProcessRecord and ProcessList overloads.
 * A partial name match is never enough to interpret an argument as a reason.
 */
public final class KillLayout {
    private final Class<?>[] types;
    private final int reasonIndex;
    private final int subReasonIndex;
    private final int textIndex;
    private final int detailIndex;
    private final boolean packageKill;
    private final int uninstallIndex;

    private KillLayout(Class<?>[] types, int reason, int subReason, int text, int detail,
                       boolean packageKill, int uninstall) {
        this.types = types.clone();
        reasonIndex = reason;
        subReasonIndex = subReason;
        textIndex = text;
        detailIndex = detail;
        this.packageKill = packageKill;
        uninstallIndex = uninstall;
    }

    public static KillLayout process(Class<?>[] types) {
        if (same(types, String.class, boolean.class))
            return new KillLayout(types, -1, -1, 0, -1, false, -1);
        if (same(types, String.class, int.class, boolean.class))
            return new KillLayout(types, 1, -1, 0, -1, false, -1);
        if (same(types, String.class, int.class, int.class, boolean.class)
            || same(types, String.class, int.class, int.class, boolean.class, boolean.class))
            return new KillLayout(types, 1, 2, 0, -1, false, -1);
        if (same(types, String.class, String.class, int.class, int.class, boolean.class)
            || same(types, String.class, String.class, int.class, int.class, boolean.class, boolean.class))
            return new KillLayout(types, 2, 3, 0, 1, false, -1);
        return null;
    }

    public static KillLayout packageKill(Class<?>[] types) {
        if (types == null || types.length < 10 || types[0] != String.class
            || types[1] != int.class || types[2] != int.class || types[3] != int.class) return null;
        int end = 4;
        while (end < types.length && types[end] == boolean.class) end++;
        // Five flags on Q; later layouts append "uninstalling" as the sixth.
        if (end != 9 && end != 10) return null;
        int tail = types.length - end;
        if (tail < 1 || tail > 3 || types[types.length - 1] != String.class) return null;
        for (int i = end; i < types.length - 1; i++) if (types[i] != int.class) return null;
        return new KillLayout(types, tail >= 2 ? end : -1, tail == 3 ? end + 1 : -1,
            types.length - 1, -1, true, end == 10 ? 9 : -1);
    }

    public boolean block(Object[] args, boolean protectRecents) {
        if (!valid(args)) return false;
        if (packageKill) {
            // "doit=false" is a query, not a kill. Preserve queries, lifecycle
            // removal, non-restarting stops and persistent-system operations.
            if (!Boolean.TRUE.equals(args[6]) || !Boolean.TRUE.equals(args[5])
                || Boolean.TRUE.equals(args[7]) || Boolean.TRUE.equals(args[8])
                || (uninstallIndex >= 0 && Boolean.TRUE.equals(args[uninstallIndex]))) return false;
        }
        int reason = reasonIndex >= 0 ? (Integer) args[reasonIndex] : -1;
        int subReason = subReasonIndex >= 0 ? (Integer) args[subReasonIndex] : -1;
        String text = (String) args[textIndex];
        String detail = detailIndex >= 0 ? (String) args[detailIndex] : null;
        return RetentionRules.block(reason, subReason, text, detail, protectRecents);
    }

    /** Brand-specific, named cleanup fallback for legacy framework layouts. */
    public boolean blockNamedCleanup(Object[] args, Predicate<String> routineReason) {
        if (packageKill || !valid(args)) return false;
        int reason = reasonIndex >= 0 ? (Integer) args[reasonIndex] : -1;
        int subReason = subReasonIndex >= 0 ? (Integer) args[subReasonIndex] : -1;
        String text = (String) args[textIndex];
        String detail = detailIndex >= 0 ? (String) args[detailIndex] : null;
        return RetentionRules.allowsNamedCleanup(reason, subReason, text, detail) && routineReason.test(text);
    }

    private boolean valid(Object[] args) {
        if (args == null || args.length != types.length) return false;
        for (int i = 0; i < types.length; i++) {
            if (types[i] == int.class && !(args[i] instanceof Integer)) return false;
            if (types[i] == boolean.class && !(args[i] instanceof Boolean)) return false;
            if (types[i] == String.class && args[i] != null && !(args[i] instanceof String)) return false;
        }
        return true;
    }

    private static boolean same(Class<?>[] types, Class<?>... expected) {
        return Arrays.equals(types, expected);
    }
}
