package com.snackpact.core.network

/**
 * 通用 Supabase 连接配置模型，可从 BuildConfig / local.properties 注入。
 */
data class SupabaseConfig(
    val url: String,
    val anonKey: String
) {
    val isConfigured: Boolean
        get() = url.startsWith("https://") && anonKey.isNotBlank()
}
