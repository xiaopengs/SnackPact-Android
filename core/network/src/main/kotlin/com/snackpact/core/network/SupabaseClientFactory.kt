package com.snackpact.core.network

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime

/**
 * 通用可复用 SupabaseClient 工厂。
 * 在任何使用 Supabase 的 Kotlin / Android 项目中直接复用即可。
 */
object SupabaseClientFactory {
    fun create(config: SupabaseConfig): SupabaseClient {
        require(config.isConfigured) {
            "SupabaseConfig 未正确配置，请检查 local.properties 中的 SUPABASE_URL 与 SUPABASE_ANON_KEY"
        }
        return createSupabaseClient(
            supabaseUrl = config.url,
            supabaseKey = config.anonKey
        ) {
            install(Auth)
            install(Postgrest)
            install(Realtime)
        }
    }
}
