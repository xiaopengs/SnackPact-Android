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
    val latestWeightKg: Double = 62.4,
    val deltaKg: Double = -1.8,
    val showAddSheet: Boolean = false,
    val weightInput: String = "62.1",
    val dateInput: String = LocalDate.now().format(DateTimeFormatter.ofPattern("MM-dd")),
    val noteInput: String = "",
    val badges: List<MilestoneBadge> = listOf(
        MilestoneBadge("b1", "7天克制达人", "已解锁", true),
        MilestoneBadge("b2", "初见轻盈", "减重超 1 kg", true),
        MilestoneBadge("b3", "配额守护者", "月末结余 ≥ 1次", false),
        MilestoneBadge("b4", "双人30天契约", "进行中 14/30", false)
    )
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
            weightRepository.observeWeightLogs().collect { logs ->
                val first = logs.firstOrNull()?.weightKg ?: 62.4
                val latest = logs.lastOrNull()?.weightKg ?: 62.4
                _state.update { it.copy(logs = logs, latestWeightKg = latest, deltaKg = latest - first) }
            }
        }
    }

    fun openAddSheet() = _state.update { it.copy(showAddSheet = true) }
    fun closeAddSheet() = _state.update { it.copy(showAddSheet = false) }
    fun updateWeightInput(v: String) = _state.update { it.copy(weightInput = v) }
    fun updateDateInput(v: String) = _state.update { it.copy(dateInput = v) }
    fun updateNoteInput(v: String) = _state.update { it.copy(noteInput = v) }

    fun submitWeight() = viewModelScope.launch {
        val numeric = state.value.weightInput.toDoubleOrNull() ?: Double.NaN
        when (val validated = validateWeight(numeric, state.value.dateInput, state.value.noteInput)) {
            is AppResult.Success -> {
                weightRepository.recordWeight(validated.data)
                _state.update { it.copy(showAddSheet = false, noteInput = "") }
                _messages.tryEmit("已记录体重 %.1f kg".format(validated.data.weightKg))
            }
            is AppResult.Failure -> _messages.tryEmit(validated.error.message)
        }
    }
}
