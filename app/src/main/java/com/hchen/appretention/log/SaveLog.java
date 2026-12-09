package com.hchen.appretention.log;
import static com.hchen.appretention.data.prop.SystemProp.FALSE;
import static com.hchen.appretention.data.prop.SystemProp.TRUE;
import static com.hchen.appretention.log.AppRetentionXposedLog.logENoSave;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Parcel;
import android.os.Parcelable;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.hchen.appretention.BuildConfig;
import com.hchen.appretention.hook.system.log.LogServices;
import com.hchen.hooktool.HCData;
import com.hchen.hooktool.log.AndroidLog;
import com.hchen.hooktool.utils.ContextTool;
import com.hchen.hooktool.utils.DeviceTool;
import com.hchen.hooktool.utils.InvokeTool;
import com.hchen.hooktool.utils.SystemPropTool;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * File + broadcast-backed log sink for AppRetention.
 *
 * <p>The pipeline is:</p>
 * <pre>
 *   hook code -> logI/logD/logE -> updateLogContent -> sendLogContentBroadcast
 *                                                     (only after boot completed)
 *   LogServices (in system_server) receives broadcast -> writeFile
 * </pre>
 *
 * <p>This class is heavily synchronised because multiple hook threads
 * ( AMS, OomAdjuster, process killer, … ) append to it concurrently.
 * All mutable state is guarded by the {@code SaveLog.class} monitor.</p>
 */
public final class SaveLog {
    private SaveLog() {
    }

    private static final String TAG = "SaveLog";
    public static final String ACTION_LOG_SERVICE_CONTENT = "com.hchen.appretention.LOG_SERVICE_CONTENT";
    /**
     * Permission both ends of the log broadcast are bound to. The sender only
     * delivers to receivers that hold it, and {@link LogServices} registers
     * its receiver with it as {@code broadcastPermission}, so only senders
     * that hold it get through. It is signature-level: system_server and the
     * system-uid OEM apps this module hooks have it, ordinary apps do not.
     * (The receiver used to rely on a {@code Binder.getCallingUid()} check,
     * which is always the receiver's own uid inside {@code onReceive}.)
     */
    public static final String LOG_PERMISSION = "android.permission.BIND_DEVICE_ADMIN";
    public static final String USER_UNLOCKED_COMPLETED_PROP = "persist.sys.user.unlocked.completed";

    /** Directory where log files live. Created lazily on first write. */
    private static final String LOG_FILE_PATH = "/data/system/AppRetention/";
    private static final String LOG_OLD_FILE_PATH = "/data/system/AppRetention/old/";

    /** Minimum gap between two {@code flush()} calls on an open log file. */
    private static final long FLUSH_INTERVAL_MS = 250L;
    private static final int MAX_LOG_LINE_LENGTH = 32 * 1024;
    private static final int MAX_PARCEL_LINES = 2048;
    private static final int MAX_PARCEL_LINE_LENGTH = 32 * 1024;
    private static final int MAX_BUFFERED_LINES = 4096;
    /** Per-file ceiling for one boot; the next boot starts a fresh file anyway. */
    private static final long MAX_LOG_FILE_BYTES = 8L * 1024 * 1024;

    // ---- Per-file handle cache (avoid re-opening the file each write) ------
    private static final Map<String, LogFileStateData> mLogFileStateDataMap = new HashMap<>();
    private static final Map<String, LogContentData> mLogContentDataMap = new LinkedHashMap<>();
    /** Reverse lookup for tag redirection (e.g. "RetentionHooks" -> "AndroidCompat"). */
    private static final Map<String, String> mRedirectFileNameMap = new HashMap<>();

    /** Signalling flags — when true we hold messages until the corresponding system event. */
    private static final AtomicBoolean isWaitingSystemBootCompleted = new AtomicBoolean(false);
    private static final AtomicBoolean isWaitingLogServiceBootCompleted = new AtomicBoolean(false);
    /** Guards against re-entrant broadcast send. */
    private static final AtomicBoolean hasProcessingBroadcast = new AtomicBoolean(false);
    /** Ensures only one boot-wait task is ever queued, however many files register. */
    private static final AtomicBoolean isBootWaitScheduled = new AtomicBoolean(false);
    private static volatile boolean isAndroidInitLogPutDown = false;

