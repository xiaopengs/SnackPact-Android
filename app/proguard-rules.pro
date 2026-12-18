# SnackPact ProGuard / R8 规则

# --- Kotlinx Serialization（Supabase DTO / JsonObject） ---
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.snackpact.**$$serializer { *; }
-keepclassmembers class com.snackpact.** {
    *** Companion;
}
-keepclasseswithmembers class com.snackpact.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# --- Ktor / Supabase-kt ---
-dontwarn io.ktor.**
-dontwarn io.github.jan.supabase.**
-keep class io.github.jan.supabase.** { *; }
-keep class io.ktor.client.** { *; }

# --- Hilt / Dagger 由 AGP 与库自带规则处理 ---
