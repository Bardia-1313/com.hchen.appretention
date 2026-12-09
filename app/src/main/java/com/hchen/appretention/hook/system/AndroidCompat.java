package com.hchen.appretention.hook.system;

import com.hchen.appretention.hook.system.opt.AdjRetention;
import com.hchen.appretention.hook.system.opt.OomLevelsOpt;
import com.hchen.appretention.hook.system.opt.RetentionHooks;
import com.hchen.appretention.hook.util.GuardedHooks;
import com.hchen.collect.HookEntrance;
import com.hchen.hooktool.utils.SystemPropTool;

/**
 * Android 10-17 routing, not a certification of every OEM build.
 * Each capability is independently validated against the running framework.
 */
@HookEntrance(targetPackage = "android", targetSdks = {29, 30, 31, 32, 33, 34, 35, 36, 37})
public class AndroidCompat extends GuardedHooks {
    @Override
    public void init() {
        guard("retention", RetentionHooks::init);
        guard("cached-process priority", AdjRetention::init);
        // Modern lmkd uses PSI, not just minfree. Legacy table tuning is opt-in.
        if (SystemPropTool.getProp("persist.hchen.oom.tune.enable", false))
            guard("legacy minfree tuning", OomLevelsOpt::init);
        // Keep platform compaction, RSS throttles, memory reporting, CPU abuse
        // checks, thermal control and emergency memory recovery intact.
    }
}
