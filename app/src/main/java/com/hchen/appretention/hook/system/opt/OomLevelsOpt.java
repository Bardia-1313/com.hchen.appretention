package com.hchen.appretention.hook.system.opt;
import static com.hchen.appretention.data.method.SystemMethod.onLmkdConnect;
import static com.hchen.appretention.data.method.SystemMethod.updateOomLevels;
import static com.hchen.appretention.data.method.SystemMethod.writeLmkd;
import static com.hchen.appretention.data.path.SystemClass.ProcessList;
import static com.hchen.appretention.log.AppRetentionXposedLog.logD;
import static com.hchen.appretention.log.AppRetentionXposedLog.logW;
import static com.hchen.hooktool.core.CoreTool.findMethod;
import static com.hchen.hooktool.core.CoreTool.getField;
import static com.hchen.hooktool.core.CoreTool.hookConstructor;
import static com.hchen.hooktool.core.CoreTool.hookMethod;
import static com.hchen.hooktool.core.CoreTool.setField;
import android.system.Os;
import android.system.OsConstants;
import com.hchen.appretention.data.field.SystemField;
import com.hchen.appretention.hook.util.GateHook;
import com.hchen.appretention.hook.util.HookGuard;
import com.hchen.hooktool.hook.IHook;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Out-of-Memory minfree level optimisation.
 *
 * <p>The Low Memory Killer daemon ({@code lmkd}) listens for a sequence of
 * {@code (minfree_pages, oom_adj)} pairs sent by the system_server via a
 * Unix socket. By dividing the {@code mOomMinFree} array by a discount
 * factor, we trick the kernel-side LMKD into being more lenient, allowing
 * more background processes to persist even when free memory is low.</p>
 *
 * <h3>Robustness changes versus the original implementation</h3>
 * <ul>
 *   <li><b>Idempotent discounting</b>: the original applied
 *       {@code value / OOM_MIN_FREE_DISCOUNT} on every single hook
 *       invocation (updateOomLevels, onLmkdConnect <i>and</i> writeLmkd),
 *       compounding the division each time the same array was seen again
 *       (e.g. {@code base → base/3 → base/9 → base/27 … → 0}). The
 *       discount is now applied once per fresh array and recognised on
 *       subsequent passes, so repeated hook calls are side-effect free.</li>
 *   <li><b>No aliasing with the framework's array</b>: the discounted array
 *       is installed as the {@code mOomMinFree} field, and the framework
 *       rewrites that field <i>in place</i> on a display change. The
 *       remembered "last output" used to be that same array, so a fresh,
 *       undiscounted table looked like our own output and was never
 *       discounted again (foldables, resolution switches). The state machine
 *       now keeps private copies.</li>
 *   <li><b>The packet rewrite actually runs</b>: the size check measured the
 *       buffer <i>after</i> reading the 4-byte command, so it was always 4
 *       bytes short of the exact-size packet the framework builds and the
 *       {@code writeLmkd} rewrite never happened. The check is now made
 *       against the packet limit, and the {@code oom_adj} slots are left
 *       untouched.</li>
 *   <li>The kernel page size is validated before converting the minfree
 *       values from kilobytes to pages; a failed {@code sysconf} would
 *       otherwise divide by zero or produce negative page counts.</li>
 *   <li>{@code mProcessListInstance} is now properly visible across
 *       threads — declared {@code volatile} to guarantee the writes done
 *       on the constructor hook thread are observed by the writeLmkd
 *       hook thread.</li>
 *   <li>{@code writeLmkd} runs for every oom_adj change on any thread, so
 *       it is hooked through {@link GateHook} (no shared per-call state),
 *       and each hook is installed in isolation.</li>
 * </ul>
 */
public final class OomLevelsOpt {
    private OomLevelsOpt() {
    }

    private static final String TAG = "OomLevelsOpt";

    /**
     * Legacy minfree discount. This does not disable or control PSI-based
     * lmkd decisions and is not a universal performance improvement.
     * AndroidCompat leaves this optional tuning disabled by default.
     */
    private static final int OOM_MIN_FREE_DISCOUNT = 3;

    /** lmkd protocol command id that carries the minfree table ({@code LMK_TARGET}). */
    private static final int LMK_TARGET = 0;

