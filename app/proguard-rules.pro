-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod
# Keep Room entities and databases
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.
# Keep Gson models and config models
-keep class com.example.voiceassistant.ai. { *; }
-keep class com.example.voiceassistant.config.** { *; }
-keep class com.example.voiceassistant.macro.** { *; }
-keep class com.example.voiceassistant.chat.** { *; }
# Keep Accessibility & Recognition services
-keep public class * extends android.accessibilityservice.AccessibilityService
-keep public class * extends android.speech.RecognitionService
# Shizuku & ML Kit
-dontwarn rikka.shizuku.
-keep class rikka.shizuku. { *; }
-dontwarn com.google.mlkit.**
-keep class com.google.mlkit. { *; }
# OkHttp
-dontwarn okhttp3.
-dontwarn okio.
