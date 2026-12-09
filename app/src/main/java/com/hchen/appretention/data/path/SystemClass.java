package com.hchen.appretention.data.path;

/**
 * Fully-qualified class name constants for AOSP system_server classes.
 *
 * <p>Centralising these literals prevents {@code findClass("com.android...")}
 * typos and makes sweeping renames (e.g. when AOSP moves a class between
 * packages) a one-line change.</p>
 */
public final class SystemClass {
    private SystemClass() {
    }

    public static final String ProcessList = "com.android.server.am.ProcessList";
    public static final String ProcessList$ImperceptibleKillRunner = "com.android.server.am.ProcessList$ImperceptibleKillRunner";
    public static final String PhantomProcessList = "com.android.server.am.PhantomProcessList";
    public static final String ProcessCpuTracker = "com.android.internal.os.ProcessCpuTracker";
    public static final String ActivityManagerService = "com.android.server.am.ActivityManagerService";
    public static final String ActivityTaskSupervisor = "com.android.server.wm.ActivityTaskSupervisor";
    public static final String ActivityTaskManagerService = "com.android.server.wm.ActivityTaskManagerService";
    public static final String ActivityManagerService$LocalService = "com.android.server.am.ActivityManagerService$LocalService";
    public static final String TimingsTraceAndSlog = "com.android.server.utils.TimingsTraceAndSlog";
    public static final String DeviceConfig = "android.provider.DeviceConfig";
    public static final String ProcessRecord = "com.android.server.am.ProcessRecord";
    public static final String LowMemDetector = "com.android.server.am.LowMemDetector";
    public static final String AppProfiler = "com.android.server.am.AppProfiler";
    public static final String OomAdjuster = "com.android.server.am.OomAdjuster";
    public static final String ActivityManager$RunningAppProcessInfo = "android.app.ActivityManager$RunningAppProcessInfo";
    public static final String ActiveUids = "com.android.server.am.ActiveUids";
    public static final String Injector = "com.android.server.am.OomAdjuster.Injector";
    public static final String PlatformCompat = "com.android.server.compat.PlatformCompat";
    public static final String RecentTasks = "com.android.server.wm.RecentTasks";
    public static final String Task = "com.android.server.wm.Task";
    public static final String CachedAppOptimizer = "com.android.server.am.CachedAppOptimizer";
    public static final String CachedAppOptimizer$MemCompactionHandler = "com.android.server.am.CachedAppOptimizer$MemCompactionHandler";
    public static final String Process = "android.os.Process";
    public static final String CachedAppOptimizer$DefaultProcessDependencies = "com.android.server.am.CachedAppOptimizer$DefaultProcessDependencies";
    public static final String CachedAppOptimizer$PropertyChangedCallbackForTest = "com.android.server.am.CachedAppOptimizer$PropertyChangedCallbackForTest";
    public static final String CachedAppOptimizer$ProcessDependencies = "com.android.server.am.CachedAppOptimizer$ProcessDependencies";
    public static final String CachedAppOptimizer$CompactProfile = "com.android.server.am.CachedAppOptimizer$CompactProfile";
    public static final String CachedAppOptimizer$CompactSource = "com.android.server.am.CachedAppOptimizer$CompactSource";
    public static final String ActivityManagerConstants = "com.android.server.am.ActivityManagerConstants";
    public static final String AppErrors = "com.android.server.am.AppErrors";
    public static final String UserController$3 = "com.android.server.am.UserController$3";
}
