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
