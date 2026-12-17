# MakaySave - R8 (boyut + sideload kararliligi)

-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*

# Gson (R8)
-keep class com.google.gson.** { *; }
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keepclassmembers,allowobfuscation class * {
  @com.google.gson.annotations.SerializedName <fields>;
}

# Gson ile serilestirilen veri modelleri
-keep class com.makay.save.data.model.** { *; }
-keep class com.makay.save.data.**$* { *; }

# WorkManager
-keep class * extends androidx.work.Worker
-keep class * extends androidx.work.CoroutineWorker
-keep class com.makay.save.worker.** { *; }

# Manifest bilesenleri
-keep class com.makay.save.MakaySaveApplication { *; }
-keep class com.makay.save.MainActivity { *; }

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Jsoup
-dontwarn org.jsoup.**

# Tink / security-crypto
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn javax.annotation.concurrent.**
-dontwarn androidx.security.crypto.**
-keep class androidx.security.crypto.** { *; }

# Media3 / ExoPlayer
-dontwarn androidx.media3.**

# Compose
-dontwarn androidx.compose.**
-keep class androidx.compose.runtime.** { *; }

# Kotlin
-dontwarn kotlin.**
-keep class kotlin.Metadata { *; }

-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
