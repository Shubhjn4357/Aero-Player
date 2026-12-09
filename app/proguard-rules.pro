# Add project specific ProGuard / R8 rules here.

# Preserve source file and line numbers for readable release crash stack traces
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep LibVLC classes and native JNI methods intact to prevent JNI_ERR
-keep class org.videolan.libvlc.** { *; }
-keep interface org.videolan.libvlc.** { *; }
-dontwarn org.videolan.libvlc.**

# Keep Media3 / ExoPlayer & Jellyfin FFmpeg JNI decoder classes and renderers
-keep class androidx.media3.** { *; }
-keep interface androidx.media3.** { *; }
-keep class org.jellyfin.media3.** { *; }
-dontwarn androidx.media3.**
-dontwarn org.jellyfin.media3.**

# Keep Room Database entities, DAOs, and generated implementations
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class com.emptysol.aeroplayer.data.database.** { *; }

# Keep Moshi / Retrofit models and generated adapters
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class * extends com.squareup.moshi.JsonAdapter { *; }
-keep class com.emptysol.aeroplayer.data.remote.** { *; }
-dontwarn com.squareup.moshi.**
-dontwarn retrofit2.**
-dontwarn okhttp3.**

# Keep BroadcastReceivers, Services, and application entry points
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
