package com.hchen.appretention;
import static com.hchen.appretention.log.AppRetentionXposedLog.logENoSave;
import android.os.Build;
import androidx.annotation.NonNull;
import com.hchen.appretention.hook.EntranceMap;
import com.hchen.appretention.hook.util.CapabilityHooks;
import com.hchen.appretention.log.SaveLog;
import com.hchen.hooktool.HCBase;
import com.hchen.hooktool.HCEntrance;
import com.hchen.hooktool.HCInit;
import com.hchen.hooktool.utils.DeviceTool;
import com.hchen.hooktool.utils.SystemPropTool;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.Map;
import java.util.function.BiConsumer;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Main entrance for the Xposed module.
 *
 * <p>The {@code HookProcessor} annotation processor generates
 * {@link EntranceMap} at compile time as an immutable registry of
 * {@code @HookEntrance}-tagged hook classes. This class is the runtime
 * dispatcher: for every package load event it iterates the registry and
 * instantiates every hook class whose brand / SDK / OS-version filters
 * match the current device.</p>
 *
 * <h3>Routing rules</h3>
 * <ol>
 *   <li><b>Package match</b> — the hook's {@code targetPackage} must
 *       equal the loaded package name.</li>
 *   <li><b>Brand match</b> — if the hook's brand is not {@code "Any"},
 *       {@link CapabilityHooks#matchesBrand(String, String, String)} must
 *       match Build.BRAND or Build.MANUFACTURER. Redmi and POCO are included
 *       in the Xiaomi family; names are case-insensitive.</li>
 *   <li><b>SDK match</b> — if the hook's {@code targetSdks} is non-empty
 *       and the first element is not {@code 0}, at least one entry must
 *       match the running Android version. When no entry matches, the
 *       {@code upward} / {@code downward} modifiers widen the filter
 *       (device SDK ≥ smallest / ≤ largest target) for every brand.</li>
 *   <li><b>OS-version match</b> — only for Xiaomi. Distinguishes MIUI vs
 *       HyperOS via the {@code isHyperOS} flag and applies the
 *       {@code upward}/{@code downward} modifiers.</li>
 * </ol>
 */
public class HookInit extends HCEntrance {
    private static final String TAG = "AppRetention";
    private static final String PROP_LOG_DEBUG = "persist.hchen.log.debug";

    /** Cached snapshot of the generated registry (immutable, single alloc). */
    private static volatile Map<String, EntranceMap> cachedMap = null;

    @NonNull
    @Override
    public HCInit.BasicData initHC(@NonNull HCInit.BasicData basicData) {
        return basicData
            .setTag(TAG)
            .setModulePackageName(BuildConfig.APPLICATION_ID)
            .setLogLevel(logLevel())
            .setLogExpandPath("com.hchen.appretention.hook");
    }

    /**
     * Debug logging is opt-in. Every log line is also persisted and shipped
     * to system_server by broadcast, and an unconditional {@code LOG_D} made
     * the kill / trim / adj hooks pay for that on every pass of a release
     * build. Debug builds keep {@code LOG_D}; on a release build set
     * {@code persist.hchen.log.debug=true} to get it back.
     */
    private static int logLevel() {
        boolean debug = BuildConfig.DEBUG;
        try {
            debug = SystemPropTool.getProp(PROP_LOG_DEBUG, debug);
        } catch (Throwable ignored) {
            // keep the build-type default
        }
        return debug ? HCInit.LOG_D : HCInit.LOG_I;
    }

    @Override
    public void onLoadPackage(@NonNull XC_LoadPackage.LoadPackageParam loadPackageParam) {
        if (!CapabilityHooks.supportedSdk(Build.VERSION.SDK_INT)) return;
        Map<String, EntranceMap> registry = cachedMap;
        if (registry == null) {
            synchronized (HookInit.class) {
                registry = cachedMap;
                if (registry == null) {
                    registry = EntranceMap.get();
                    cachedMap = registry;
                }
            }
        }
        // Publish the target package to the HookTool runtime once, before
        // dispatching — the original called it inside the per-class loop.
        HCInit.initLoadPackageParam(loadPackageParam);
        registry.forEach(new BiConsumer<>() {
            @Override
            public void accept(String className, EntranceMap entranceMap) {
                if (!entranceMap.mTargetPackage.equals(loadPackageParam.packageName)) return;

                String brand = normaliseBrand(entranceMap.mTargetBrand);
                if (!CapabilityHooks.matchesBrand(brand, Build.MANUFACTURER, Build.BRAND)) return;

                if (entranceMap.mTargetSdks != null
                    && entranceMap.mTargetSdks.length > 0
                    && entranceMap.mTargetSdks[0] != 0) {
                    boolean exactMatch = Arrays.stream(entranceMap.mTargetSdks)
                        .anyMatch(sdk -> sdk == Build.VERSION.SDK_INT);
                    if (!exactMatch) {
                        // downward / upward modifiers used to be evaluated
                        // only inside the Xiaomi branch below, so e.g.
                        // AndroidDef (targetSdks = {30}, downward = true,
                        // brand "Any") never loaded on the SDK 29 devices it
                        // exists for, and an upward hook matched nothing.
                        if (!entranceMap.mUpward && !entranceMap.mDownward) return;
                        int sdk = Build.VERSION.SDK_INT;
                        int minSdk = Integer.MAX_VALUE;
                        int maxSdk = Integer.MIN_VALUE;
                        for (int target : entranceMap.mTargetSdks) {
                            minSdk = Math.min(minSdk, target);
                            maxSdk = Math.max(maxSdk, target);
                        }
                        if (minSdk == Integer.MAX_VALUE || maxSdk == Integer.MIN_VALUE) return;
                        if (entranceMap.mUpward && sdk < minSdk) return;
                        if (entranceMap.mDownward && sdk > maxSdk) return;
                    }
                }

                // Preserve legacy annotation filters for custom extensions.
                // XiaomiRetention deliberately leaves targetOS unset and
                // validates actual framework capabilities on MIUI/HyperOS.
                if ("Xiaomi".equalsIgnoreCase(brand)) {
                    if (entranceMap.mTargetOS != -1) {
                        if (entranceMap.isHyperOS) {
                            float version = DeviceTool.getHyperOSVersion();
                            if (version <= 0f) return;
                            if (!DeviceTool.isHyperOSVersion(entranceMap.mTargetOS)
                                && !entranceMap.mUpward && !entranceMap.mDownward) return;
                            if (entranceMap.mUpward && !(version >= entranceMap.mTargetOS)) return;
                            if (entranceMap.mDownward && !(version <= entranceMap.mTargetOS)) return;
                        } else if (DeviceTool.getMiuiVersion() != 0f) {
                            float version = DeviceTool.getMiuiVersion();
                            if (!DeviceTool.isMiuiVersion(entranceMap.mTargetOS)
                                && !entranceMap.mUpward && !entranceMap.mDownward) return;
                            if (entranceMap.mUpward && !(version >= entranceMap.mTargetOS)) return;
                            if (entranceMap.mDownward && !(version <= entranceMap.mTargetOS)) return;
                        } else {
                            return;
                        }
                    }
                }
                if ("samsung".equalsIgnoreCase(brand)) {
                    if (!isEnableOneUi()) return;
                }

                try {
                    Class<?> hookClass = getClass().getClassLoader().loadClass(className);
                    HCBase hcBase = (HCBase) hookClass.getDeclaredConstructor().newInstance();
                    SaveLog.initLogToFile(hcBase.TAG);
                    hcBase.onLoadPackage();
                } catch (ClassNotFoundException | NoSuchMethodException |
                         IllegalAccessException |
                         InstantiationException | InvocationTargetException e) {
                    logENoSave(TAG, "Failed to load hook class: " + className, e);
                } catch (Throwable t) {
                    // Last-resort catch: in a hook we must never propagate
                    // Errors up to the host's Xposed loader.
                    logENoSave(TAG, "Unexpected failure loading hook class: " + className, t);
                }
            }
        });
    }

    /**
     * Brand tokens are trimmed here; every comparison against a concrete
     * brand is case-insensitive ({@code equalsIgnoreCase}), so the
     * {@code "samsung"} used by
     * {@link com.hchen.appretention.hook.samsung.OneUi} matches the
     * {@code "Samsung"} / {@code "SAMSUNG"} tokens produced by
     * {@link DeviceTool#isRightRom(String)}.
     */
    private static String normaliseBrand(String brand) {
        if (brand == null) return "Any";
        return brand.trim();
    }

    /**
     * OneUI hooks are opt-out, like every other feature switch in the
     * module. The default used to be {@code false}, which meant a Samsung
     * device ran the module with <em>none</em> of the OneUI hooks installed —
     * the property was never written anywhere, so the feature was dead by
     * default.
     */
    private boolean isEnableOneUi() {
        return SystemPropTool.getProp("persist.hchen.oneui.enable", true);
    }
}
