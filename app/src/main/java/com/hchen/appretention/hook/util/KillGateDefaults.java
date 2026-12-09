package com.hchen.appretention.hook.util;

import java.lang.reflect.Method;

/**
 * Shared helpers used by the various "kill gate" hook implementations.
 *
 * <p>Shared primitive return defaults and defensive argument readers for
 * framework hooks and crash diagnostics. Callers must validate a complete
 * method signature before interpreting an argument position.</p>
 */
public final class KillGateDefaults {
    private KillGateDefaults() {
    }

    /**
     * Returns the JVM default value for the given primitive wrapper, or
     * {@code null} for reference / {@code void} types. Used to short-circuit
     * a hooked method via {@code setResult(...)}.
     */
    public static Object defaultValue(Class<?> type) {
        if (type == void.class) return null;
        if (type == boolean.class) return false;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0F;
        if (type == double.class) return 0D;
        if (type == char.class) return (char) 0;
        return null;
    }

    /** Defensive int extraction — returns {@code fallback} on null / wrong type. */
    public static int intArg(Object arg, int fallback) {
        return arg instanceof Integer ? (Integer) arg : fallback;
    }

    /**
     * Defensive long extraction — accepts any {@link Number} so a boxed
     * {@code Integer}/{@code Short} in a shifted argument slot does not
     * throw a {@code ClassCastException} inside a hook callback.
     */
    public static long longArg(Object arg, long fallback) {
        return arg instanceof Number ? ((Number) arg).longValue() : fallback;
    }

    /** Defensive String extraction — returns {@code fallback} on wrong type. */
    public static String stringArg(Object arg, String fallback) {
        return arg instanceof String ? (String) arg : fallback;
    }

    /** Defensive boolean extraction — returns {@code fallback} on null / wrong type. */
    public static boolean booleanArg(Object arg, boolean fallback) {
        return arg instanceof Boolean ? (Boolean) arg : fallback;
    }

    /**
     * Returns the index of the first parameter of {@code method} whose type
     * is {@code target} or a subclass, starting at {@code start}. {@code -1}
     * if none found.
     */
    public static int firstParameterOfType(Method method, Class<?> target, int start) {
        Class<?>[] types = method.getParameterTypes();
        for (int i = Math.max(0, start); i < types.length; i++) {
            if (target.isAssignableFrom(types[i])) return i;
        }
        return -1;
    }

    /** Index of the first {@code boolean} parameter at or after {@code start}. */
    public static int firstBooleanParameter(Method method, int start) {
        Class<?>[] types = method.getParameterTypes();
        for (int i = Math.max(0, start); i < types.length; i++) {
            if (types[i] == boolean.class) return i;
        }
        return -1;
    }
}
