# ---------------------------------------------------------------------------
# AppRetention - ProGuard / R8 rules
# ---------------------------------------------------------------------------

# Preserve the Xposed entry point. It is referenced by name from
# assets/xposed_init and must not be renamed or removed.
-keep class com.hchen.appretention.HookInit {
    public <init>();
    public *** initHC(...);
    public void onLoadPackage(...);
}

# Every hook class extends HCBase and is instantiated reflectively by HookInit
# via getClass().getClassLoader().loadClass(name).newInstance(). They MUST
# retain their original class names and an accessible no-arg constructor.
-keep @com.hchen.collect.HookEntrance class * {
    public <init>();
}
-keep class com.hchen.appretention.hook.** {
    public <init>();
}

# The generated EntranceMap is referenced reflectively by name.
-keep class com.hchen.appretention.hook.EntranceMap { *; }

# HookTool framework — keep the public surface intact.
-keep class com.hchen.hooktool.** { *; }

# Parcelable creators must not be renamed — they are looked up by field name.
-keepclassmembers class * implements android.os.Parcelable {
    public static ** CREATOR;
}

# LogContentData is parcelled across processes via broadcast; preserve its
# field names so Parcel reads/writes stay in sync.
-keepclassmembers class com.hchen.appretention.log.SaveLog$LogContentData {
    <fields>;
}

# Suppress warnings for reflection on hidden APIs.
-dontwarn de.robv.android.xposed.**

# Keep annotations so compile-time-only processors can still match.
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,
                Signature,InnerClasses,EnclosingMethod,*Annotation*,Exceptions

# No obfuscation — module is tiny and being able to read stack traces from
# end-user devices is more valuable than the ~50 KB savings.
-dontobfuscate

# Allow R8 to inline the small framework helpers but never strip the public
# HCBase overrides.
-keepclassmembers class * extends com.hchen.hooktool.HCBase {
    @androidx.annotation.Keep *;
}
