package com.snackpact.feature.weight

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.WeightLogRepository
import com.snackpact.core.domain.ValidateWeightUseCase
import com.snackpact.core.model.MilestoneBadge
import com.snackpact.core.model.WeightLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class WeightUiState(
    val logs: List<WeightLog> = emptyList(),
    val latestWeightKg: Double? = null,
    val deltaKg: Double? = null,
    val showAddSheet: Boolean = false,
    val weightInput: String = "",
    val dateInput: String = LocalDate.now().format(DateTimeFormatter.ofPattern("MM-dd")),
    val noteInput: String = "",
    val badges: List<MilestoneBadge> = emptyList()
)

@HiltViewModel
class WeightViewModel @Inject constructor(
    private val weightRepository: WeightLogRepository,
    private val validateWeight: ValidateWeightUseCase
) : ViewModel() {
    private val _state = MutableStateFlow(WeightUiState())
    val state: StateFlow<WeightUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            weightRepository.observeWeightLogs().collect { rawLogs ->
                val logs = rawLogs.sortedBy { it.recordedDate }
                val first = logs.firstOrNull()?.weightKg
                val latest = logs.lastOrNull()?.weightKg
                _state.update {
                    it.copy(
                        logs = logs,
                        latestWeightKg = latest,
                        deltaKg = if (first != null && latest != null) latest - first else null,
                        badges = buildBadges(logs)
                    )
                }
            }
        }
    }

    fun openAddSheet() = _state.update { it.copy(showAddSheet = true) }
    fun closeAddSheet() = _state.update { it.copy(showAddSheet = false) }
    fun updateWeightInput(v: String) = _state.update { it.copy(weightInput = v) }
    fun updateDateInput(v: String) = _state.update { it.copy(dateInput = v) }
    fun updateNoteInput(v: String) = _state.update { it.copy(noteInput = v) }

    fun submitWeight() = viewModelScope.launch {
        val numeric = state.value.weightInput.trim().toDoubleOrNull() ?: Double.NaN
        when (val validated = validateWeight(numeric, state.value.dateInput, state.value.noteInput)) {
            is AppResult.Success -> {
                when (val result = weightRepository.recordWeight(validated.data)) {
                    is AppResult.Success -> {
                        _state.update { it.copy(showAddSheet = false, noteInput = "", weightInput = "") }
                        _messages.tryEmit("已记录体重 %.1f kg".format(validated.data.weightKg))
                    }
                    is AppResult.Failure -> _messages.tryEmit(result.error.message)
                }
            }
            is AppResult.Failure -> _messages.tryEmit(validated.error.message)
        }
    }

    private fun buildBadges(logs: List<WeightLog>): List<MilestoneBadge> {
        if (logs.isEmpty()) return emptyList()
        val first = logs.first().weightKg
        val latest = logs.last().weightKg
        val lostKg = first - latest
        return listOf(
            MilestoneBadge("b1", "初次记录", "已解锁 · 共 ${logs.size} 条", logs.isNotEmpty()),
            MilestoneBadge("b2", "初见轻盈", "减重超 1 kg", lostKg >= 1.0),
            MilestoneBadge("b3", "稳步下降", "减重超 3 kg", lostKg >= 3.0),
            MilestoneBadge("b4", "长期坚持", "累计记录 ≥ 10 条", logs.size >= 10)
        )
    }
}