    /** Single shared executor for the boot-wait + async push tasks. */
    private static final ExecutorService mAsyncExecutor =
        Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "AppRetention-SaveLog");
            t.setDaemon(true);
            return t;
        });

    // ------------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------------

    /**
     * Register a log target file. Subsequent calls to
     * {@link #saveLogContent(String, String)} with the same tag will be
     * buffered under this file name and pushed to {@link LogServices} once
     * the boot-wait has cleared.
     */
    public static synchronized void initLogToFile(String fileName) {
        if (fileName == null || fileName.isEmpty()) return;
        // Keep the existing buffer + logId if the file is registered again —
        // replacing the entry would discard buffered lines and mint a new
        // logId, which makes LogServices reset (wipe) the on-disk file.
        if (mLogContentDataMap.containsKey(fileName)) return;
        LogContentData data = new LogContentData();
        data.mLogFileName = fileName;
        data.mLogId = getRandomNumber();
        mLogContentDataMap.put(fileName, data);
        waitSystemBootCompletedIfNeed();
    }

    /** Append a single log line under the named file's buffer. */
    public static void saveLogContent(String tag, String log) {
        if (tag == null || log == null) return;
        LogContentData[] targets;
        synchronized (SaveLog.class) {
            targets = updateLogContent(tag, log);
            if (isWaitingSystemBootCompleted.get() || isWaitingLogServiceBootCompleted.get()) {
                // Defer — broadcast receiver is not yet ready.
                return;
            }
        }
        if (targets.length == 0) return;
        // Dispatch outside the monitor: pushWithAsyncContext() and
        // sendOrderedBroadcast() can both block, and holding the class lock
        // there stalled every hook thread that logs.
        pushWithAsyncContext(context -> {
            for (LogContentData target : targets) {
                boolean hasPending;
                synchronized (SaveLog.class) {
                    hasPending = !target.mLogContent.isEmpty();
                }
                if (hasPending) sendLogContentBroadcast(context, target);
            }
        });
    }

    public static synchronized void writeFile(String fileName, ArrayList<String> logs) {
        if (!isSafeFileName(fileName) || logs == null) return;
        for (String log : logs) {
            if (log != null && log.length() <= MAX_LOG_LINE_LENGTH) writeFile(fileName, log);
        }
    }

    public static synchronized void writeFile(String fileName, String log) {
        if (!isSafeFileName(fileName) || log == null || log.length() > MAX_LOG_LINE_LENGTH) return;
        LogFileStateData data = mLogFileStateDataMap.get(fileName);
        if (data == null || !data.isCreatedFile || !data.isOpened || data.mWriter == null) return;
        try {
            if (data.bytes >= MAX_LOG_FILE_BYTES) {
                // A device that stays up for weeks (or a kill storm) must not
                // fill /data/system: stop at the cap and say so once.
                if (!data.capped) {
                    data.capped = true;
                    data.mWriter.write("!!!!!!! Log size limit reached, further lines are dropped until the next boot !!!!!!!");
                    data.mWriter.newLine();
                    data.mWriter.flush();
                }
                return;
            }
            data.mWriter.write(log);
            data.mWriter.newLine();
            data.bytes += log.length() + 1L;
            // Flushing every single line meant one write() syscall per log
            // entry, which dominated the cost of logging during kill storms.
            // Flush at most every FLUSH_INTERVAL_MS; close() still flushes.
            long now = System.currentTimeMillis();
            if (now - data.lastFlushAt >= FLUSH_INTERVAL_MS) {
                data.mWriter.flush();
                data.lastFlushAt = now;
            }
        } catch (IOException e) {
            logENoSave(TAG, "Write log file failed! File: " + fileName, e);
        }
    }

    public static void openFile(String fileName, String logId) {
        if (!isSafeFileName(fileName) || logId == null || logId.length() > 64) return;
        synchronized (SaveLog.class) {
            LogFileStateData data = mLogFileStateDataMap.get(fileName);
            if (data == null) {
                if (createFileIfNeed(fileName)) {
                    data = mLogFileStateDataMap.get(fileName);
                } else return;
            }
            if (data == null || !data.isCreatedFile || data.isOpened) return;
            try {
                data.mWriter = new BufferedWriter(new FileWriter(data.fullPath, true));
                data.mReader = new BufferedReader(new FileReader(data.fullPath));
                data.isOpened = true;
                data.bytes = new File(data.fullPath).length();
                data.capped = false;
            } catch (IOException e) {
                logENoSave(TAG, "Open log file failed! File: " + data.fullPath, e);
            }
            if (shouldResetFile(fileName, logId)) {
                resetFile(fileName);
                data.bytes = 0L;
                data.capped = false;
                initFileContent(fileName, logId);
            }
        }
    }

    public static synchronized void closeFile(String fileName) {
        LogFileStateData data = mLogFileStateDataMap.get(fileName);
        if (data == null || !data.isCreatedFile || !data.isOpened) return;
        try {
            if (data.mWriter != null) data.mWriter.close();
            if (data.mReader != null) data.mReader.close();
        } catch (IOException e) {
            logENoSave(TAG, "Close log file failed! File: " + data.fullPath, e);
        }
        data.mWriter = null;
        data.mReader = null;
        data.isOpened = false;
    }

    /**
     * On shutdown / reboot, archive current log files into the {@code old/}
     * directory so the next boot starts with fresh files.
     */
    public static synchronized void removeAllOldLogFileAndCopyLogFileToOldPathIfNeed() {
        // Lines are flushed at most every FLUSH_INTERVAL_MS, so the tail of
        // every open file may still sit in its writer. Archive what was logged,
        // not what happened to be flushed.
        for (LogFileStateData data : mLogFileStateDataMap.values()) {
            if (data.mWriter == null) continue;
            try {
                data.mWriter.flush();
            } catch (IOException e) {
                logENoSave(TAG, "Flush before archiving failed! File: " + data.fullPath, e);
            }
        }
        File oldFilePath = new File(LOG_OLD_FILE_PATH);
        if (!oldFilePath.exists() && !oldFilePath.mkdirs()) {
            logENoSave(TAG, "Create old log dirs failed! Path: " + LOG_OLD_FILE_PATH);
            return;
        }
        File[] oldFiles = oldFilePath.listFiles();
        if (oldFiles != null) {
            for (File f : oldFiles) {
                if (f.delete()) {
                    AndroidLog.logI(TAG, "Success to delete old log file: " + f.getPath());
                } else {
                    AndroidLog.logE(TAG, "Failed to delete old log file: " + f.getPath());
                }
            }
        }
        File filePath = new File(LOG_FILE_PATH);
        if (!filePath.exists()) return;
        File[] files = filePath.listFiles(File::isFile);
        if (files == null) return;
        for (File file : files) {
            File targetFile = new File(LOG_OLD_FILE_PATH, file.getName());
            try {
                Files.copy(file.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                AndroidLog.logI(TAG, "Copied log file to old path: " + targetFile.getPath());
            } catch (IOException e) {
                logENoSave(TAG, "Failed to copy log file to old path: " + file.getPath(), e);
            }
            if (file.delete()) {
                AndroidLog.logI(TAG, "Deleted log file: " + file.getPath());
            } else {
                AndroidLog.logE(TAG, "Failed to delete log file: " + file.getPath());
            }
        }
    }

    /** Bounds {@code text} to {@code maxChars}, marking the cut; {@code null} stays {@code null}. */
    public static String clip(String text, int maxChars) {
        if (text == null || maxChars < 0 || text.length() <= maxChars) return text;
        return text.substring(0, maxChars) + "...[truncated " + (text.length() - maxChars) + " chars]";
    }

    public static boolean isUserUnlockedCompeted() {
        return TRUE.equals(SystemPropTool.getProp(USER_UNLOCKED_COMPLETED_PROP, FALSE));
    }

    public static String getRandomNumber() {
        long randomNumber = 1000000000000L + ThreadLocalRandom.current().nextLong(9000000000000L);
        return String.valueOf(randomNumber);
    }

    // ------------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------------

    static boolean isSafeFileName(String fileName) {
        if (fileName == null || fileName.isEmpty() || fileName.length() > 128) return false;
        for (int i = 0; i < fileName.length(); i++) {
            char c = fileName.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.')) return false;
        }
        return !".".equals(fileName) && !"..".equals(fileName);
    }

    private static boolean createFileIfNeed(String fileName) {
        LogFileStateData data = mLogFileStateDataMap.get(fileName);
        if (data != null && data.isCreatedFile) return true;

        if (!isSafeFileName(fileName)) return false;
        String fullPath = LOG_FILE_PATH + fileName + ".log";
        File file = new File(fullPath);
        File parent = file.getParentFile();
        if (parent == null) return false;
        try {
            if (!parent.exists() && !parent.mkdirs()) {
                logENoSave(TAG, "Create log dirs failed! Path: " + fullPath);
                return false;
            }
            if (!file.exists() && !file.createNewFile()) {
                logENoSave(TAG, "Create log file failed! Path: " + fullPath);
                return false;
            }
        } catch (IOException e) {
            logENoSave(TAG, "Create log file failed! Path: " + fullPath, e);
            return false;
        }
        data = new LogFileStateData();
        data.fullPath = fullPath;
        data.isCreatedFile = true;
        mLogFileStateDataMap.put(fileName, data);
        return true;
    }

    @Nullable
    private static ArrayList<String> readFile(String fileName) {
        LogFileStateData data = mLogFileStateDataMap.get(fileName);
        if (data == null || !data.isCreatedFile || !data.isOpened || data.mReader == null) return null;
        ArrayList<String> lines = new ArrayList<>();
        try {
            String line;
            while ((line = data.mReader.readLine()) != null) {
                lines.add(line);
            }
            // Rewind so subsequent reads don't return EOF. Close the old
            // handle first — replacing the field without closing leaked one
            // file descriptor on every reset check.
            data.mReader.close();
            data.mReader = new BufferedReader(new FileReader(data.fullPath));
        } catch (IOException e) {
            logENoSave(TAG, "Read log file failed! File: " + data.fullPath, e);
        }
        return lines;
    }

    private static LogContentData[] updateLogContent(String tag, String log) {
        String resolvedTag = redirectFileName(tag);
        String formatted = formatLog(log);
        // Special-case "Any" — broadcast to every open file.
        if ("Any".equals(resolvedTag)) {
            String pkg = HCData.getTargetPackageName();
            if ("android".equals(pkg)) {
                if (!isAndroidInitLogPutDown) {
                    isAndroidInitLogPutDown = true;
                    for (LogContentData d : mLogContentDataMap.values()) {
                        d.mLogContent.add(formatted);
                    }
                    return mLogContentDataMap.values().toArray(new LogContentData[0]);
                }
                return new LogContentData[0];
            }
            for (LogContentData d : mLogContentDataMap.values()) {
                d.mLogContent.add(formatted);
                trimBuffer(d);
            }
            return mLogContentDataMap.values().toArray(new LogContentData[0]);
        }
        LogContentData target = mLogContentDataMap.get(resolvedTag);
        if (target == null) return new LogContentData[0];
        target.mLogContent.add(formatted);
        trimBuffer(target);
        return new LogContentData[]{target};
    }

    private static void trimBuffer(LogContentData data) {
        int overflow = data.mLogContent.size() - MAX_BUFFERED_LINES;
        if (overflow > 0) data.mLogContent.subList(0, overflow).clear();
    }

    private static String formatLog(String log) {
        return getDate() + " " + log;
    }

    /**
     * Redirect soft-name tags (e.g. {@code OomLevelsOpt}) to the log file
     * that the user actually reads. Cached in {@link #mRedirectFileNameMap}
     * so the heavy string-matching only runs once per tag.
     */
    private static String redirectFileName(String tag) {
        String cached = mRedirectFileNameMap.get(tag);
        if (cached != null) return cached;

        String[] shouldRedirectToAndroid = {
            "LogServices", "KillEventLogRecord", "RecordSystemProp",
            "AdjRetention", "OomLevelsOpt", "RetentionHooks", "PolicyConfig"
        };

        String resolved = null;
        if (Arrays.stream(shouldRedirectToAndroid).anyMatch(tag::contains)) {
            for (String key : mLogContentDataMap.keySet()) {
                if (key.contains("Android")) { resolved = key; break; }
            }
        } else if ("SamsungLmkdTuning".equals(tag) && mLogContentDataMap.containsKey("SamsungRetention")) {
            resolved = "SamsungRetention";
        }
        if (resolved == null) {
            // Negative results MUST NOT be cached: the target file may just
            // not be registered yet (files are created lazily as hook
            // classes load). Caching the fallback would make every later
            // line for this tag unresolvable and silently drop it.
            return tag;
        }
        mRedirectFileNameMap.put(tag, resolved);
        return resolved;
    }

    private static void resetFile(String fileName) {
        LogFileStateData data = mLogFileStateDataMap.get(fileName);
        if (data == null || !data.isCreatedFile) return;
        try (BufferedWriter reset = new BufferedWriter(new FileWriter(data.fullPath))) {
            reset.write("");
            reset.flush();
        } catch (IOException e) {
            logENoSave(TAG, "Reset log file failed! File: " + data.fullPath, e);
        }
    }

    private static boolean shouldResetFile(String fileName, String logId) {
        LogFileStateData data = mLogFileStateDataMap.get(fileName);
        if (data == null || !data.isCreatedFile) return false;
        ArrayList<String> content = readFile(fileName);
        if (content == null) return false;
        if (content.isEmpty()) return true;
        for (String s : content) {
            if (s.contains("# Log Id: ")) {
                String id = s.replace("# Log Id: ", "").replace("\n", "");
                return !Objects.equals(logId, id);
            }
            if (s.contains("!!!!!!! Module Will Be Start Hook Process !!!!!!!")) return true;
        }
        return false;
    }

    private static void initFileContent(String fileName, String logId) {
        LogFileStateData data = mLogFileStateDataMap.get(fileName);
        if (data == null || !data.isCreatedFile || !data.isOpened || data.mWriter == null) return;
        try {
            BufferedWriter w = data.mWriter;
            w.write("###############################################"); w.newLine();
            w.write("# Brand Info: " + SystemPropTool.getProp("ro.product.brand", "Unknown")); w.newLine();
            w.write("# Device Info: " + SystemPropTool.getProp("ro.product.device", "Unknown")); w.newLine();
            w.write("# MarketName Info: " + SystemPropTool.getProp("ro.product.marketname", "Unknown")); w.newLine();
            w.write("# Model Info: " + SystemPropTool.getProp("ro.product.model", "Unknown")); w.newLine();
            w.write("# OS Version: " + SystemPropTool.getProp("ro.build.version.incremental", "Unknown")); w.newLine();
            w.write("# Android Version: A" + SystemPropTool.getProp("ro.build.version.release", "Unknown")); w.newLine();
            w.write("# SDK Version: " + SystemPropTool.getProp("ro.build.version.sdk", "Unknown")); w.newLine();
            w.write("# CPU Info: " + SystemPropTool.getProp("ro.soc.model", "Unknown")); w.newLine();
            w.write("# Memory Info: " + getRam()); w.newLine();
            w.write("# Module Version: " + BuildConfig.VERSION_NAME + "(" + BuildConfig.VERSION_CODE + ")"); w.newLine();
            w.write("# Date Info: " + new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(System.currentTimeMillis())); w.newLine();
            w.write("# Log Id: " + logId); w.newLine();
            w.write("###############################################"); w.newLine();
            w.write("!!!!!!! Module Will Be Start Hook Process !!!!!!!"); w.newLine(); w.newLine();
            w.flush();
        } catch (IOException e) {
            logENoSave(TAG, "Init log file content failed! File: " + data.fullPath, e);
        }
    }

    private static String getDate() {
        LocalDateTime now = LocalDateTime.now();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("'['yyyy-MM-dd '|' HH:mm:ss.SSS']'");
        return now.format(formatter);
    }

    private static void waitSystemBootCompletedIfNeed() {
        if (DeviceTool.isBootCompleted() && isUserUnlockedCompeted()) {
            pushWithAsyncContext(SaveLog::flushLog);
            return;
        }
        isWaitingSystemBootCompleted.set(true);
        isWaitingLogServiceBootCompleted.set(true);
        // initLogToFile() runs once per hook class, so a cold boot used to
        // spawn one sleeping thread per hook — all of them waking up to flush
        // the same buffers. Only the first caller may queue the wait task.
        if (!isBootWaitScheduled.compareAndSet(false, true)) return;
        mAsyncExecutor.submit(() -> {
            try {
                while (!DeviceTool.isBootCompleted()) {
                    Thread.sleep(1000);
                }
                isWaitingSystemBootCompleted.set(false);
                int maxRetry = 10;
                while (maxRetry-- > 0) {
                    if (isUserUnlockedCompeted()) break;
                    Thread.sleep(10000);
                }
                AndroidLog.logI(TAG, "User unlocked!!");
                pushWithAsyncContext(context -> {
                    // LogServices boot is gated by user-unlock + system_ready,
                    // so once we get here the receiver is alive.
                    flushLog(context);
                    isWaitingLogServiceBootCompleted.set(false);
                });
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                isBootWaitScheduled.set(false);
            }
        });
    }

    private static void flushLog(Context context) {
        LogContentData[] snapshot;
        synchronized (SaveLog.class) {
            snapshot = mLogContentDataMap.values().toArray(new LogContentData[0]);
        }
        for (LogContentData d : snapshot) {
            if (d.mLogContent.isEmpty()) continue;
            sendLogContentBroadcast(context, d);
        }
    }

    @SuppressLint("MissingPermission")
    private static synchronized void sendLogContentBroadcast(Context context, LogContentData logContentData) {
        if (!LogServices.mSupportLogServices) return;
        if (context == null) return;
        if (!hasProcessingBroadcast.compareAndSet(false, true)) return;

        Intent intent = new Intent(ACTION_LOG_SERVICE_CONTENT);
        intent.putExtra("logData", logContentData);
        // Pin the broadcast to the system package. Without this any app
        // could address the exported receiver directly; with it, non-system
        // senders are rejected by BroadcastQueue before onReceive() even
        // runs (the receiver-side UID check stays as defence in depth).
        intent.setPackage("android");
        // Delivery is restricted to receivers holding LOG_PERMISSION (see the
        // sendOrderedBroadcast call below), i.e. system_server only.
        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        AndroidLog.logI(TAG, "Send broadcast logId: " + logContentData.mLogId
            + " logFileName: " + logContentData.mLogFileName);
        // Atomically detach the pending batch. The original copied the list,
        // then cleared it in a separate lock acquisition — every line
        // appended between the two steps was silently discarded.
        ArrayList<String> batch;
        synchronized (SaveLog.class) {
            batch = new ArrayList<>(logContentData.mLogContent);
            logContentData.mLogContent.clear();
        }
        logContentData.mLogContentCache = batch;
        try {
            context.sendOrderedBroadcast(intent, LOG_PERMISSION,
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context ctx, Intent i) {
                        boolean delivered;
                        try {
                            delivered = getResultCode() == Activity.RESULT_OK;
                            if (delivered) {
                                AndroidLog.logI(TAG, "Broadcast delivered, flushing next batch.");
                            } else {
                                AndroidLog.logW(TAG, "Broadcast not delivered, code=" + getResultCode());
                                // Put the batch back at the head of the buffer so a
                                // later flush retries it instead of losing it.
                                if (logContentData.mLogContentCache != null) {
                                    synchronized (SaveLog.class) {
                                        logContentData.mLogContent.addAll(0, logContentData.mLogContentCache);
                                    }
                                }
                            }
                        } finally {
                            if (logContentData.mLogContentCache != null) {
                                logContentData.mLogContentCache.clear();
                            }
                            // Release the single-flight latch BEFORE flushing the
                            // next file: flushLog() itself goes through
                            // sendLogContentBroadcast, which is gated by this
                            // latch — flushing while it was still held made the
                            // "flush next batch" call a no-op and stalled all
                            // pending files until the next saveLogContent().
                            hasProcessingBroadcast.set(false);
                        }
                        if (delivered) flushLog(ctx);
                    }
                }, null, Activity.RESULT_CANCELED, null, null);
        } catch (Throwable t) {
            hasProcessingBroadcast.set(false);
            logENoSave(TAG, "sendLogContentBroadcast failed", t);
        }
    }

    private static void pushWithAsyncContext(OnContextGetter onContextGetter) {
        ContextTool.getAsyncContext(onContextGetter::push, ContextTool.FLAG_ALL);
    }

    private interface OnContextGetter {
        void push(Context context);
    }

    // ------------------------------------------------------------------------

    /**
     * Best-effort RAM total string. Tries {@code /proc/mv} first (Xiaomi
     * devices expose a brand+memory summary line) and falls back to
     * {@code Process.getTotalMemory()}.
     *
     * <p>Note: original code used the relative path {@code "proc/mv"} which
     * resolves against {@code System.getProperty("user.dir")} (the
     * process working directory, often {@code /}). It now uses the absolute
     * {@code /proc/mv} path consistently.</p>
     */
    private static String getRam() {
        File mv = new File("/proc/mv");
        if (mv.exists()) {
            try (BufferedReader br = new BufferedReader(new FileReader(mv))) {
                String readLine = br.readLine();
                if (readLine != null && readLine.startsWith("D:")) {
                    String[] split = readLine.split(" ");
                    if (split.length >= 3) {
                        String str = split[2];
                        if (TextUtils.isDigitsOnly(str)) {
                            return str + "GB";
                        }
                        int indexOf = str.indexOf('G');
                        if (indexOf != -1) {
                            return str.substring(0, indexOf) + "GB";
                        }
                    }
                }
            } catch (IOException e) {
                logENoSave(TAG, "Reader /proc/mv failed!", e);
            }
        }
        Long totalMemory = InvokeTool.callStaticMethod(
            InvokeTool.findClass("android.os.Process"), "getTotalMemory", new Class<?>[0]);
        if (totalMemory == null || totalMemory <= 0) return "Unknown";
        // Ceiling division: an exact-8GB device used to report "9GB"
        // because the old formula added +1 unconditionally.
        long gib = 1073741824L;
        return ((totalMemory + gib - 1) / gib) + "GB";
    }

    // ------------------------------------------------------------------------

    private static final class LogFileStateData {
        boolean isCreatedFile = false;
        boolean isOpened = false;
        String fullPath;
        BufferedWriter mWriter;
        BufferedReader mReader;
        long lastFlushAt;
        /** Approximate size of the file; bounded by {@link #MAX_LOG_FILE_BYTES}. */
        long bytes;
        boolean capped;
    }

    public static class LogContentData implements Parcelable {
        public String mLogId = "";
        public String mLogFileName = "";
        public ArrayList<String> mLogContent = new ArrayList<>();
        public ArrayList<String> mLogContentCache;

        @Override
        public int describeContents() {
            return 0;
        }

        @Override
        public void writeToParcel(@NonNull Parcel dest, int flags) {
            dest.writeString(mLogId);
            dest.writeString(mLogFileName);
            dest.writeStringList(mLogContentCache);
        }

        public boolean isValid() {
            if (mLogId == null || mLogId.length() > 64 || !isSafeFileName(mLogFileName)
                || mLogContentCache == null || mLogContentCache.size() > MAX_PARCEL_LINES) {
                return false;
            }
            for (String line : mLogContentCache) {
                if (line == null || line.length() > MAX_PARCEL_LINE_LENGTH) return false;
            }
            return true;
        }

        public static final Parcelable.Creator<LogContentData> CREATOR =
            new Parcelable.Creator<LogContentData>() {
                @Override
                public LogContentData createFromParcel(Parcel source) {
                    LogContentData d = new LogContentData();
                    d.mLogId = source.readString();
                    d.mLogFileName = source.readString();
                    d.mLogContentCache = source.createStringArrayList();
                    return d;
                }

                @Override
                public LogContentData[] newArray(int size) {
                    return new LogContentData[size];
                }
            };
    }

    /**
     * Shut down the async executor. Only intended for unit-test clean-up —
     * production code never exits the system_server process.
     */
    static void shutdownForTest() {
        mAsyncExecutor.shutdownNow();
        try {
            mAsyncExecutor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
    }
}
