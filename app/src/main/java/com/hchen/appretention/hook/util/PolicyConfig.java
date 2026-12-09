package com.hchen.appretention.hook.util;

import static com.hchen.appretention.log.AppRetentionXposedLog.logD;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Per-package retention policy read from
 * {@code /data/system/AppRetention/config.prop}.
 *
 * <p>Supported keys:</p>
 * <ul>
 *   <li>{@code retention.mode=all|force_stop_only|list} — default policy for
 *       packages that are not listed. {@code all} and
 *       {@code force_stop_only} are equivalent (both protect every package);
 *       {@code list} protects only the packages named in
 *       {@code retention.include}.</li>
 *   <li>{@code retention.include=pkg1,pkg2} — packages protected in
 *       {@code list} mode.</li>
 *   <li>{@code retention.exclude=pkg1,pkg2} — packages that are never
 *       protected, in every mode. Exclude wins over include.</li>
 * </ul>
 *
 * <p>A missing or unreadable file means full protection, which is the stock
 * behaviour of the module. The file is re-parsed automatically when its
 * timestamp or size changes, so edits apply live without restarting
 * system_server. Lines starting with {@code #} or {@code //} are ignored.</p>
 */
public final class PolicyConfig {
    private PolicyConfig() {
    }

    private static final String TAG = "PolicyConfig";
    public static final String CONFIG_FILE = "/data/system/AppRetention/config.prop";
    public static final String MODE_ALL = "all";
    public static final String MODE_FORCE_STOP_ONLY = "force_stop_only";
    public static final String MODE_LIST = "list";

    private static volatile Snapshot snapshot;

    /**
     * Minimum interval between two {@code stat()} probes of the config file.
     *
     * <p>{@link #isProtected(String)} sits on a kill-gate hot path: it is
     * called from process and package kill hooks. Probing the filesystem twice per
     * call (lastModified + length) was measurable overhead inside
     * system_server, so the probe is throttled. Config edits are still
     * picked up within a second.</p>
     */
    private static final long RECHECK_INTERVAL_NANOS = 1_000_000_000L;

    /** {@code System.nanoTime()} deadline for the next filesystem probe. */
    private static volatile long nextProbeNanos;

    /**
     * Returns {@code true} when kills of {@code packageName} should still be
     * blocked. Unknown targets and the system package are never protected:
     * missing metadata must not block a recovery or lifecycle operation.
     */
    public static boolean isProtected(String packageName) {
        if (packageName == null || packageName.isEmpty() || "android".equals(packageName)) return false;
        return isProtected(current(), packageName);
    }

    /** Pure policy decision; exclude always wins over include. */
    static boolean isProtected(Snapshot policy, String packageName) {
        if (packageName == null || packageName.isEmpty() || "android".equals(packageName)) return false;
        if (policy.exclude.contains(packageName)) return false;
        if (MODE_LIST.equals(policy.mode)) return policy.include.contains(packageName);
        return true;
    }

    static Snapshot parse(String content) {
        String mode = MODE_ALL;
        Set<String> include = new HashSet<>();
        Set<String> exclude = new HashSet<>();
        if (content != null) {
            for (String rawLine : content.split("\n")) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
                int separator = line.indexOf('=');
                if (separator <= 0) continue;
                String key = line.substring(0, separator).trim().toLowerCase(Locale.ROOT);
                String value = line.substring(separator + 1).trim();
                switch (key) {
                    case "retention.mode" -> mode = normaliseMode(value);
                    case "retention.include" -> include = parsePackages(value);
                    case "retention.exclude" -> exclude = parsePackages(value);
                    default -> {
                    }
                }
            }
        }
        return new Snapshot(mode, include, exclude);
    }

    private static String normaliseMode(String value) {
        String mode = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return switch (mode) {
            case MODE_FORCE_STOP_ONLY, MODE_LIST -> mode;
            default -> MODE_ALL;
        };
    }

    private static Set<String> parsePackages(String value) {
        Set<String> result = new HashSet<>();
        if (value == null) return result;
        for (String token : value.split("[,;\\s]+")) {
            String name = token.trim();
            if (!name.isEmpty()) result.add(name);
        }
        return result;
    }

    private static Snapshot current() {
        Snapshot cached = snapshot;
        long now = System.nanoTime();
        if (cached != null && now - nextProbeNanos < 0) return cached;
        synchronized (PolicyConfig.class) {
            cached = snapshot;
            now = System.nanoTime();
            if (cached != null && now - nextProbeNanos < 0) return cached;
            nextProbeNanos = now + RECHECK_INTERVAL_NANOS;

            File file = new File(CONFIG_FILE);
            long modified = file.lastModified();
            long length = file.length();
            if (cached != null && cached.modified == modified && cached.length == length) {
                return cached;
            }
            // lastModified() == 0 means "missing or unreadable" — fall back to
            // the permissive default rather than pinning an empty snapshot.
            String content = modified != 0L && file.isFile() ? readFile(file) : null;
            Snapshot fresh = parse(content);
            fresh.modified = modified;
            fresh.length = length;
            snapshot = fresh;
            logD(TAG, "Loaded policy: mode=" + fresh.mode
                + ", include=" + fresh.include.size()
                + ", exclude=" + fresh.exclude.size());
            return fresh;
        }
    }

    private static String readFile(File file) {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
        } catch (Throwable t) {
            logD(TAG, "Unable to read " + CONFIG_FILE + ": " + t);
            return null;
        }
        return builder.toString();
    }

    static final class Snapshot {
        final String mode;
        final Set<String> include;
        final Set<String> exclude;
        long modified;
        long length;

        Snapshot(String mode, Set<String> include, Set<String> exclude) {
            this.mode = mode;
            this.include = Collections.unmodifiableSet(include);
            this.exclude = Collections.unmodifiableSet(exclude);
        }
    }
}
