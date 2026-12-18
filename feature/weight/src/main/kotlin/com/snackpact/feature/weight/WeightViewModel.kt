package com.snackpact.feature.weight

import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.ValidateWeightUseCase
import com.snackpact.core.domain.repository.WeightLogRepository
import com.snackpact.core.model.MilestoneBadge
import com.snackpact.core.model.WeightLog
import com.snackpact.core.ui.MviViewModel
import com.snackpact.core.ui.UiEffect
import dagger.hilt.android.lifecycle.HiltViewModel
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

sealed interface WeightIntent {
    data object OpenAddSheet : WeightIntent
    data object CloseAddSheet : WeightIntent
    data class WeightChanged(val value: String) : WeightIntent
    data class DateChanged(val value: String) : WeightIntent
    data class NoteChanged(val value: String) : WeightIntent
    data object SubmitWeight : WeightIntent
}

@HiltViewModel
class WeightViewModel @Inject constructor(
    private val weightRepository: WeightLogRepository,
    private val validateWeight: ValidateWeightUseCase
) : MviViewModel<WeightUiState, WeightIntent, UiEffect>(WeightUiState()) {

    init {
        viewModelScope.launch {
            weightRepository.observeWeightLogs().collect { rawLogs ->
                val logs = rawLogs.sortedBy { it.recordedDate }
                val first = logs.firstOrNull()?.weightKg
                val latest = logs.lastOrNull()?.weightKg
                setState {
                    copy(
                        logs = logs,
                        latestWeightKg = latest,
                        deltaKg = if (first != null && latest != null) latest - first else null,
                        badges = buildBadges(logs)
                    )
                }
            }
        }
    }

    override fun onIntent(intent: WeightIntent) {
        when (intent) {
            WeightIntent.OpenAddSheet -> setState { copy(showAddSheet = true) }
            WeightIntent.CloseAddSheet -> setState { copy(showAddSheet = false) }
            is WeightIntent.WeightChanged -> setState { copy(weightInput = intent.value) }
            is WeightIntent.DateChanged -> setState { copy(dateInput = intent.value) }
            is WeightIntent.NoteChanged -> setState { copy(noteInput = intent.value) }
            WeightIntent.SubmitWeight -> submitWeight()
        }
    }

    private fun submitWeight() = viewModelScope.launch {
        val numeric = currentState.weightInput.trim().toDoubleOrNull() ?: Double.NaN
        when (val validated = validateWeight(numeric, currentState.dateInput, currentState.noteInput)) {
            is AppResult.Success -> {
                when (val result = weightRepository.recordWeight(validated.data)) {
                    is AppResult.Success -> {
                        setState { copy(showAddSheet = false, noteInput = "", weightInput = "") }
                        emitEffect(UiEffect.ShowMessage("已记录体重 %.1f kg".format(validated.data.weightKg)))
                    }
                    is AppResult.Failure -> emitEffect(UiEffect.ShowMessage(result.error.message))
                }
            }
            is AppResult.Failure -> emitEffect(UiEffect.ShowMessage(validated.error.message))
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
