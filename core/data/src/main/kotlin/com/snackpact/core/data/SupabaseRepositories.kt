package com.snackpact.core.data

import com.snackpact.core.common.AppError
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.repository.AuthRepository
import com.snackpact.core.domain.repository.QuotaRepository
import com.snackpact.core.domain.repository.SnackLogRepository
import com.snackpact.core.domain.repository.WeightLogRepository
import com.snackpact.core.model.SharedQuota
import com.snackpact.core.model.SnackLog
import com.snackpact.core.model.WeightLog
import com.snackpact.core.network.QuotaDto
import com.snackpact.core.network.SnackLogDto
import com.snackpact.core.network.WeightLogDto
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private fun QuotaDto.toModel() = SharedQuota(
    pairKey = pairKey,
    monthKey = monthKey,
    totalQuota = totalQuota,
    usedCount = usedCount,
    warnThreshold = warnThreshold,
    nightReminderEnabled = nightReminderEnabled
)

/**
 * 生产环境 Supabase 实现（配合 supabase/schema.sql 使用）。
 * 所有写操作都通过带成员校验的 security definer RPC 完成；
 * Realtime 订阅在 Flow 取消时主动退订并移除 channel，避免泄漏。
 */
class SupabaseQuotaRepository(
    private val client: SupabaseClient
) : QuotaRepository {

    override fun observeQuota(pairKey: String, monthKey: String): Flow<SharedQuota> = flow {
        suspend fun fetch(): SharedQuota = client.from("quotas")
            .select { filter { eq("pair_key", pairKey); eq("month_key", monthKey) } }
            .decodeSingleOrNull<QuotaDto>()
            ?.toModel()
            ?: SharedQuota(pairKey = pairKey, monthKey = monthKey, totalQuota = 4, usedCount = 0)

        emit(runCatching { fetch() }.getOrElse {
            SharedQuota(pairKey = pairKey, monthKey = monthKey, totalQuota = 4, usedCount = 0)
        })
        val channel = client.channel("quotas-$pairKey-$monthKey")
        try {
            val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = "quotas"
            }
            channel.subscribe()
            changes.collect { emit(fetch()) }
        } finally {
            runCatching { channel.unsubscribe() }
            runCatching { client.realtime.removeChannel(channel) }
        }
    }

    override suspend fun updateQuotaConfig(
        pairKey: String,
        monthKey: String,
        totalQuota: Int,
        warnThreshold: Double
    ): AppResult<Unit> = runSupabase {
        client.postgrest.rpc(
            function = "set_quota_config",
            parameters = buildJsonObject {
                put("p_pair_key", pairKey)
                put("p_month_key", monthKey)
                put("p_total_quota", totalQuota)
                put("p_warn_threshold", warnThreshold)
            }
        )
        Unit
    }

    override suspend fun setNightReminder(
        pairKey: String,
        monthKey: String,
        enabled: Boolean
    ): AppResult<Unit> = runSupabase {
        client.postgrest.rpc(
            function = "set_quota_config",
            parameters = buildJsonObject {
                put("p_pair_key", pairKey)
                put("p_month_key", monthKey)
                put("p_night_reminder_enabled", enabled)
            }
        )
        Unit
    }
}

class SupabaseSnackLogRepository(
    private val client: SupabaseClient
) : SnackLogRepository {

    override fun observeSnackLogs(pairKey: String, monthKey: String): Flow<List<SnackLog>> = flow {
        suspend fun fetchAll(): List<SnackLog> {
            val uid = requireUserId(client)
            return client.from("snack_logs")
                .select {
                    filter {
                        eq("pair_key", pairKey)
                        eq("month_key", monthKey)
                        eq("is_undone", false)
                    }
                    order("created_at", Order.DESCENDING)
                }
                .decodeList<SnackLogDto>()
                .map { snackLogFromDto(it, uid) }
        }

        emit(runCatching { fetchAll() }.getOrElse { emptyList() })
        val channel = client.channel("snack-logs-$pairKey-$monthKey")
        try {
            val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = "snack_logs"
            }
            channel.subscribe()
            changes.collect { emit(fetchAll()) }
        } finally {
            runCatching { channel.unsubscribe() }
            runCatching { client.realtime.removeChannel(channel) }
        }
    }

    override suspend fun checkInSnack(
        pairKey: String,
        monthKey: String,
        note: String,
        isPartnerSimulation: Boolean
    ): AppResult<SnackLog> {
        if (isPartnerSimulation) {
            return AppResult.Failure(AppError.Validation("真实后端模式不支持模拟搭档打卡"))
        }
        return runSupabase {
            val uid = requireUserId(client)
            val dto = client.postgrest.rpc(
                function = "check_in_snack",
                parameters = buildJsonObject {
                    put("p_pair_key", pairKey)
                    put("p_month_key", monthKey)
                    put("p_note", note)
                }
            ).decodeAs<SnackLogDto>()
            snackLogFromDto(dto, uid).copy(canUndo = true)
        }
    }

    override suspend fun undoSnackLog(logId: String): AppResult<Unit> {
        val result = runSupabase {
            client.postgrest.rpc(
                function = "undo_snack_log",
                parameters = buildJsonObject { put("p_log_id", logId) }
            ).decodeAs<Boolean>()
        }
        return when (result) {
            is AppResult.Success -> if (result.data) {
                AppResult.Success(Unit)
            } else {
                AppResult.Failure(AppError.NotFound("该记录不存在、已撤回或已超过可撤回时间"))
            }
            is AppResult.Failure -> result
        }
    }
}

class SupabaseWeightLogRepository(
    private val client: SupabaseClient
) : WeightLogRepository {

    /**
     * RLS 策略允许读取「本人 + 已绑定搭档」的体重记录，因此直接按日期排序查询即可；
     * 同时订阅 weight_logs 的 Realtime 变更，搭档新增/修改体重后本端实时刷新。
     */
    override fun observeWeightLogs(): Flow<List<WeightLog>> = flow {
        suspend fun fetchAll(): List<WeightLog> =
            client.from("weight_logs")
                .select { order("recorded_date", Order.ASCENDING) }
                .decodeList<WeightLogDto>()
                .map(::weightLogFromDto)

        emit(runCatching { fetchAll() }.getOrElse { emptyList() })
        val uid = runCatching { requireUserId(client) }.getOrNull() ?: return@flow
        val channel = client.channel("weight-logs-$uid")
        try {
            val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = "weight_logs"
            }
            channel.subscribe()
            changes.collect { emit(runCatching { fetchAll() }.getOrElse { emptyList() }) }
        } finally {
            runCatching { channel.unsubscribe() }
            runCatching { client.realtime.removeChannel(channel) }
        }
    }

    override suspend fun recordWeight(entry: WeightLog): AppResult<Unit> = runSupabase {
        requireUserId(client)
        client.from("weight_logs").insert(
            WeightLogDto(
                id = entry.id,
                userId = entry.userId,
                weightKg = entry.weightKg,
                recordedDate = entry.recordedDate,
                note = entry.note,
                source = if (entry.source == com.snackpact.core.model.WeightSource.PHOTO_OCR) {
                    "photo_ocr"
                } else {
                    "manual"
                }
            )
        )
        Unit
    }
}
