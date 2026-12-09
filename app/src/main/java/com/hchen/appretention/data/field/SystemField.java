package com.hchen.appretention.data.field;

/**
 * Field name constants for AOSP system_server classes.
 *
 * <p>Names are kept as plain {@code String} constants so that the HookTool
 * reflection helpers can resolve them by name without hard-coding
 * {@link Class} references that would change between SDK levels.</p>
 */
public final class SystemField {
    private SystemField() {
    }

    public static final String mNextNoKillDebugMessageTime = "mNextNoKillDebugMessageTime";
    public static final String mGlobalMaxNumTasks = "mGlobalMaxNumTasks";
    public static final String mMinNumVisibleTasks = "mMinNumVisibleTasks";
    public static final String mKillBgRestrictedAndCachedIdle = "mKillBgRestrictedAndCachedIdle";
    public static final String CUR_MAX_CACHED_PROCESSES = "CUR_MAX_CACHED_PROCESSES";
    public static final String CUR_MAX_EMPTY_PROCESSES = "CUR_MAX_EMPTY_PROCESSES";
    public static final String CUR_TRIM_CACHED_PROCESSES = "CUR_TRIM_CACHED_PROCESSES";
    public static final String CUR_TRIM_EMPTY_PROCESSES = "CUR_TRIM_EMPTY_PROCESSES";
    public static final String PROACTIVE_KILLS_ENABLED = "PROACTIVE_KILLS_ENABLED";
    public static final String USE_MODERN_TRIM = "USE_MODERN_TRIM";
    public static final String MAX_PHANTOM_PROCESSES = "MAX_PHANTOM_PROCESSES";
    public static final String MAX_CACHED_PROCESSES = "MAX_CACHED_PROCESSES";
    public static final String mOomMinFree = "mOomMinFree";
    public static final String mOomAdj = "mOomAdj";
    public static final String NONE = "NONE";
    public static final String SOME = "SOME";
    public static final String FULL = "FULL";
    public static final String ANON_MORE = "ANON_MORE";
    public static final String ANON = "ANON";
    public static final String SHELL = "SHELL";
    public static final String APP = "APP";
    public static final String mUseCompaction = "mUseCompaction";
    public static final String mUseBootCompact = "mUseBootCompact";
    public static final String mState = "mState";
    public static final String mOptRecord = "mOptRecord";
    public static final String mCompactionHandler = "mCompactionHandler";
    public static final String mCachedAppOptimizerThread = "mCachedAppOptimizerThread";
    public static final String mPendingCompactionProcesses = "mPendingCompactionProcesses";
    public static final String mCustomOomMinFree = "mCustomOomMinFree";
    public static final String mMemFactorOverride = "mMemFactorOverride";
    public static final String isChangedOomMinFree = "isChangedOomMinFree";
    public static final String mContext = "mContext";
    public static final String mCachedAppOptimizer = "mCachedAppOptimizer";
    public static final String mProcessList = "mProcessList";
    public static final String mService = "mService";
    public static final String info = "info";
    public static final String processName = "processName";
    public static final String uid = "uid";
    public static final String isolated = "isolated";
    public static final String isSdkSandbox = "isSdkSandbox";
    public static final String mLruProcessServiceStart = "mLruProcessServiceStart";
    public static final String isPersistent = "isPersistent";
}
