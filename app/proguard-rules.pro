# Keep kotlinx.serialization generated serializers and Companion metadata
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class app.pixelmark.hylo.**$$serializer { *; }
-keepclassmembers class app.pixelmark.hylo.** {
    *** Companion;
}
-keepclasseswithmembers class app.pixelmark.hylo.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class app.pixelmark.hylo.** implements kotlinx.serialization.KSerializer { *; }