    /**
     * {@code sysconf} returns -1 when the query fails — guard before dividing.
     * Resolved lazily (not at class-init): a throwing static initializer
     * would surface as ExceptionInInitializerError inside
     * {@link #init()} and abort every common hook installed after it.
     */
    private static volatile int mPageSize = -1;

    private static int pageSize() {
        int size = mPageSize;
        if (size == -1) {
            synchronized (OomLevelsOpt.class) {
                if (mPageSize == -1) {
                    int sysconf;
                    try {
                        sysconf = (int) Os.sysconf(OsConstants._SC_PAGESIZE);
                    } catch (Throwable t) {
                        sysconf = 0;
                    }
                    mPageSize = sysconf > 0 ? sysconf : 4096;
                }
                size = mPageSize;
            }
        }
        return size;
    }

    private static final int BYTES_PER_KB = 1024;

    /** LMKD protocol: each (minfree, adj) pair is 8 bytes (two int32s). */
    private static final int LMKD_PAIR_BYTES = 8;

    /** Volatile: written from the ProcessList constructor hook, read from writeLmkd hook. */
    private static volatile Object mProcessListInstance;

    /** Guards {@link #DISCOUNT} — hooks run on several threads. */
    private static final Object mLock = new Object();

    private static final Discounter DISCOUNT = new Discounter();

    /** Log-spam guards: report the first rewrite / the first unexpected packet only. */
    private static final AtomicBoolean mLoggedRewrite = new AtomicBoolean();
    private static final AtomicBoolean mLoggedSkip = new AtomicBoolean();

    public static void init() {
        HookGuard.run(TAG, "ProcessList constructor", OomLevelsOpt::hookProcessListConstructor);
        HookGuard.run(TAG, "onLmkdConnect", OomLevelsOpt::hookLmkdConnect);
        HookGuard.run(TAG, "updateOomLevels", OomLevelsOpt::hookUpdateOomLevels);
        HookGuard.run(TAG, "writeLmkd", OomLevelsOpt::hookWriteLmkd);
    }

    private static void hookProcessListConstructor() {
        hookConstructor(ProcessList, new IHook() {
            @Override
            public void after() {
                mProcessListInstance = thisObject();
            }
        });
    }

    private static void hookLmkdConnect() {
        hookMethod(ProcessList, onLmkdConnect, java.io.OutputStream.class, new IHook() {
            @Override
            public void before() {
                ensureDiscountedMinFree(thisObject());
            }
        });
    }

    private static void hookUpdateOomLevels() {
        hookMethod(ProcessList, updateOomLevels, int.class, int.class, boolean.class, new IHook() {
            @Override
            public void after() {
                ensureDiscountedMinFree(thisObject());
            }
        });
    }

    private static void hookWriteLmkd() {
        Method writeLmkdMethod = findMethod(ProcessList, writeLmkd, ByteBuffer.class, ByteBuffer.class);
        GateHook.install(TAG, writeLmkdMethod, (method, self, args) -> {
            rewriteIfMinFreeTable(args);
            return GateHook.PROCEED;
        });
    }

    /**
     * {@code writeLmkd(ByteBuffer, ByteBuffer)} also carries every per-process
     * priority update, so the common case is "not the minfree table, return
     * immediately".
     */
    private static void rewriteIfMinFreeTable(Object[] args) {
        if (args == null || args.length == 0 || !(args[0] instanceof ByteBuffer packet)) return;
        Object processList = mProcessListInstance;
        if (processList == null) return;
        if (packet.limit() < Integer.BYTES || packet.getInt(0) != LMK_TARGET) return;
        int[] minFree = ensureDiscountedMinFree(processList);
        Object oomAdj = getField(processList, SystemField.mOomAdj);
        if (rewriteMinFreePacket(packet, minFree, oomAdj instanceof int[] adj ? adj : null, pageSize())) {
            if (mLoggedRewrite.compareAndSet(false, true)) {
                logD(TAG, "Rewrote the LMKD minfree table with the discounted values.");
            }
        } else if (mLoggedSkip.compareAndSet(false, true)) {
            logW(TAG, "Unexpected LMKD minfree packet layout (" + packet.limit()
                + " bytes), left untouched.");
        }
    }

