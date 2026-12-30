-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature,SourceFile,LineNumberTable,MethodParameters,RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault

# App models, config, serialization, services and repositories
-keep class com.example.mikayala.BuildConfig { *; }
-keep class com.example.mikayala.data.model.** { *; }
-keep class com.example.mikayala.data.SupabaseService$PresencePayload { *; }
-keep class com.example.mikayala.data.repository.MikayalaRepository$PendingCoupleItem { *; }
-keep class com.example.mikayala.util.ScheduledMessage { *; }
-keep class com.example.mikayala.util.ScheduledMessage$$serializer { *; }
-keep class com.example.mikayala.services.** { *; }
-keep class com.example.mikayala.call.** { *; }
-keep class com.example.mikayala.util.LoveTimeReceiver { *; }
-keep class com.example.mikayala.data.UiPreferencesStore { *; }
-keep class com.example.mikayala.util.E2ECrypto { *; }
-keep class com.example.mikayala.util.AppIconManager { *; }
-keep class com.example.mikayala.util.NotificationHelper { *; }
-keep class com.example.mikayala.util.NotificationPrefs { *; }

# Keep all kotlinx.serialization generated serializers & Companions across app & SDKs
-keep,includedescriptorclasses class **$$serializer { *; }
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class kotlinx.serialization.** { *; }

# Supabase 3.x (Auth, Postgrest, Realtime, Storage) & Multiplatform Settings
-keep class io.github.jan.supabase.** { *; }
-keep class com.russhwolf.settings.** { *; }
-keep class io.github.jan.tennert.** { *; }
-dontwarn io.github.jan.supabase.**
-dontwarn com.russhwolf.**

# Ktor 3.x (HTTP engines, ContentNegotiation, ServiceLoader plugins)
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**

# Coroutines & ServiceLoader main dispatcher
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keep class kotlinx.coroutines.android.** { *; }
-dontwarn kotlinx.coroutines.**

# OkHttp / Okio
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

# Firebase Messaging & Google Play Services (Nearby, MLKit)
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**
-dontwarn com.google.mlkit.**

# AndroidX WorkManager, Biometric, Emoji2, CameraX, Media3, Coil
-keep class androidx.work.** { *; }
-keep class * extends androidx.work.Worker
-keep class * extends androidx.work.ListenableWorker
-keep class androidx.biometric.** { *; }
-keep class androidx.emoji2.** { *; }
-keep class androidx.camera.** { *; }
-keep class androidx.media3.** { *; }
# Coil & décodeur WebP animé (Android 7–8)
-keep class coil.** { *; }
-keep class com.github.penfeizhou.animation.** { *; }
-dontwarn com.github.penfeizhou.animation.**

# WebRTC est appelé depuis du code natif
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Preserve generic Kotlin metadata & reflection used by Supabase/Ktor/Compose
-keep class kotlin.Metadata { *; }
-keep class kotlin.jvm.internal.** { *; }

# Suppress harmless warnings from transitive JVM-only references
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn kotlinx.atomicfu.**
-dontwarn java.lang.invoke.StringConcatFactory
-dontwarn sun.misc.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
