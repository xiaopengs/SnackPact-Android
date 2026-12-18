package com.snackpact.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.QuotaRepository
import com.snackpact.core.data.SnackLogRepository
import com.snackpact.core.model.LogFilter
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
import javax.inject.Inject

data class HistoryUiState(
    val filter: LogFilter = LogFilter.ALL,
    val allLogs: List<SnackLog> = emptyList(),
    val filteredLogs: List<SnackLog> = emptyList(),
    val totalQuota: Int = 4,
    val usedCount: Int = 0
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    quotaRepository: QuotaRepository,
    private val snackLogRepository: SnackLogRepository
) : ViewModel() {
    private val _state = MutableStateFlow(HistoryUiState())

    private companion object {
        const val PAIR_KEY = "demo_pair_azhe_xiaoju"
        const val MONTH_KEY = "2026-12"
    }
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                quotaRepository.observeQuota(PAIR_KEY, MONTH_KEY),
                snackLogRepository.observeSnackLogs(PAIR_KEY, MONTH_KEY)
            ) { quota, logs -> quota to logs.filterNot { it.isUndone } }
                .collect { (quota, logs) ->
                    _state.update { current ->
                        current.copy(
                            allLogs = logs,
                            filteredLogs = applyFilter(logs, current.filter),
                            totalQuota = quota.totalQuota,
                            usedCount = logs.size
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