    /**
     * Rewrite the minfree slots of an LMKD {@code LMK_TARGET} packet in place.
     *
     * <p>The packet layout is:</p>
     * <pre>
     *   int32  command (= LMK_TARGET)
     *   repeat: int32 minfree_pages, int32 oom_adj
     * </pre>
     *
     * <p>Only the {@code minfree_pages} slots are overwritten, with
     * {@code minFreeKb * 1024 / pageSize}. Absolute puts are used, so the
     * buffer's position, limit and byte order are left exactly as the
     * framework set them, and the {@code oom_adj} slots stay untouched. A
     * packet whose limit does not match {@code 4 + 8 * levels} is not the
     * table we know and is left alone.</p>
     *
     * @return {@code true} when the packet had the expected layout and was rewritten
     */
    static boolean rewriteMinFreePacket(ByteBuffer packet, int[] minFreeKb, int[] oomAdj, int pageSize) {
        if (packet == null || minFreeKb == null || oomAdj == null || pageSize <= 0) return false;
        int levels = minFreeKb.length;
        if (levels == 0 || levels != oomAdj.length || packet.isReadOnly()) return false;
        if (packet.limit() != Integer.BYTES + levels * LMKD_PAIR_BYTES) return false;
        for (int i = 0; i < levels; i++) {
            long pages = (long) minFreeKb[i] * BYTES_PER_KB / pageSize;
            packet.putInt(Integer.BYTES + i * LMKD_PAIR_BYTES, (int) Math.min(pages, Integer.MAX_VALUE));
        }
        return true;
    }

    /**
     * Apply the discount factor to {@code mOomMinFree} and write the result
     * back into the field — but only once per fresh array. Repeated calls
     * with an unchanged field (the hook fires from three different code
     * paths) return the cached result instead of dividing the values again.
     *
     * @return the discounted array, or {@code null} if the field is absent.
     */
    private static int[] ensureDiscountedMinFree(Object pl) {
        if (pl == null) return null;
        Object field = getField(pl, SystemField.mOomMinFree);
        if (!(field instanceof int[] current)) return null;
        synchronized (mLock) {
            int[] replacement = DISCOUNT.discountIfFresh(current);
            if (replacement != null) setField(pl, SystemField.mOomMinFree, replacement);
            return DISCOUNT.lastDiscounted();
        }
    }

    /**
     * Pure predicate: does {@code current} look like the discounted output
     * we produced earlier (as opposed to fresh values from the framework)?
     * Package-private so unit tests can exercise the state machine without
     * hooking anything.
     */
    static boolean isAlreadyDiscounted(int[] current, int[] lastSource, int[] lastDiscounted) {
        if (current == null || lastDiscounted == null) return false;
        if (current.length != lastDiscounted.length) return false;
        if (!Arrays.equals(current, lastDiscounted)) return false;
        // Coincidence guard: a freshly recomputed source array could happen
        // to be identical to our previous output; in that case recompute so
        // the write-through stays correct.
        return lastSource == null || !Arrays.equals(current, lastSource);
    }

    /** Test hook — exposed so unit tests can verify the discount algorithm. */
    static int[] applyDiscount(int[] input) {
        return Arrays.stream(input).map(v -> v == 0 ? 0 : v / OOM_MIN_FREE_DISCOUNT).toArray();
    }

    /**
     * Remembers the last table we saw and produced. Not thread-safe by itself:
     * callers serialise on {@link #mLock}.
     */
    static final class Discounter {
        private int[] lastSource;
        private int[] lastDiscounted;

        /**
         * @return {@code null} when {@code current} is already our own output
         * (nothing to write back), otherwise the discounted replacement the
         * caller must install as the new field value
         */
        int[] discountIfFresh(int[] current) {
            if (isAlreadyDiscounted(current, lastSource, lastDiscounted)) return null;
            int[] discounted = applyDiscount(current);
            // Private copies on purpose. The array we install becomes the
            // framework's mOomMinFree field, and the framework updates that
            // field in place on a display change; remembering the installed
            // instance itself would make those fresh values compare equal to
            // "our output" and skip the discount.
            lastSource = current.clone();
            lastDiscounted = discounted.clone();
            return discounted;
        }

        /** The discounted table produced most recently, or {@code null} before the first one. */
        int[] lastDiscounted() {
            return lastDiscounted;
        }
    }
}
