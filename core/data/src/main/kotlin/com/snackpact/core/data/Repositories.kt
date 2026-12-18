package com.snackpact.core.data

import com.snackpact.core.common.AppResult
import com.snackpact.core.model.SharedQuota
import com.snackpact.core.model.SnackLog
import com.snackpact.core.model.UserProfile
import com.snackpact.core.model.WeightLog
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val currentUser: Flow<UserProfile?>
    suspend fun loginWithPhone(phone: String, otp: String): AppResult<UserProfile>
    suspend fun bindPartner(inviteCode: String): AppResult<UserProfile>
    suspend fun unbindPartner(): AppResult<Unit>
    suspend fun logout()
}

interface QuotaRepository {
    fun observeQuota(pairKey: String, monthKey: String): Flow<SharedQuota>
    suspend fun updateQuotaConfig(totalQuota: Int, warnThreshold: Double): AppResult<Unit>
    suspend fun setNightReminder(enabled: Boolean): AppResult<Unit>
}

interface SnackLogRepository {
    fun observeSnackLogs(pairKey: String, monthKey: String): Flow<List<SnackLog>>
    suspend fun checkInSnack(note: String, isPartnerSimulation: Boolean = false): AppResult<SnackLog>
    suspend fun undoSnackLog(logId: String): AppResult<Unit>
}

interface WeightLogRepository {
    fun observeWeightLogs(): Flow<List<WeightLog>>
    suspend fun recordWeight(entry: WeightLog): AppResult<Unit>
}
