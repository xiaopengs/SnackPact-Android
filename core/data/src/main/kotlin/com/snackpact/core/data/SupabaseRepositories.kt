package com.snackpact.core.data

import com.snackpact.core.common.AppResult
import com.snackpact.core.common.runCatchingAppResult
import com.snackpact.core.model.SharedQuota
import com.snackpact.core.model.SnackLog
import com.snackpact.core.model.WeightLog
import com.snackpact.core.network.QuotaDto
import com.snackpact.core.network.SnackLogDto
import com.snackpact.core.network.WeightLogDto
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

/**
 * 生产环境 Supabase 实现（配合 supabase/schema.sql 使用）。
 * 通过 AppModule.USE_FAKE_BACKEND = false 即可无缝替换 Fake 实现。
 */
class SupabaseQuotaRepository(
    private val client: SupabaseClient
) : QuotaRepository {
    override fun observeQuota(pairKey: String, monthKey: String): Flow<SharedQuota> = flow {
        val initial = client.from("quotas")
            .select { filter { eq("pair_key", pairKey); eq("month_key", monthKey) } }
            .decodeSingleOrNull<QuotaDto>()
        if (initial != null) {
            emit(SharedQuota(initial.pairKey, initial.monthKey, initial.totalQuota, initial.usedCount, initial.warnThreshold))
        }
        val channel = client.channel("quotas-$pairKey")
        val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "quotas"
        }
        channel.subscribe()
        changes.collect {
            val latest = client.from("quotas")
                .select { filter { eq("pair_key", pairKey); eq("month_key", monthKey) } }
                .decodeSingleOrNull<QuotaDto>()
            if (latest != null) {
                emit(SharedQuota(latest.pairKey, latest.monthKey, latest.totalQuota, latest.usedCount, latest.warnThreshold))
            }
        }
    }

    override suspend fun updateQuotaConfig(totalQuota: Int, warnThreshold: Double): AppResult<Unit> =
        runCatchingAppResult {
            client.from("quotas").update(
                buildJsonObject {
                    put("total_quota", totalQuota)
                    put("warn_threshold", warnThreshold)
                }
            )
            Unit
        }

    override suspend fun setNightReminder(enabled: Boolean): AppResult<Unit> = AppResult.Success(Unit)
}

class SupabaseSnackLogRepository(
    private val client: SupabaseClient,
    private val currentUserId: String,
    private val currentAuthorName: String,
    private val pairKey: String,
    private val monthKey: String
) : SnackLogRepository {
    override fun observeSnackLogs(pairKey: String, monthKey: String): Flow<List<SnackLog>> = flow {
        suspend fun fetchAll(): List<SnackLog> =
            client.from("snack_logs")
                .select {
                    filter {
                        eq("pair_key", pairKey)
                        eq("month_key", monthKey)
                        eq("is_undone", false)
                    }
                }
                .decodeList<SnackLogDto>()
                .map { dto ->
                    SnackLog(
                        id = dto.id,
                        pairKey = dto.pairKey,
                        userId = dto.userId,
                        authorName = dto.authorName,
                        note = dto.note,
                        monthKey = dto.monthKey,
                        displayTime = dto.createdAt.take(16).replace("T", " "),
                        epochDay = LocalDate.now().toEpochDay(),
                        isMine = dto.userId == currentUserId,
                        canUndo = dto.userId == currentUserId && !dto.isUndone,
                        isUndone = dto.isUndone
                    )
                }

        emit(fetchAll())
        val channel = client.channel("snack-logs-$pairKey")
        val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "snack_logs"
        }
        channel.subscribe()
        changes.collect { emit(fetchAll()) }
    }

    override suspend fun checkInSnack(note: String, isPartnerSimulation: Boolean): AppResult<SnackLog> =
        runCatchingAppResult {
            val dto = client.postgrest.rpc(
                function = "check_in_snack",
                parameters = buildJsonObject {
                    put("p_pair_key", pairKey)
                    put("p_month_key", monthKey)
                    put("p_note", note)
                    put("p_author_name", currentAuthorName)
                }
            ).decodeAs<SnackLogDto>()
            SnackLog(
                id = dto.id,
                pairKey = dto.pairKey,
                userId = dto.userId,
                authorName = dto.authorName,
                note = dto.note,
                monthKey = dto.monthKey,
                displayTime = dto.createdAt.take(16).replace("T", " "),
                epochDay = LocalDate.now().toEpochDay(),
                isMine = true,
                canUndo = true
            )
        }

    override suspend fun undoSnackLog(logId: String): AppResult<Unit> = runCatchingAppResult {
        client.postgrest.rpc(
            function = "undo_snack_log",
            parameters = buildJsonObject { put("p_log_id", logId) }
        )
        Unit
    }
}

class SupabaseWeightLogRepository(
    private val client: SupabaseClient,
    private val currentUserId: String
) : WeightLogRepository {
    override fun observeWeightLogs(): Flow<List<WeightLog>> = flow {
        val list = client.from("weight_logs")
            .select { filter { eq("user_id", currentUserId) } }
            .decodeList<WeightLogDto>()
            .map { WeightLog(it.id, it.userId, it.weightKg, it.recordedDate.takeLast(5), it.note) }
        emit(list)
    }

    override suspend fun recordWeight(entry: WeightLog): AppResult<Unit> = runCatchingAppResult {
        client.from("weight_logs").insert(
            WeightLogDto(
                id = entry.id,
                userId = currentUserId,
                weightKg = entry.weightKg,
                recordedDate = entry.dateLabel,
                note = entry.note
            )
        )
        Unit
    }
}
