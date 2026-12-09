package com.hchen.appretention.hook.util;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;

/** Cached, fail-open access to legacy ProcessRecord and modern ProcessStateRecord. */
public final class ProcessTarget {
    private ProcessTarget() {
    }

    public static String packageName(Object process) {
        Object info = FastReflect.getField(process, "info");
        return info instanceof ApplicationInfo appInfo ? appInfo.packageName : null;
    }

    public static boolean isProtected(Object process) {
        Object info = FastReflect.getField(process, "info");
        if (!(info instanceof ApplicationInfo appInfo)) return false;
        // Do not pin system_server, native daemons, isolated or SDK-sandbox UIDs.
        // Application UIDs in secondary users have the same app-id remainder.
        return isApplicationUid(appInfo.uid)
            && !Boolean.TRUE.equals(FastReflect.invoke(process, "isPersistent"))
            && PolicyConfig.isProtected(appInfo.packageName);
    }

    static boolean isApplicationUid(int uid) {
        if (uid < 0) return false;
        int appId = uid % 100000;
        return appId >= 10000 && appId <= 19999;
    }

    public static Object state(Object process) {
        Object state = FastReflect.getField(process, "mState");
        return state != null ? state : process;
    }

    public static Integer adj(Object process) {
        Object state = state(process);
        Object value = FastReflect.invoke(state, "getCurAdj");
        if (!(value instanceof Integer)) value = FastReflect.getField(state, "mCurAdj");
        if (!(value instanceof Integer)) value = FastReflect.getField(state, "curAdj");
        return value instanceof Integer number ? number : null;
    }

    public static boolean isCached(Object process) {
        Integer adj = adj(process);
        return adj != null && adj >= 900 && adj <= 999;
    }

    public static String taskPackage(Object task) {
        Object component = FastReflect.getField(task, "realActivity");
        if (component instanceof ComponentName name) return name.getPackageName();
        Object intent = FastReflect.invoke(task, "getBaseIntent");
        if (!(intent instanceof Intent)) intent = FastReflect.getField(task, "intent");
        if (intent instanceof Intent base) {
            ComponentName name = base.getComponent();
            return name != null ? name.getPackageName() : base.getPackage();
        }
        return null;
    }
}
