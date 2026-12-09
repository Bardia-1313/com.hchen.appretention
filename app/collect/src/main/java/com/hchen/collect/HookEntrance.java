package com.hchen.collect;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Compile-time marker for hook entry-point classes. The
 * {@link HookProcessor} scans for this annotation and generates the
 * {@code com.hchen.appretention.hook.EntranceMap} registry from it.
 *
 * <p>Default values are chosen so the common case (a hook for any ROM,
 * all SDK levels) requires only {@link #targetPackage()}.</p>
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface HookEntrance {
    /** ROM / brand filter — e.g. {@code "Xiaomi"}, {@code "samsung"}, or {@code "Any"}. */
    String targetBrand() default "Any";

    /** Required package name the hook targets (e.g. {@code "android"}). */
    String targetPackage();

    /** Android SDK levels this hook applies to. Default {@code 0} means "any". */
    int[] targetSdks() default 0;

    /**
     * ROM-specific OS version filter. For HyperOS the value is the
     * HyperOS major (1.0, 2.0). For MIUI it is the major (13.0, 14.0).
     * Default {@code -1f} means "any".
     */
    float targetOS() default -1f;

    /** Whether {@link #targetOS()} should be interpreted as a HyperOS version. */
    boolean isHyperOS() default false;

    /** If {@code true}, the OS-version check matches {@code <= targetOS}. */
    boolean downward() default false;

    /** If {@code true}, the OS-version check matches {@code >= targetOS}. */
    boolean upward() default false;
}
