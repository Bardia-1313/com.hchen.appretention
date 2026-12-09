package com.hchen.appretention.hook.util;

import com.hchen.hooktool.HCBase;

/**
 * Base class for hook classes that install several independent hook groups.
 * {@link #guard} keeps one failing group from taking the rest of the class
 * down with it (see {@link HookGuard}).
 */
public abstract class GuardedHooks extends HCBase {
    /** Runs {@code installer}; a throw is logged and swallowed. */
    protected final void guard(String group, Runnable installer) {
        HookGuard.run(TAG, group, installer);
    }
}
