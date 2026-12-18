package com.snackpact.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.AuthRepository
import com.snackpact.core.data.QuotaRepository
import com.snackpact.core.data.SnackLogRepository
import com.snackpact.core.data.WeightLogRepository
import com.snackpact.core.domain.CalculateStreakUseCase
import com.snackpact.core.domain.EvaluateQuotaStatusUseCase
import com.snackpact.core.model.QuotaStatus
import com.snackpact.core.model.SharedQuota
import com.snackpact.core.model.SnackLog
import com.snackpact.core.model.UserProfile
import com.snackpact.core.model.WeightLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class DashboardUiState(
    val quota: SharedQuota = SharedQuota("", YearMonth.now().toString(), totalQuota = 0, usedCount = 0),
    val quotaStatus: QuotaStatus = QuotaStatus.NORMAL,
    val myUsedCount: Int = 0,
    val partnerUsedCount: Int = 0,
    val streakDays: Int = 0,
    val latestWeightKg: Double? = null,
    val recentLogs: List<SnackLog> = emptyList(),
    val myNickname: String = "",
    val partnerNickname: String? = null,
    val isBound: Boolean = false,
    val showCheckInSheet: Boolean = false,
    val noteInput: String = ""
)

private data class DashboardSnapshot(
    val user: UserProfile?,
    val quota: SharedQuota?,
    val logs: List<SnackLog>,
    val weights: List<WeightLog>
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
    data class ShowMessage(val message: String) : DashboardEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val quotaRepository: QuotaRepository,
    private val snackLogRepository: SnackLogRepository,
    weightLogRepository: WeightLogRepository,
    private val evaluateQuotaStatus: EvaluateQuotaStatusUseCase,
    private val calculateStreak: CalculateStreakUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _effect = MutableSharedFlow<DashboardEffect>(extraBufferCapacity = 16)
    val effect: SharedFlow<DashboardEffect> = _effect.asSharedFlow()

    private var currentPairKey: String? = null

    init {
        viewModelScope.launch {
            authRepository.currentUser.flatMapLatest { user ->
                val pairKey = user?.pairKey
                currentPairKey = pairKey
                if (user == null || pairKey == null) {
                    flowOf(DashboardSnapshot(user = user, quota = null, logs = emptyList(), weights = emptyList()))
                } else {
                    val monthKey = YearMonth.now().toString()
                    combine(
                        quotaRepository.observeQuota(pairKey, monthKey),
                        snackLogRepository.observeSnackLogs(pairKey, monthKey),
                        weightLogRepository.observeWeightLogs()
                    ) { quota, logs, weights ->
                        DashboardSnapshot(user = user, quota = quota, logs = logs, weights = weights)
                    }
                }
            }.collect { snapshot ->
                val activeLogs = snapshot.logs.filterNot { it.isUndone }
                val quota = snapshot.quota
                    ?: SharedQuota("", YearMonth.now().toString(), totalQuota = 0, usedCount = 0)
                val todayEpoch = LocalDate.now().toEpochDay()
                _uiState.update {
                    it.copy(
                        quota = quota,
                        quotaStatus = if (snapshot.quota == null) QuotaStatus.NORMAL else evaluateQuotaStatus(quota),
                        myUsedCount = activeLogs.count { log -> log.isMine },
                        partnerUsedCount = activeLogs.count { log -> !log.isMine },
                        streakDays = if (snapshot.quota == null) {
                            0
                        } else {
                            calculateStreak(activeLogs, todayEpoch, todayEpoch - 14)
                        },
                        latestWeightKg = snapshot.weights.lastOrNull()?.weightKg,
                        recentLogs = activeLogs.take(3),
                        myNickname = snapshot.user?.nickname.orEmpty(),
                        partnerNickname = snapshot.user?.partnerNickname,
                        isBound = snapshot.user?.pairKey != null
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
            DashboardIntent.EncouragePartner -> {
                val partner = state.value.partnerNickname
                val message = if (partner == null) {
                    "绑定搭档后才能发送鼓励，请先前往设置页绑定"
                } else {
                    "已向「$partner」发送早睡鼓励 ✨"
                }
                _effect.tryEmit(DashboardEffect.ShowMessage(message))
            }
        }
    }

    private fun performCheckIn(isPartner: Boolean) = viewModelScope.launch {
        val pairKey = currentPairKey
        if (pairKey == null) {
            _effect.tryEmit(DashboardEffect.ShowMessage("请先在设置页绑定搭档，再开始共享打卡"))
            return@launch
        }
        val monthKey = YearMonth.now().toString()
        val partnerName = state.value.partnerNickname ?: "搭档"
        val note = if (isPartner) "芝士火鸡面（模拟搭档同步）" else state.value.noteInput
        when (val result = snackLogRepository.checkInSnack(pairKey, monthKey, note = note, isPartnerSimulation = isPartner)) {
            is AppResult.Success -> {
                _uiState.update { it.copy(showCheckInSheet = false, noteInput = "") }
                if (isPartner) {
                    _effect.tryEmit(DashboardEffect.ShowMessage("实时同步：$partnerName 刚刚打卡了夜宵（额度 -1）"))
                } else {
                    _effect.tryEmit(DashboardEffect.ShowMessage("打卡成功，已同步至搭档（可短时撤回）"))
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
