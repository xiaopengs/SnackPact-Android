package com.snackpact.core.data

import com.snackpact.core.common.AppError
import com.snackpact.core.domain.AuthValidator
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.repository.AuthRepository
import com.snackpact.core.domain.repository.QuotaRepository
import com.snackpact.core.domain.repository.SnackLogRepository
import com.snackpact.core.domain.repository.WeightLogRepository
import com.snackpact.core.model.SharedQuota
import com.snackpact.core.model.SnackLog
import com.snackpact.core.model.UserProfile
import com.snackpact.core.model.WeightLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * 内存级 Fake 数据源：
 * 让原型在未配置 Supabase Key 的情况下也能在 Android Studio 模拟器/真机上完整体验双人实时同步与全部交互。
 * 月份与演示日期均基于运行时的真实日期生成，不会写死在某个月份。
 */
class FakeSnackPactStore {
    private val today: LocalDate = LocalDate.now()
    private val todayEpoch: Long = today.toEpochDay()
    val pairKey = "demo_pair_azhe_xiaoju"
    val monthKey: String = YearMonth.from(today).toString()

    private fun displayTime(daysAgo: Long, time: String): String =
        today.minusDays(daysAgo).format(DateTimeFormatter.ofPattern("MM-dd")) + " " + time

    private fun weightDate(daysAgo: Long): String = today.minusDays(daysAgo).toString()

    val userFlow = MutableStateFlow<UserProfile?>(
        UserProfile(
            id = "u_me",
            nickname = "阿哲",
            inviteCode = "SNACK-8842",
            partnerId = "u_partner",
            partnerNickname = "小橘",
            pairKey = pairKey
        )
    )

    val quotaFlow = MutableStateFlow(
        SharedQuota(
            pairKey = pairKey,
            monthKey = monthKey,
            totalQuota = 4,
            usedCount = 2,
            warnThreshold = 0.80,
            nightReminderEnabled = true
        )
    )

    val snackLogsFlow = MutableStateFlow(
        listOf(
            SnackLog(
                id = "s_1",
                pairKey = pairKey,
                userId = "u_me",
                authorName = "我 (阿哲)",
                note = "烧烤 + 冰可乐",
                monthKey = monthKey,
                displayTime = displayTime(7, "22:40"),
                epochDay = todayEpoch - 7,
                isMine = true,
                canUndo = false
            ),
            SnackLog(
                id = "s_2",
                pairKey = pairKey,
                userId = "u_partner",
                authorName = "小橘",
                note = "微辣螺蛳粉",
                monthKey = monthKey,
                displayTime = displayTime(10, "23:15"),
                epochDay = todayEpoch - 10,
                isMine = false,
                canUndo = false
            )
        )
    )

    val weightLogsFlow = MutableStateFlow(
        listOf(
            WeightLog("w1", "u_me", 64.2, weightDate(32)),
            WeightLog("w2", "u_me", 63.8, weightDate(27)),
            WeightLog("w3", "u_me", 63.3, weightDate(22)),
            WeightLog("w4", "u_me", 62.9, weightDate(17)),
            WeightLog("w5", "u_me", 62.4, weightDate(12))
        )
    )
}

class FakeAuthRepository(private val store: FakeSnackPactStore) : AuthRepository {
    override val currentUser: Flow<UserProfile?> = store.userFlow.asStateFlow()

    override suspend fun sendOtp(phone: String): AppResult<Unit> {
        if (!AuthValidator.isValidPhone(phone)) {
            return AppResult.Failure(AppError.Validation("请输入正确的 11 位手机号"))
        }
        return AppResult.Success(Unit)
    }

    override suspend fun loginWithPhone(phone: String, otp: String): AppResult<UserProfile> {
        if (!AuthValidator.isValidPhone(phone)) {
            return AppResult.Failure(AppError.Validation("请输入正确的 11 位手机号"))
        }
        if (!AuthValidator.isValidOtp(otp)) {
            return AppResult.Failure(AppError.Validation("请输入 6 位短信验证码"))
        }
        val profile = UserProfile(
            id = "u_me",
            nickname = "阿哲",
            inviteCode = "SNACK-8842",
            partnerId = store.userFlow.value?.partnerId,
            partnerNickname = store.userFlow.value?.partnerNickname,
            pairKey = store.userFlow.value?.pairKey
        )
        store.userFlow.value = profile
        return AppResult.Success(profile)
    }

