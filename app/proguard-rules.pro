# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Room Database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# CameraX & Media3
-keep class androidx.camera.** { *; }
-keep class androidx.media3.** { *; }

# Keystore Security & Data Models
-keep class com.example.data.** { *; }
-keep class com.example.security.** { *; }

# Kotlin Coroutines
-keepattributes *Annotation*, InnerClasses, EnclosingMethod
-dontwarn kotlinx.coroutines.**
