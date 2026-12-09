package com.hchen.appretention.hook.util;

import static com.hchen.appretention.log.AppRetentionXposedLog.logW;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Race-free "kill gate" hooking.
 *
 * <p>HookTool's {@code IHook} keeps the current call in a plain field of the
 * hook object, and that single object is shared by every thread that enters
 * the hooked method. Two concurrent calls could therefore swap each other's
 * arguments between {@code getArg()} and {@code setResult()}: a gate could
 * judge one caller's package and block another's call. {@link Gate} receives
 * the arguments of exactly one call as parameters, so nothing is shared.</p>
 *
 * <p>A gate that throws fails open: the original method runs, exactly like
 * HookTool's own error handling, so a bug here can never wedge the framework.</p>
 */
public final class GateHook {
    private GateHook() {
    }

    /** Verdict meaning "run the original method unchanged". */
    public static final Object PROCEED = new Object();

    @FunctionalInterface
    public interface Gate {
        /**
         * @param method hooked method
         * @param self   receiver, {@code null} for static methods
         * @param args   live argument array of this call; may be edited in place
         * @return {@link #PROCEED}, or the value the caller receives instead of
         * running the original ({@code null} for void)
         */
        Object decide(Method method, Object self, Object[] args) throws Throwable;
    }

    /** Hooks {@code method}; returns {@code false} if the hook could not be installed. */
    public static boolean install(String tag, Method method, Gate gate) {
        try {
            AtomicBoolean warned = new AtomicBoolean();
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object verdict = gate.decide(method, param.thisObject, param.args);
                        if (verdict != PROCEED) param.setResult(verdict);
                    } catch (Throwable t) {
                        if (warned.compareAndSet(false, true))
                            logW(tag, "Gate for " + method.getName() + " failed open: " + t);
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            logW(tag, "Unable to hook " + method + ": " + t);
            return false;
        }
    }

    @FunctionalInterface
    public interface Observer {
        /**
         * @param result value the call returned ({@code null} for void, or when it threw)
         */
        void observe(Method method, Object self, Object[] args, Object result) throws Throwable;
    }

    /**
     * Observes completed calls of {@code method} without ever changing them.
     * Like {@link #install}, the observer only sees the arguments of its own call.
     */
    public static boolean observe(String tag, Method method, Observer observer) {
        try {
            AtomicBoolean warned = new AtomicBoolean();
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    try {
                        observer.observe(method, param.thisObject, param.args, param.getResult());
                    } catch (Throwable t) {
                        if (warned.compareAndSet(false, true))
                            logW(tag, "Observer for " + method.getName() + " failed: " + t);
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            logW(tag, "Unable to hook " + method + ": " + t);
            return false;
        }
    }
}