    override suspend fun bindPartner(inviteCode: String): AppResult<UserProfile> {
        if (inviteCode.isBlank()) {
            return AppResult.Failure(AppError.Validation("请输入搭档邀请码"))
        }
        val current = store.userFlow.value
            ?: return AppResult.Failure(AppError.Unauthorized())
        if (current.inviteCode.equals(inviteCode.trim(), ignoreCase = true)) {
            return AppResult.Failure(AppError.Validation("不能绑定自己的邀请码"))
        }
        val updated = current.copy(
            partnerId = "u_partner",
            partnerNickname = "小橘",
            pairKey = store.pairKey
        )
        store.userFlow.value = updated
        return AppResult.Success(updated)
    }

    override suspend fun unbindPartner(): AppResult<Unit> {
        store.userFlow.update { it?.copy(partnerId = null, partnerNickname = null, pairKey = null) }
        return AppResult.Success(Unit)
    }

    override suspend fun logout() {
        // 原型模式保留绑定状态，仅由 UI 切换到登录页预览
    }
}

class FakeQuotaRepository(private val store: FakeSnackPactStore) : QuotaRepository {
    override fun observeQuota(pairKey: String, monthKey: String): Flow<SharedQuota> =
        store.quotaFlow.asStateFlow()

    override suspend fun updateQuotaConfig(
        pairKey: String,
        monthKey: String,
        totalQuota: Int,
        warnThreshold: Double
    ): AppResult<Unit> {
        store.quotaFlow.update {
            it.copy(totalQuota = totalQuota, warnThreshold = warnThreshold)
        }
        return AppResult.Success(Unit)
    }

    override suspend fun setNightReminder(
        pairKey: String,
        monthKey: String,
        enabled: Boolean
    ): AppResult<Unit> {
        store.quotaFlow.update { it.copy(nightReminderEnabled = enabled) }
        return AppResult.Success(Unit)
    }
}

class FakeSnackLogRepository(private val store: FakeSnackPactStore) : SnackLogRepository {
    override fun observeSnackLogs(pairKey: String, monthKey: String): Flow<List<SnackLog>> =
        store.snackLogsFlow.asStateFlow()

    override suspend fun checkInSnack(
        pairKey: String,
        monthKey: String,
        note: String,
        isPartnerSimulation: Boolean
    ): AppResult<SnackLog> {
        val nowTime = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        val nowDate = LocalDate.now().format(DateTimeFormatter.ofPattern("MM-dd"))
        val me = store.userFlow.value
        val partnerName = me?.partnerNickname ?: "搭档"
        val item = SnackLog(
            id = "s_${System.currentTimeMillis()}",
            pairKey = pairKey,
            userId = if (isPartnerSimulation) "u_partner" else "u_me",
            authorName = if (isPartnerSimulation) partnerName else "我 (${me?.nickname ?: "我"})",
            note = note.ifBlank { "夜宵打卡" },
            monthKey = monthKey,
            displayTime = "$nowDate $nowTime",
            epochDay = LocalDate.now().toEpochDay(),
            isMine = !isPartnerSimulation,
            canUndo = !isPartnerSimulation,
            createdAtMillis = System.currentTimeMillis()
        )
        store.snackLogsFlow.update { listOf(item) + it }
        store.quotaFlow.update { it.copy(usedCount = it.usedCount + 1) }
        return AppResult.Success(item)
    }

    override suspend fun undoSnackLog(logId: String): AppResult<Unit> {
        var found = false
        val now = System.currentTimeMillis()
        store.snackLogsFlow.update { list ->
            list.filterNot {
                if (it.id == logId && it.isUndoable(now)) {
                    found = true
                    true
                } else false
            }
        }
        if (!found) return AppResult.Failure(AppError.NotFound("该记录不可撤回、已删除或已超过 10 分钟撤回时限"))
        store.quotaFlow.update { it.copy(usedCount = (it.usedCount - 1).coerceAtLeast(0)) }
        return AppResult.Success(Unit)
    }
}

class FakeWeightLogRepository(private val store: FakeSnackPactStore) : WeightLogRepository {
    override fun observeWeightLogs(): Flow<List<WeightLog>> = store.weightLogsFlow.asStateFlow()

    override suspend fun recordWeight(entry: WeightLog): AppResult<Unit> {
        store.weightLogsFlow.update { it + entry }
        return AppResult.Success(Unit)
    }
}
