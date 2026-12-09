package com.hchen.appretention.hook.util;

import static com.hchen.appretention.log.AppRetentionXposedLog.logE;

/**
 * Failure isolation for hook installation.
 *
 * <p>HookTool abandons a hook class at the first exception thrown from
 * {@code init()}, so one renamed or missing framework method used to disable
 * every hook installed after it. Each independent hook group goes through
 * {@link #run} instead: a failure costs only that group and is reported once
 * with its name.</p>
 */
public final class HookGuard {
    private HookGuard() {
    }

    /**
     * Runs one hook group.
     *
     * @return {@code true} when the installer finished without throwing
     */
    public static boolean run(String tag, String group, Runnable installer) {
        try {
            installer.run();
            return true;
        } catch (Throwable t) {
            logE(tag, "Hook group \"" + group + "\" failed, continuing with the remaining hooks.", t);
            return false;
        }
    }
}
