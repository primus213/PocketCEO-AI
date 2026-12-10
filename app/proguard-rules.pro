# PocketCEO AI ProGuard / R8 Release Rules

# Preserve original Kotlin source file names, line numbers, and debug attributes for symbolized stacktraces
-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*,InnerClasses,EnclosingMethod,Exceptions

# Keep class/method debug symbols for app crash diagnostics
-keep class com.example.PocketCeoApplication { *; }
-keep class com.example.MainActivity { *; }
-keep class com.example.security.CrashDiagnosticLogger { *; }
-keepclassmembers class com.example.** { *; }

# Preserve @Keep annotations and Firestore deserialization models
-keep class androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class com.example.data.model.** { *; }

# Preserve Room entities and DAO generated classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }

# Preserve Moshi / OkHttp / Retrofit
-dontwarn okhttp3.**
-dontwarn okio.**
