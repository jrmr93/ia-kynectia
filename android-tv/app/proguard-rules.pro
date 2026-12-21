# Kynectia TV - Reglas R8 / ProGuard para reducir RAM y acelerar arranque en Android TV

# Mantener modelos Kotlinx Serialization y DTOs de red
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keep,includedescriptorclasses class com.kynectia.tv.data.** { *; }
-keepclassmembers class com.kynectia.tv.data.** {
    *** Companion;
}
-keepclassmembers class com.kynectia.tv.data.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class com.kynectia.tv.data.**$* {
    *** INSTANCE;
}

# Servicios y componentes declarados en AndroidManifest
-keep class com.kynectia.tv.MainActivity { *; }
-keep class com.kynectia.tv.music.TvMusicListenerService { *; }
-keep class com.kynectia.tv.music.TvKeepAliveService { *; }
-keep class com.kynectia.tv.music.TvBluetoothAudioManager { *; }

# Retrofit & OkHttp
-keepattributes Signature, Exceptions
-keep class retrofit2.** { *; }
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement

# Kotlinx Serialization
-keep,includedescriptorclasses class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-dontwarn kotlinx.serialization.**

# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# ZXing QR
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
