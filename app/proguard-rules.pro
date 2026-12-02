# Preserve line numbers and source file names for crash diagnostics
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

# Native JNI bridges (libmpv, libass-android, Jellyfin Media3 FFmpeg)
-keep class dev.jdtech.mpv.** { *; }
-keep class io.github.peerless2012.ass.** { *; }
-keep class org.jellyfin.media3.** { *; }

# Media3 reflection-loaded renderers & decoders
-keep class androidx.media3.decoder.** { *; }
-keep class androidx.media3.exoplayer.** { *; }

# SMBJ (reflection & crypto providers)
-keep class com.hierynomus.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.security.auth.**
-dontwarn java.lang.management.**
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**

# Kotlinx Serialization models & update payloads
-keep @kotlinx.serialization.Serializable class io.github.cinevault.player.** { *; }
-keepclassmembers class io.github.cinevault.player.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.cinevault.player.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room Database & Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class io.github.cinevault.player.data.local.** { *; }

# OkHttp / Okio optional runtime integrations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
