# Keep Kotlinx Serialization models used for Sahfee REST API v1 & SAHFEE:v1 JPEG COM receipts
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class tech.sahfee.android.data.**$$serializer { *; }
-keepclassmembers class tech.sahfee.android.data.** {
    *** Companion;
}
-keepclasseswithmembers class tech.sahfee.android.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
