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

# Keep Kotlinx Serialization models used for zero-knowledge encrypted vault sync/restore
-keep,includedescriptorclasses class tech.sahfee.android.crypto.**$$serializer { *; }
-keepclassmembers class tech.sahfee.android.crypto.** {
    *** Companion;
}
-keepclasseswithmembers class tech.sahfee.android.crypto.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Compile-time-only ErrorProne annotations referenced by Tink (via androidx.security:security-crypto)
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
