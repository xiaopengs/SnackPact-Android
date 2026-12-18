package com.snackpact.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.AuthRepository
import com.snackpact.core.data.QuotaRepository
import com.snackpact.core.data.SnackLogRepository
import com.snackpact.core.model.LogFilter
import com.snackpact.core.model.SnackLog
import com.snackpact.core.model.UserProfile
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
) : ViewModel() {
    private val _state = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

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
                _state.update { current ->
                    current.copy(
                        allLogs = logs,
                        filteredLogs = applyFilter(logs, current.filter),
                        totalQuota = snapshot.totalQuota ?: 0,
                        usedCount = logs.size,
                        partnerName = snapshot.user?.partnerNickname,
                        isBound = snapshot.user?.pairKey != null
                    )
                }
            }
        }
    }

    fun setFilter(filter: LogFilter) {
        _state.update { it.copy(filter = filter, filteredLogs = applyFilter(it.allLogs, filter)) }
    }

    fun undoLog(logId: String) = viewModelScope.launch {
        when (val res = snackLogRepository.undoSnackLog(logId)) {
            is AppResult.Success -> _messages.tryEmit("已撤回打卡记录，共享额度恢复 +1")
            is AppResult.Failure -> _messages.tryEmit(res.error.message)
        }
    }

    private fun applyFilter(logs: List<SnackLog>, filter: LogFilter): List<SnackLog> = when (filter) {
        LogFilter.ALL -> logs
        LogFilter.ME -> logs.filter { it.isMine }
        LogFilter.PARTNER -> logs.filter { !it.isMine }
    }
}
