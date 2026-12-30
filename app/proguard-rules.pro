-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature,SourceFile,LineNumberTable
-keep class com.example.mikayala.data.model.** { *; }
-keep class com.example.mikayala.BuildConfig { *; }
-keep class com.example.mikayala.util.ScheduledMessage { *; }
-keep class com.example.mikayala.util.ScheduledMessage$$serializer { *; }

# kotlinx.serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.example.mikayala.**$$serializer { *; }
-keepclassmembers class com.example.mikayala.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.mikayala.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# WebRTC est appelé depuis du code natif
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn kotlinx.atomicfu.**
-dontwarn java.lang.invoke.StringConcatFactory
