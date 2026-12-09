package com.hchen.appretention.data.method;

/**
 * Method name constants for AOSP system_server classes.
 */
public final class SystemMethod {
    private SystemMethod() {
    }

    public static final String killProcessesWhenImperceptible = "killProcessesWhenImperceptible";
    public static final String killBackgroundProcesses = "killBackgroundProcesses";
    public static final String killAllBackgroundProcesses = "killAllBackgroundProcesses";
    public static final String killAllBackgroundProcessesExcept = "killAllBackgroundProcessesExcept";
    public static final String stopAppForUser = "stopAppForUser";
    public static final String stopAppForUserInternal = "stopAppForUserInternal";
    public static final String killPackageProcessesLSP = "killPackageProcessesLSP";
    public static final String killPackageProcessesLocked = "killPackageProcessesLocked";
    public static final String killPackageProcesses = "killPackageProcesses";
    public static final String killAllBackgroundProcessesExceptLSP = "killAllBackgroundProcessesExceptLSP";
    public static final String removeTask = "removeTask";
    public static final String removeTaskById = "removeTaskById";
    public static final String cleanUpRemovedTask = "cleanUpRemovedTask";
    public static final String killTaskProcessesIfPossible = "killTaskProcessesIfPossible";
    public static final String killProcessesForRemovedTask = "killProcessesForRemovedTask";
    public static final String freezeAppAsyncLSP = "freezeAppAsyncLSP";
    public static final String forceFreezeAppAsyncLSP = "forceFreezeAppAsyncLSP";
    public static final String freezeAppAsyncAtEarliestLSP = "freezeAppAsyncAtEarliestLSP";
    public static final String freezeAppAsyncImmediateLSP = "freezeAppAsyncImmediateLSP";
    public static final String freezeAppAsyncInternalLSP = "freezeAppAsyncInternalLSP";
    public static final String onLmkdConnect = "onLmkdConnect";
    public static final String updateOomLevels = "updateOomLevels";
    public static final String updateOomMinFree = "updateOomMinFree";
    public static final String getMemLevel = "getMemLevel";
    public static final String writeLmkd = "writeLmkd";
    public static final String updateProcessCpuStatesLocked = "updateProcessCpuStatesLocked";
    public static final String trimPhantomProcessesIfNecessary = "trimPhantomProcessesIfNecessary";
    public static final String checkExcessivePowerUsageLPr = "checkExcessivePowerUsageLPr";
    public static final String performIdleMaintenance = "performIdleMaintenance";
    public static final String updateLowMemStateLSP = "updateLowMemStateLSP";
    public static final String getMemFactor = "getMemFactor";
    public static final String isAvailable = "isAvailable";
    public static final String shouldKillExcessiveProcesses = "shouldKillExcessiveProcesses";
    public static final String updateAndTrimProcessLSP = "updateAndTrimProcessLSP";
    public static final String trimInactiveRecentTasks = "trimInactiveRecentTasks";
    public static final String isInVisibleRange = "isInVisibleRange";
    public static final String onOomAdjustChanged = "onOomAdjustChanged";
    public static final String compactApp = "compactApp";
    public static final String resolveCompactionProfile = "resolveCompactionProfile";
    public static final String applyOomAdjLSP = "applyOomAdjLSP";
    public static final String forEachLruProcessesLOSP = "forEachLruProcessesLOSP";
    public static final String removeLruProcessLocked = "removeLruProcessLocked";
    public static final String updateLruProcessLSP = "updateLruProcessLSP";
    public static final String procStateToImportance = "procStateToImportance";
    public static final String getCurProcState = "getCurProcState";
    public static final String setCurRawAdj = "setCurRawAdj";
    public static final String setCurAdj = "setCurAdj";
    public static final String updateLruProcessLocked = "updateLruProcessLocked";
    public static final String systemReady = "systemReady";
    public static final String getSetAdj = "getSetAdj";
    public static final String getCurAdj = "getCurAdj";
    public static final String getSetProcState = "getSetProcState";
    public static final String setReqCompactProfile = "setReqCompactProfile";
    public static final String setReqCompactSource = "setReqCompactSource";
    public static final String setReqCompactAction = "setReqCompactAction";
    public static final String hasPendingCompact = "hasPendingCompact";
    public static final String setHasPendingCompact = "setHasPendingCompact";
    public static final String setForceCompact = "setForceCompact";
    public static final String shouldOomAdjThrottleCompaction = "shouldOomAdjThrottleCompaction";
    public static final String interruptProcCompaction = "interruptProcCompaction";
    public static final String setAppStartingMode = "setAppStartingMode";
    public static final String shouldThrottleMiscCompaction = "shouldThrottleMiscCompaction";
    public static final String shouldTimeThrottleCompaction = "shouldTimeThrottleCompaction";
    public static final String getLastCompactTime = "getLastCompactTime";
    public static final String shouldRssThrottleCompaction = "shouldRssThrottleCompaction";
    public static final String updateUseCompaction = "updateUseCompaction";
    public static final String isAlive = "isAlive";
    public static final String start = "start";
    public static final String setProperty = "setProperty";
    public static final String getBoolean = "getBoolean";
    public static final String setThreadGroupAndCpuset = "setThreadGroupAndCpuset";
    public static final String getThreadId = "getThreadId";
    public static final String updateKillBgRestrictedCachedIdle = "updateKillBgRestrictedCachedIdle";
    public static final String updateUseModernTrim = "updateUseModernTrim";
    public static final String updateProactiveKillsEnabled = "updateProactiveKillsEnabled";
    public static final String updateMaxCachedProcesses = "updateMaxCachedProcesses";
    public static final String updateMaxPhantomProcesses = "updateMaxPhantomProcesses";
    public static final String updatePerfConfigConstants = "updatePerfConfigConstants";
    public static final String performReceive = "performReceive";
    public static final String handleAppCrashInActivityController = "handleAppCrashInActivityController";
    public static final String getLruProcessesLOSP = "getLruProcessesLOSP";
    public static final String unfreezeAppLSP = "unfreezeAppLSP";
    public static final String unfreezeAppInternalLSP = "unfreezeAppInternalLSP";
    public static final String stopAppForUserLocked = "stopAppForUserLocked";
    public static final String killAppIfBgRestrictedAndCachedIdleLocked = "killAppIfBgRestrictedAndCachedIdleLocked";
}
