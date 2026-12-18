package com.snackpact.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.QuotaRepository
import com.snackpact.core.data.SnackLogRepository
import com.snackpact.core.data.WeightLogRepository
import com.snackpact.core.domain.CalculateStreakUseCase
import com.snackpact.core.domain.EvaluateQuotaStatusUseCase
import com.snackpact.core.model.QuotaStatus
import com.snackpact.core.model.SharedQuota
import com.snackpact.core.model.SnackLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DashboardUiState(
    val quota: SharedQuota = SharedQuota("demo_pair_azhe_xiaoju", "2026-12", totalQuota = 4, usedCount = 0),
    val quotaStatus: QuotaStatus = QuotaStatus.NORMAL,
    val myUsedCount: Int = 0,
    val partnerUsedCount: Int = 0,
    val streakDays: Int = 7,
    val latestWeightKg: Double = 62.4,
    val recentLogs: List<SnackLog> = emptyList(),
    val showCheckInSheet: Boolean = false,
    val noteInput: String = ""
)

sealed interface DashboardIntent {
    data object OpenCheckInSheet : DashboardIntent
    data object DismissCheckInSheet : DashboardIntent
    data class NoteChanged(val note: String) : DashboardIntent
    data object ConfirmCheckIn : DashboardIntent
    data object SimulatePartnerCheckIn : DashboardIntent
    data class UndoLog(val logId: String) : DashboardIntent
    data object EncouragePartner : DashboardIntent
}

sealed interface DashboardEffect {
    data class ShowMessage(val message: String, val undoLogId: String? = null) : DashboardEffect
}

@HiltViewModel
class DashboardViewModel @Inject constructor(
    quotaRepository: QuotaRepository,
    private val snackLogRepository: SnackLogRepository,
    weightLogRepository: WeightLogRepository,
    private val evaluateQuotaStatus: EvaluateQuotaStatusUseCase,
    private val calculateStreak: CalculateStreakUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())

    private companion object {
        const val PAIR_KEY = "demo_pair_azhe_xiaoju"
        const val MONTH_KEY = "2026-12"
    }
    val state: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _effect = MutableSharedFlow<DashboardEffect>(extraBufferCapacity = 16)
    val effect: SharedFlow<DashboardEffect> = _effect.asSharedFlow()

    init {
        viewModelScope.launch {
            val today = LocalDate.now().toEpochDay()
            combine(
                quotaRepository.observeQuota(PAIR_KEY, MONTH_KEY),
                snackLogRepository.observeSnackLogs(PAIR_KEY, MONTH_KEY),
                weightLogRepository.observeWeightLogs()
            ) { quota, logs, weights ->
                val activeLogs = logs.filterNot { it.isUndone }
                val effectiveQuota = quota.copy(usedCount = activeLogs.size)
                Triple(effectiveQuota, activeLogs, weights.lastOrNull()?.weightKg ?: 62.4)
            }.collect { (quota, logs, latestWeight) ->
                val todayEpoch = LocalDate.now().toEpochDay()
                _uiState.update {
                    it.copy(
                        quota = quota,
                        quotaStatus = evaluateQuotaStatus(quota),
                        myUsedCount = logs.count { log -> log.isMine },
                        partnerUsedCount = logs.count { log -> !log.isMine },
                        streakDays = calculateStreak(logs, todayEpoch, todayEpoch - 14),
                        latestWeightKg = latestWeight,
                        recentLogs = logs.take(3)
                    )
                }
            }
        }
    }

    fun onIntent(intent: DashboardIntent) {
        when (intent) {
            DashboardIntent.OpenCheckInSheet -> _uiState.update { it.copy(showCheckInSheet = true) }
            DashboardIntent.DismissCheckInSheet -> _uiState.update { it.copy(showCheckInSheet = false, noteInput = "") }
            is DashboardIntent.NoteChanged -> _uiState.update { it.copy(noteInput = intent.note) }
            DashboardIntent.ConfirmCheckIn -> performCheckIn(isPartner = false)
            DashboardIntent.SimulatePartnerCheckIn -> performCheckIn(isPartner = true)
            is DashboardIntent.UndoLog -> performUndo(intent.logId)
            DashboardIntent.EncouragePartner -> _effect.tryEmit(DashboardEffect.ShowMessage("已向「小橘」发送早睡鼓励 ✨"))
        }
    }

    private fun performCheckIn(isPartner: Boolean) = viewModelScope.launch {
        val note = if (isPartner) "芝士火鸡面（模拟搭档同步）" else state.value.noteInput
        when (val result = snackLogRepository.checkInSnack(PAIR_KEY, MONTH_KEY, note = note, isPartnerSimulation = isPartner)) {
            is AppResult.Success -> {
                _uiState.update { it.copy(showCheckInSheet = false, noteInput = "") }
                if (isPartner) {
                    _effect.tryEmit(DashboardEffect.ShowMessage("实时同步：小橘刚刚打卡了夜宵（额度 -1）"))
                } else {
                    _effect.tryEmit(DashboardEffect.ShowMessage("打卡成功，已同步至搭档", result.data.id))
                }
            }
            is AppResult.Failure -> _effect.tryEmit(DashboardEffect.ShowMessage(result.error.message))
        }
    }

    private fun performUndo(logId: String) = viewModelScope.launch {
        when (val result = snackLogRepository.undoSnackLog(logId)) {
            is AppResult.Success -> _effect.tryEmit(DashboardEffect.ShowMessage("已撤回打卡，共享额度恢复 +1"))
            is AppResult.Failure -> _effect.tryEmit(DashboardEffect.ShowMessage(result.error.message))
        }
    }
}
