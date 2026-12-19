# ---- Saturn release rules (safe mode) ----
# Release crashed on launch after R8 got aggressive. Everything in the app's own package is kept
# unobfuscated (JNI, enums, Room, DataStore, Media3 service, widget, Compose state classes).
# Libraries are still shrunk, so the APK stays lean.
-keep class com.saturn.player.** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclasseswithmembernames class * {
    native <methods>;
}

# Room, kept explicitly in case consumer rules are skipped
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }

# Media3 session service
-keep class androidx.media3.session.** { *; }
-keep class androidx.media3.common.** { *; }
-dontwarn androidx.media3.**
-dontwarn com.google.common.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# Coroutines / DataStore
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**
-keep class androidx.datastore.** { *; }

# Readable crash traces
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,*Annotation*,Kotlin*

# Strip only verbose/debug logging (warnings and errors stay so crashes are visible)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
