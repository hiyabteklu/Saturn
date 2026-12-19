# Keep native JNI entry points and Saturn engine wrapper
-keep class com.saturn.player.NativeEngine { *; }
-keep class com.saturn.player.NativeEngine$* { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Room entities & DAOs
-keep class com.saturn.player.data.** { *; }

# Keep Media3 session service & notification symbols
-keep class com.saturn.player.service.PlaybackService { *; }
-keep class com.saturn.player.widget.SaturnWidgetProvider { *; }
-dontwarn androidx.media3.**
-dontwarn com.google.common.**

# ---- Release hardening / size ----
# Readable crash traces without shipping real source file names
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*
-renamesourcefileattribute SourceFile

# Flatten and shrink class/package names
-allowaccessmodification
-repackageclasses ''

# Strip verbose/debug/info logging from release (warnings and errors stay)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Strip Kotlin parameter null-check boilerplate
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNull(...);
    public static void checkNotNullParameter(...);
    public static void checkNotNullExpressionValue(...);
    public static void checkParameterIsNotNull(...);
    public static void checkExpressionValueIsNotNull(...);
}
