# Keep kotlinx.serialization models intact
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.landocr.model.**$$serializer { *; }
-keepclassmembers class com.landocr.model.** {
    *** Companion;
}
