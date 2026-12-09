package com.hchen.appretention.hook.util;

import static com.hchen.appretention.log.AppRetentionXposedLog.logI;
import static com.hchen.appretention.log.AppRetentionXposedLog.logW;
import static com.hchen.hooktool.core.CoreTool.findClass;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Resolves optional framework capabilities once, during hook installation.
 * Unknown signatures are not hooked. No constructor or class initializer is
 * ever replaced, and a failed overload does not prevent the others installing.
 */
public final class CapabilityHooks {
    private CapabilityHooks() {
    }

    @FunctionalInterface
    public interface Factory {
        /** Returns null when this exact method layout is not understood. */
        GateHook.Gate create(Method method);
    }

    public static int install(String tag, String className, String methodName, Factory factory) {
        int installed = 0;
        try {
            Class<?> type = findClass(className);
            if (type != null) {
                for (Method method : namedMethods(type, methodName)) {
                    try {
                        GateHook.Gate gate = factory.create(method);
                        if (gate != null && GateHook.install(tag, method, gate)) installed++;
                    } catch (Throwable t) {
                        logW(tag, "Skipped incompatible overload: " + method);
                    }
                }
            }
        } catch (Throwable t) {
            // Optional class absent on this ROM. Report the capability below.
        }
        logI(tag, className + "#" + methodName + ": installed=" + installed);
        return installed;
    }

    /** Includes inherited implementations without hooking the same signature twice. */
    static List<Method> namedMethods(Class<?> type, String name) {
        List<Method> result = new ArrayList<>();
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if (!name.equals(method.getName()) || method.isBridge() || method.isSynthetic()
                    || Modifier.isAbstract(method.getModifiers())) continue;
                boolean seen = false;
                for (Method previous : result) {
                    if (java.util.Arrays.equals(previous.getParameterTypes(), method.getParameterTypes())) {
                        seen = true;
                        break;
                    }
                }
                if (!seen) result.add(method);
            }
        }
        return result;
    }

    public static boolean parameters(Method method, String... names) {
        return parameters(method.getParameterTypes(), names);
    }

    public static boolean parameters(Class<?>[] types, String... names) {
        if (types == null || types.length != names.length) return false;
        for (int i = 0; i < types.length; i++) {
            if (types[i] == null || !types[i].getName().equals(names[i])) return false;
        }
        return true;
    }

    public static boolean supportedSdk(int sdk) {
        return sdk >= 29 && sdk <= 37;
    }

    public static boolean matchesBrand(String requested, String manufacturer, String brand) {
        String target = normalize(requested);
        if ("any".equals(target)) return true;
        if (target.isEmpty()) return false;
        String maker = normalize(manufacturer);
        String product = normalize(brand);
        if ("xiaomi".equals(target)) return xiaomiBrand(maker) || xiaomiBrand(product);
        return target.equals(maker) || target.equals(product);
    }

    private static boolean xiaomiBrand(String value) {
        return "xiaomi".equals(value) || "redmi".equals(value) || "poco".equals(value);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
