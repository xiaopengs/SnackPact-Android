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

# --- Tesseract4Android（JNI 按 "Java_包名_类名_方法名" 静态绑定） ---
# 类名或 native 方法名被 R8 重命名会导致真机 OCR 抛出 UnsatisfiedLinkError，必须完整保留。
-keep class com.googlecode.tesseract.android.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# --- Hilt / Dagger 由 AGP 与库自带规则处理 ---
