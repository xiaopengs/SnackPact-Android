package com.snackpact.core.domain.repository

import com.snackpact.core.common.AppResult
import com.snackpact.core.model.SharedQuota
import com.snackpact.core.model.SnackLog
import com.snackpact.core.model.UserProfile
import com.snackpact.core.model.WeightLog
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val currentUser: Flow<UserProfile?>

    /** 发送短信验证码（Fake 模式直接返回成功）。 */
    suspend fun sendOtp(phone: String): AppResult<Unit>

    /** 校验验证码并完成登录（首次登录会自动创建用户档案）。 */
    suspend fun loginWithPhone(phone: String, otp: String): AppResult<UserProfile>

    suspend fun bindPartner(inviteCode: String): AppResult<UserProfile>

    suspend fun unbindPartner(): AppResult<Unit>

    suspend fun logout()
}

interface QuotaRepository {
    fun observeQuota(pairKey: String, monthKey: String): Flow<SharedQuota>

    suspend fun updateQuotaConfig(
        pairKey: String,
        monthKey: String,
        totalQuota: Int,
        warnThreshold: Double
    ): AppResult<Unit>

    suspend fun setNightReminder(pairKey: String, monthKey: String, enabled: Boolean): AppResult<Unit>
}

interface SnackLogRepository {
    fun observeSnackLogs(pairKey: String, monthKey: String): Flow<List<SnackLog>>

    suspend fun checkInSnack(
        pairKey: String,
        monthKey: String,
        note: String,
        isPartnerSimulation: Boolean = false
    ): AppResult<SnackLog>

    suspend fun undoSnackLog(logId: String): AppResult<Unit>
}

interface WeightLogRepository {
    fun observeWeightLogs(): Flow<List<WeightLog>>

    suspend fun recordWeight(entry: WeightLog): AppResult<Unit>
}
