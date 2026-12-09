package com.hchen.appretention.hook.system.log;
import static com.hchen.appretention.data.method.SystemMethod.systemReady;
import static com.hchen.appretention.data.path.SystemClass.ActivityManagerService;
import static com.hchen.appretention.data.path.SystemClass.TimingsTraceAndSlog;
import static com.hchen.appretention.data.prop.SystemProp.FALSE;
import static com.hchen.appretention.data.prop.SystemProp.TRUE;
import static com.hchen.appretention.hook.system.log.LogServices.KillEventLogRecord.SETTINGS_KILL_EVENT_LOG_RECORD_ENABLE;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.provider.Settings;
import com.hchen.appretention.BuildConfig;
import com.hchen.appretention.log.AppRetentionXposedLog;
import com.hchen.appretention.log.SaveLog;
import com.hchen.collect.HookEntrance;
import com.hchen.hooktool.HCBase;
import com.hchen.hooktool.hook.IHook;
import com.hchen.hooktool.log.AndroidLog;
import com.hchen.hooktool.log.XposedLog;
import com.hchen.hooktool.utils.SystemPropTool;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * The receiving half of the AppRetention log pipeline.
 *
 * <p>This hook runs inside {@code android} (system_server) and listens
 * for ordered broadcasts from the various hook classes that ship with
 * the module. It writes the received content into
 * {@code /data/system/AppRetention/<tag>.log}.</p>
 *
 * <h3>Security</h3>
 * The original implementation registered the broadcast receiver with
 * {@code RECEIVER_EXPORTED} and matched solely on the action string.
 * Any third-party app could spoof the broadcast and inject arbitrary
 * content into the log files, potentially clobbering forensic evidence.
 *
 * <p>The receiver is now registered with {@link SaveLog#LOG_PERMISSION} as
 * its {@code broadcastPermission}, so the framework drops broadcasts from
 * senders that do not hold that signature permission before
 * {@code onReceive} runs (on every supported SDK; from Android 13 it is also
 * {@code RECEIVER_NOT_EXPORTED}). A caller-uid check inside
 * {@code onReceive} cannot do this job: outside a binder transaction
 * {@code Binder.getCallingUid()} is the process's own uid, so it always
 * passed. Payloads are additionally validated and size-bounded.</p>
 */
@HookEntrance(targetPackage = "android")
public class LogServices extends HCBase {
    public static volatile boolean mSupportLogServices = true;

    private Context mContext;

    @Override
    protected void init() {
        Method systemReadyMethod;
        if (existsMethod(ActivityManagerService, systemReady, Runnable.class, TimingsTraceAndSlog)) {
            systemReadyMethod = findMethod(ActivityManagerService, systemReady, Runnable.class, TimingsTraceAndSlog);
        } else {
            mSupportLogServices = false;
            logW(TAG, "Your Device Not Support LogServices!!");
            return;
        }
        SystemPropTool.setProp(SaveLog.USER_UNLOCKED_COMPLETED_PROP, FALSE);
        hook(systemReadyMethod, new IHook() {
            @SuppressLint("UnspecifiedRegisterReceiverFlag")
            @Override
            public void after() {
                mContext = (Context) getThisField("mContext");
                if (mContext == null) return;
                IntentFilter filter = new IntentFilter();
                filter.addAction(Intent.ACTION_BOOT_COMPLETED);
                filter.addAction(Intent.ACTION_SHUTDOWN);
                filter.addAction(Intent.ACTION_REBOOT);
                filter.addAction(SaveLog.ACTION_LOG_SERVICE_CONTENT);
                // onReceive() performs file I/O (log rotation + flushing a
                // received batch). Registering without a scheduler ran that
                // work on system_server's main looper, stalling the framework
                // during boot and shutdown storms. A dedicated background
                // Looper keeps the receiver off the main thread.
                HandlerThread receiverThread =
                    new HandlerThread("AppRetention-LogReceiver", Process.THREAD_PRIORITY_BACKGROUND);
                receiverThread.start();
                Handler receiverHandler = new Handler(receiverThread.getLooper());
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    mContext.registerReceiver(new SystemBaseBroadcastReceiver(), filter,
                        SaveLog.LOG_PERMISSION, receiverHandler, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    // The flags overload does not exist before Android 13; the
                    // sender permission is the only gate there.
                    mContext.registerReceiver(new SystemBaseBroadcastReceiver(), filter,
                        SaveLog.LOG_PERMISSION, receiverHandler);
                }
                XposedLog.logI(TAG, "Register log services broadcast receiver!!");
            }
        });
    }

    public static class SystemBaseBroadcastReceiver extends BroadcastReceiver {
        private static final String TAG = "LogServices";

        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (action == null) {
                XposedLog.logW(TAG, "Null action received, ignoring.");
                return;
            }
            // Use if/else instead of switch — Robolectric-instrumented
            // android.jar exposes Intent.ACTION_* as runtime constants,
            // not compile-time constants, so they cannot be switch labels.
            if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
                SystemPropTool.setProp(SaveLog.USER_UNLOCKED_COMPLETED_PROP, TRUE);
                KillEventLogRecord.init(context);
                RecordSystemProp.startRecord();
                context.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(SETTINGS_KILL_EVENT_LOG_RECORD_ENABLE),
                    false, new ContentObserver(new Handler(context.getMainLooper())) {
                        @Override
                        public void onChange(boolean selfChange) {
                            if (selfChange) return;
                            KillEventLogRecord.init(context);
                        }
                    });
                XposedLog.logI(TAG, "System boot completed!!");
            } else if (SaveLog.ACTION_LOG_SERVICE_CONTENT.equals(action)) {
                // Sender authentication is enforced by the framework through the
                // broadcastPermission this receiver was registered with.
                SaveLog.LogContentData logContentData;
                try {
                    logContentData = getLogContentData(intent);
                    if (logContentData == null || !logContentData.isValid()) {
                        XposedLog.logW(TAG, "Broadcast receiver: invalid log content, ignoring.");
                        return;
                    }
                } catch (Throwable ignore) {
                    return;
                }
                String logId = logContentData.mLogId;
                String fileName = logContentData.mLogFileName;
                ArrayList<String> logContent = logContentData.mLogContentCache;
                SaveLog.openFile(fileName, logId);
                SaveLog.writeFile(fileName, logContent);
                setResultCode(Activity.RESULT_OK);
                AndroidLog.logI(TAG, "Broadcast receiver: fileName=" + fileName
                    + ", logId=" + logId);
            } else if (Intent.ACTION_SHUTDOWN.equals(action) || Intent.ACTION_REBOOT.equals(action)) {
                SaveLog.removeAllOldLogFileAndCopyLogFileToOldPathIfNeed();
                AppRetentionXposedLog.logINoSave(TAG, "System will shutdown or reboot!!!");
            } else {
                XposedLog.logW(TAG, "Unknown action: " + action);
            }
        }

        @SuppressWarnings("deprecation")
        private static SaveLog.LogContentData getLogContentData(Intent intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return intent.getParcelableExtra("logData", SaveLog.LogContentData.class);
            }
            // Pre-Tiramisu the typed overload does not exist — call the
            // legacy untyped method directly (no reflection needed).
            return intent.getParcelableExtra("logData");
        }
    }

    /** Background logcat capture for kill events. */
    static final class KillEventLogRecord {
        public static final String SETTINGS_KILL_EVENT_LOG_RECORD_ENABLE = "kill_event_log_record_enable";
        private static final String TAG = "KillEventLogRecord";
        private static final String mKillEventRecordFile = "KillEvent";
        private static final AtomicBoolean isKillEventRecording = new AtomicBoolean(false);
        private static volatile ExecutorService mExecutorService;
        private static volatile java.lang.Process mLogcat;
        private static volatile BufferedReader mReader;

        private static void init(Context context) {
            String enabled = Settings.System.getString(context.getContentResolver(),
                SETTINGS_KILL_EVENT_LOG_RECORD_ENABLE);
            boolean shouldRun = BuildConfig.DEBUG || TRUE.equals(enabled);
            if (shouldRun) {
                if (!isKillEventRecording.compareAndSet(false, true)) {
                    XposedLog.logW(TAG, "Kill event log record is already started!!");
                    return;
                }
                startRecord();
            } else {
                if (isKillEventRecording.compareAndSet(true, false) && mExecutorService != null) {
                    mExecutorService.shutdownNow();
                    clear();
                    XposedLog.logI(TAG, "Stop record kill event!!");
                }
            }
        }

        private static void startRecord() {
            SaveLog.openFile(mKillEventRecordFile, SaveLog.getRandomNumber());
            mExecutorService = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "AppRetention-KillEvent");
                t.setDaemon(true);
                return t;
            });
            final ExecutorService session = mExecutorService;
            mExecutorService.submit(() -> {
                try {
                    XposedLog.logI(TAG, "Start record kill event!!");
                    mLogcat = Runtime.getRuntime().exec(new String[]{"logcat", "-b", "events"});
                    mReader = new BufferedReader(new InputStreamReader(mLogcat.getInputStream()));
                    String line;
                    while ((line = mReader.readLine()) != null) {
                        if (line.isEmpty()) continue;
                        String lower = line.toLowerCase(Locale.ROOT);
                        if (lower.contains("kill") && !lower.contains("killinfo")) {
                            SaveLog.writeFile(mKillEventRecordFile, line);
                        }
                    }
                } catch (IOException e) {
                    XposedLog.logE(TAG, "Start record kill event failed!", e);
                } finally {
                    if (mLogcat != null) {
                        mLogcat.destroy();
                        mLogcat = null;
                    }
                    if (mReader != null) {
                        try { mReader.close(); } catch (IOException e) {
                            XposedLog.logE(TAG, "Close reader failed!", e);
                        }
                        mReader = null;
                    }
                    SaveLog.closeFile(mKillEventRecordFile);
                    // Only clear the recording latch when THIS session ended
                    // naturally. When the user switched recording off, init()
                    // already CAS'ed the flag to false and a new session may
                    // have started — blindly clearing it here let a third
                    // init() spawn a second concurrent logcat reader.
                    if (!session.isShutdown()) {
                        isKillEventRecording.set(false);
                    }
                }
            });
        }

        private static void clear() {
            SaveLog.closeFile(mKillEventRecordFile);
            if (mLogcat != null) {
                mLogcat.destroy();
                mLogcat = null;
            }
            if (mReader != null) {
                try { mReader.close(); } catch (IOException e) {
                    XposedLog.logE(TAG, "Close reader failed!", e);
                }
                mReader = null;
            }
            isKillEventRecording.set(false);
            XposedLog.logI(TAG, "Clear kill event record process!!");
        }
    }

    /** Snapshot of {@code getprop} output for diagnostic dumps. */
    static final class RecordSystemProp {
        private static final String TAG = "RecordSystemProp";
        /**
         * Property names that carry device or subscriber identifiers. These
         * log files get attached to public bug reports, so they are never
         * persisted.
         */
        private static final Pattern SENSITIVE_KEY = Pattern.compile(
            "serial|imei|meid|imsi|iccid|msisdn|mac(addr)?$|bdaddr|bt_?addr|ssid|android_?id"
                + "|advertising|token|passw|secret|phone_?number",
            Pattern.CASE_INSENSITIVE);
        private static final String mRecordFile = "SystemProp";
        private static volatile java.lang.Process mPropData;
        private static volatile BufferedReader mReader;

        /** {@code getprop} prints {@code [key]: [value]}; only the key is inspected. */
        static boolean isSensitive(String line) {
            int end = line.indexOf("]:");
            return SENSITIVE_KEY.matcher(end > 0 ? line.substring(0, end) : line).find();
        }

        public static void startRecord() {
            SaveLog.openFile(mRecordFile, SaveLog.getRandomNumber());
            ExecutorService es = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "AppRetention-PropRecord");
                t.setDaemon(true);
                return t;
            });
            es.submit(() -> {
                try {
                    XposedLog.logI(TAG, "Start record system prop!!");
                    mPropData = Runtime.getRuntime().exec(new String[]{"getprop"});
                    mReader = new BufferedReader(new InputStreamReader(mPropData.getInputStream()));
                    String line;
                    while ((line = mReader.readLine()) != null) {
                        if (line.isEmpty() || isSensitive(line)) continue;
                        SaveLog.writeFile(mRecordFile, line);
                    }
                } catch (IOException e) {
                    XposedLog.logE(TAG, "Start record system prop failed!", e);
                } finally {
                    if (mPropData != null) {
                        mPropData.destroy();
                        mPropData = null;
                    }
                    if (mReader != null) {
                        try { mReader.close(); } catch (IOException e) {
                            XposedLog.logE(TAG, "Close reader failed!", e);
                        }
                        mReader = null;
                    }
                    SaveLog.closeFile(mRecordFile);
                    XposedLog.logI(TAG, "Record system prop done, close process success!!");
                    es.shutdown();
                }
            });
        }
    }
}
