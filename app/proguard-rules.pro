# Keep kotlinx.serialization generated serializers and Companion metadata
-keepattributes *Annotation*, InnerClasses
-keepattributes Signature
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# MED-18: target only @Serializable classes instead of blanket app.pixelmark.hylo.** keeps
# so R8 can shrink unused UI/ViewModel/helper classes and their Companions.
-if @kotlinx.serialization.Serializable class app.pixelmark.hylo.**
-keep,includedescriptorclasses class <1>$$serializer { *; }
-if @kotlinx.serialization.Serializable class app.pixelmark.hylo.**
-keepclassmembers class <1> {
    *** Companion;
}
-if @kotlinx.serialization.Serializable class app.pixelmark.hylo.**
-keepclasseswithmembers class <1> {
    kotlinx.serialization.KSerializer serializer(...);
}
