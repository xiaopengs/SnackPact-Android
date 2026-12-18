package com.snackpact.feature.history

import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.repository.AuthRepository
import com.snackpact.core.domain.repository.QuotaRepository
import com.snackpact.core.domain.repository.SnackLogRepository
import com.snackpact.core.model.LogFilter
import com.snackpact.core.model.SnackLog
import com.snackpact.core.model.UserProfile
import com.snackpact.core.ui.MviViewModel
import com.snackpact.core.ui.UiEffect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject

data class HistoryUiState(
    val filter: LogFilter = LogFilter.ALL,
    val allLogs: List<SnackLog> = emptyList(),
    val filteredLogs: List<SnackLog> = emptyList(),
    val totalQuota: Int = 0,
    val usedCount: Int = 0,
    val partnerName: String? = null,
    val isBound: Boolean = false
)

sealed interface HistoryIntent {
    data class SetFilter(val filter: LogFilter) : HistoryIntent
    data class UndoLog(val logId: String) : HistoryIntent
}

private data class HistorySnapshot(
    val user: UserProfile?,
    val totalQuota: Int?,
    val logs: List<SnackLog>
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    authRepository: AuthRepository,
    quotaRepository: QuotaRepository,
    private val snackLogRepository: SnackLogRepository
) : MviViewModel<HistoryUiState, HistoryIntent, UiEffect>(HistoryUiState()) {

    init {
        viewModelScope.launch {
            authRepository.currentUser.flatMapLatest { user ->
                val pairKey = user?.pairKey
                if (user == null || pairKey == null) {
                    flowOf(HistorySnapshot(user = user, totalQuota = null, logs = emptyList()))
                } else {
                    val monthKey = YearMonth.now().toString()
                    combine(
                        quotaRepository.observeQuota(pairKey, monthKey),
                        snackLogRepository.observeSnackLogs(pairKey, monthKey)
                    ) { quota, logs ->
                        HistorySnapshot(user = user, totalQuota = quota.totalQuota, logs = logs)
                    }
                }
            }.collect { snapshot ->
                val logs = snapshot.logs.filterNot { it.isUndone }
                setState {
                    copy(
                        allLogs = logs,
                        filteredLogs = applyFilter(logs, filter),
                        totalQuota = snapshot.totalQuota ?: 0,
                        usedCount = logs.size,
                        partnerName = snapshot.user?.partnerNickname,
                        isBound = snapshot.user?.pairKey != null
                    )
                }
            }
        }
    }

    override fun onIntent(intent: HistoryIntent) {
        when (intent) {
            is HistoryIntent.SetFilter -> setState {
                copy(filter = intent.filter, filteredLogs = applyFilter(allLogs, intent.filter))
            }
            is HistoryIntent.UndoLog -> undoLog(intent.logId)
        }
    }

    private fun undoLog(logId: String) = viewModelScope.launch {
        when (val res = snackLogRepository.undoSnackLog(logId)) {
            is AppResult.Success -> emitEffect(UiEffect.ShowMessage("已撤回打卡记录，共享额度恢复 +1"))
            is AppResult.Failure -> emitEffect(UiEffect.ShowMessage(res.error.message))
        }
    }

    private fun applyFilter(logs: List<SnackLog>, filter: LogFilter): List<SnackLog> = when (filter) {
        LogFilter.ALL -> logs
        LogFilter.ME -> logs.filter { it.isMine }
        LogFilter.PARTNER -> logs.filter { !it.isMine }
    }
}
