package com.hchen.collect;

import com.google.auto.service.AutoService;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.Messager;
import javax.annotation.processing.Processor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Annotation processor that turns every class tagged with
 * {@link HookEntrance} into a row in the generated
 * {@code com.hchen.appretention.hook.EntranceMap} registry.
 *
 * <h3>Robustness changes versus the original implementation</h3>
 * <ul>
 *   <li><b>Deterministic ordering</b>: entries are sorted by fully-qualified
 *       class name. The original used {@link java.util.HashMap} iteration
 *       which is non-deterministic and produced different generated source
 *       on every clean build, breaking incremental compilation and cache
 *       hit-rate.</li>
 *   <li><b>Two-phase generation</b>: we only write the file on the final
 *       round ({@link RoundEnvironment#processingOver()}). The original
 *       used an {@code isProcessed} flag which broke incremental builds
 *       when a second round arrived with new classes.</li>
 *   <li><b>Error reporting via Messager</b> instead of throwing
 *       {@link RuntimeException}. The original threw inside the
 *       annotation-processing Filer, which silently swallowed the error
 *       on some JDK versions.</li>
 *   <li><b>Constant map</b>: the generated {@code EntranceMap.get()} now
 *       returns a single static-final instance instead of allocating a
 *       new HashMap on every call (which {@code HookInit.onLoadPackage}
 *       does for every loaded package).</li>
 * </ul>
 */
@AutoService(Processor.class)
@SupportedAnnotationTypes("com.hchen.collect.HookEntrance")
public final class HookProcessor extends AbstractProcessor {

    /** Entries gathered across rounds — flushed when {@link #processingOver()}. */
    private final List<EntranceRecord> collected = new ArrayList<>();

    /** Guards against writing the registry more than once per compilation. */
    private boolean written = false;

    /** Number of entries contained in the registry when it was written. */
    private int writtenCount = 0;

    @Override
    public SourceVersion getSupportedSourceVersion() {
        // Support whatever JDK the compiler runs on. The app build forks
        // javac from a JDK 21 installation, and a hard-coded RELEASE_17
        // made javac print a "supported source version ... less than
        // -source '21'" warning on every build.
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        // Collect from every round — incremental compilation may discover
        // new annotated classes across multiple rounds. Re-reported elements
        // (possible when a later round re-scans previously compiled sources)
        // are deduped by fully-qualified class name below, so the generated
        // registry stays identical regardless of how many rounds ran.
        for (Element element : roundEnv.getElementsAnnotatedWith(HookEntrance.class)) {
            if (!(element instanceof TypeElement typeElement)) continue;
            // getQualifiedName() never returns null (it throws instead), so
            // the only meaningful check is emptiness.
            String fullClassName = typeElement.getQualifiedName().toString();
            if (fullClassName.isEmpty()) {
                processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR,
                    "HookEntrance: empty qualified name for " + element, element);
                continue;
            }
            if (indexOfCollected(fullClassName) >= 0) continue;
            HookEntrance he = element.getAnnotation(HookEntrance.class);
            collected.add(new EntranceRecord(
                fullClassName,
                he.targetBrand(),
                he.targetPackage(),
                he.targetSdks(),
                he.targetOS(),
                he.isHyperOS(),
                he.downward(),
                he.upward()
            ));
        }

        // Write as soon as the first annotated classes are known. Writing on
        // processingOver() (as the original implementation did) produces a
        // source file that Gradle's javac invocation never compiles in the
        // same run, so references to EntranceMap fail with "cannot find
        // symbol" and the build never converges. Emitting in an early round
        // lets javac parse the generated file in a later round and compile
        // it together with the rest of the sources.
        if (!written && !collected.isEmpty()) {
            writeEntranceMap();
            written = true;
        } else if (!written && roundEnv.processingOver()) {
            // No @HookEntrance classes at all — still emit an empty registry
            // because HookInit unconditionally imports EntranceMap.
            writeEntranceMap();
            written = true;
        } else if (written && collected.size() > writtenCount && roundEnv.processingOver()) {
            // The Filer refuses to overwrite an existing source file, so
            // entries discovered after the first write cannot be merged into
            // the registry. In practice every @HookEntrance class is an
            // original source file (round 1), but warn loudly rather than
            // silently dropping such entries. (Later rounds DO re-report the
            // already-collected elements; the dedupe above keeps them out,
            // so only a GROWTH beyond writtenCount is a real problem.)
            processingEnv.getMessager().printMessage(Diagnostic.Kind.WARNING,
                "HookEntrance: " + (collected.size() - writtenCount)
                    + " classes discovered after EntranceMap was written; "
                    + "they are missing from the generated registry. "
                    + "Perform a clean build to regenerate it.");
        }
        return true;
    }

    private static String javaLiteral(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t");
    }

    private int indexOfCollected(String className) {
        for (int i = 0; i < collected.size(); i++) {
            if (collected.get(i).className().equals(className)) return i;
        }
        return -1;
    }

    private void writeEntranceMap() {
        // Sort for reproducible builds.
        writtenCount = collected.size();
        List<EntranceRecord> sorted = new ArrayList<>(collected);
        sorted.sort(Comparator.comparing(e -> e.className));

        Messager messager = processingEnv.getMessager();
        try (Writer writer = processingEnv.getFiler()
            .createSourceFile("com.hchen.appretention.hook.EntranceMap")
            .openWriter()) {
            writer.write("""
                package com.hchen.appretention.hook;
                import java.util.LinkedHashMap;
                import java.util.Map;
                /**
                 * Auto-generated by {@link com.hchen.collect.HookProcessor}.
                 * Do not edit by hand — annotate your hook class with
                 * {@code @HookEntrance} instead.
                 */
                public final class EntranceMap {
                    public final String mTargetBrand;
                    public final String mTargetPackage;
                    public final int[] mTargetSdks;
                    public final float mTargetOS;
                    public final boolean mDownward;
                    public final boolean mUpward;
                    public final boolean isHyperOS;
                    private EntranceMap(String targetBrand, String targetPackage,
                                       int[] targetSdks, float targetOS,
                                       boolean isHyperOS, boolean downward, boolean upward) {
                        this.mTargetBrand = targetBrand;
                        this.mTargetPackage = targetPackage;
                        this.mTargetSdks = targetSdks == null ? new int[0] : targetSdks.clone();
                        this.mTargetOS = targetOS;
                        this.isHyperOS = isHyperOS;
                        this.mDownward = downward;
                        this.mUpward = upward;
                    }
                    private static final Map<String, EntranceMap> REGISTRY = buildRegistry();
                    private static Map<String, EntranceMap> buildRegistry() {
                        Map<String, EntranceMap> map = new LinkedHashMap<>();
                """);
            for (EntranceRecord r : sorted) {
                String sdks = Arrays.toString(r.targetSdks)
                    .replace("[", "").replace("]", "");
                writer.write("        map.put(\"" + javaLiteral(r.className) + "\", new EntranceMap(\""
                    + javaLiteral(r.targetBrand) + "\", \"" + javaLiteral(r.targetPackage) + "\", new int[]{"
                    + sdks + "}, " + Float.toString(r.targetOS) + "f, " + r.isHyperOS + ", "
                    + r.downward + ", " + r.upward + "));\n");
            }
            writer.write("""
                        return java.util.Collections.unmodifiableMap(map);
                    }
                    /** Immutable registry snapshot. */
                    public static Map<String, EntranceMap> get() {
                        return REGISTRY;
                    }
                }
                """);
            messager.printMessage(Diagnostic.Kind.NOTE,
                "AppRetention: generated EntranceMap with " + sorted.size() + " entries");
        } catch (IOException e) {
            messager.printMessage(Diagnostic.Kind.ERROR,
                "HookEntrance: failed to write EntranceMap: " + e);
        }
    }

    /** Internal record of one {@link HookEntrance} annotation's data. */
    private record EntranceRecord(
        String className,
        String targetBrand,
        String targetPackage,
        int[] targetSdks,
        float targetOS,
        boolean isHyperOS,
        boolean downward,
        boolean upward
    ) {
    }
}
