package com.hchen.appretention.hook.system.opt;

import java.util.Locale;

/**
 * Pure kill policy. Only identified routine trimming and Recents kills are
 * intercepted. Unknown reasons, malformed requests and recovery always proceed.
 * Numeric reasons are AOSP ApplicationExitInfo constants, not SDK guesses.
 */
public final class RetentionRules {
    private RetentionRules() {
    }

    public static boolean block(int reason, int subReason, String text, String detail,
                                boolean protectRecents) {
        if (recovery(text) || recovery(detail)) return false;
        if (reason == 10) {
            // REMOVE_TASK only. FORCE_STOP (21), STOP_APP (23) and shell/
            // developer KILL_BACKGROUND (24) retain their original semantics.
            return protectRecents && subReason == 22;
        }
        if (reason != -1 && reason != 0 && reason != 13) return false;
        if (reason == 13 && (subReason == 2 || subReason == 3 || subReason == 4)) return true;
        // Memory pressure (5/6), OOM (30) and unfamiliar positive subreasons
        // are not ordinary age/count trimming, even if text contains "cached".
        if (subReason > 0) return false;
        return routineText(text) || (protectRecents && recentsText(text));
    }

    private static boolean routineText(String text) {
        if (text == null) return false;
        return numbered(text, "cached #") || numbered(text, "empty #")
            || text.equals("too many cached") || text.equals("too many empty")
            || text.equals("empty for too long") || emptyAge(text);
    }

    private static boolean emptyAge(String text) {
        if (!text.startsWith("empty for ") || !text.endsWith("s")) return false;
        return digits(text, "empty for ".length(), text.length() - 1);
    }

    private static boolean numbered(String text, String prefix) {
        return text.startsWith(prefix) && digits(text, prefix.length(), text.length());
    }

    private static boolean digits(String text, int start, int end) {
        if (start >= end) return false;
        for (int i = start; i < end; i++) {
            char value = text.charAt(i);
            if (value < '0' || value > '9') return false;
        }
        return true;
    }

    private static boolean recentsText(String text) {
        return "remove task".equals(text) || "remove task process".equals(text);
    }

    static boolean allowsNamedCleanup(int reason, int subReason, String text, String detail) {
        return (reason == -1 || reason == 0 || reason == 13)
            && (subReason <= 0 || subReason == 2 || subReason == 3 || subReason == 4)
            && !recovery(text) && !recovery(detail);
    }

    private static boolean recovery(String text) {
        if (text == null) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("memorylimiter") || lower.contains("thermal")
            || lower.contains("force stop") || lower.contains("force-stop")
            || lower.contains("force_stop") || lower.contains("crash")
            || lower.contains("anr") || lower.contains("permission")
            || lower.contains("uninstall") || lower.contains("package update")
            || lower.contains("low memory") || lower.contains("lowmemory")
            || lower.contains("excessive") || lower.contains("oom kill");
    }
}
