package com.hchen.appretention.hook.util;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cached reflection for hot hook paths.
 *
 * <p>{@code applyOomAdjLSP} fires for every process on every OOM adjustment
 * pass, with the ActivityManager lock held. Resolving the same field or
 * getter by name on each call made the hooks a measurable part of that pass.
 * Here every {@link Field} / {@link Method} is resolved once per class and
 * made accessible; a member that does not exist is remembered as missing, so
 * a renamed field costs one failed lookup instead of one per call.</p>
 *
 * <p>Only what the hot paths need is supported: instance fields (inherited
 * ones included) and zero-argument instance methods. Read failures yield
 * {@code null}; writes return false without throwing.</p>
 */
public final class FastReflect {
    private FastReflect() {
    }

    /** Sentinel for a cached negative lookup. */
    private static final Object MISSING = new Object();

    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> FIELDS =
        new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> METHODS =
        new ConcurrentHashMap<>();

    /** Value of the named instance field, or {@code null} if absent or unreadable. */
    public static Object getField(Object target, String name) {
        if (target == null || name == null) return null;
        Object member = member(FIELDS, target.getClass(), name, true);
        if (!(member instanceof Field field)) return null;
        try {
            return field.get(target);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Writes an existing field only. Missing/renamed fields fail without mutation. */
    public static boolean setField(Object target, String name, Object value) {
        if (target == null || name == null) return false;
        Object member = member(FIELDS, target.getClass(), name, true);
        if (!(member instanceof Field field) || Modifier.isFinal(field.getModifiers())
            || Modifier.isStatic(field.getModifiers())) return false;
        try {
            field.set(target, value);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Result of the named zero-argument instance method, or {@code null} on any failure. */
    public static Object invoke(Object target, String name) {
        if (target == null || name == null) return null;
        Object member = member(METHODS, target.getClass(), name, false);
        if (!(member instanceof Method method)) return null;
        try {
            return method.invoke(target);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object member(ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> cache,
                                 Class<?> type, String name, boolean field) {
        ConcurrentHashMap<String, Object> perClass = cache.computeIfAbsent(type, k -> new ConcurrentHashMap<>());
        Object member = perClass.get(name);
        if (member == null) {
            Object found = field ? findField(type, name) : findMethod(type, name);
            member = found == null ? MISSING : found;
            Object raced = perClass.putIfAbsent(name, member);
            if (raced != null) member = raced;
        }
        return member == MISSING ? null : member;
    }

    private static Field findField(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                // keep walking up the hierarchy
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static Method findMethod(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                // keep walking up the hierarchy
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }
}
