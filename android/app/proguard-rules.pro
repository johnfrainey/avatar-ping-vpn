# Preserve gomobile-generated Xray-core bindings and JNI callbacks
-keep class xraybridge.** { *; }
-keep class go.** { *; }
-keep class hev.htproxy.TProxyService { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Preserve kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.avatarping.core.model.**$$serializer { *; }
-keepclassmembers class com.avatarping.core.model.** {
    *** Companion;
}
