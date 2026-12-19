package com.snackpact.feature.weight

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.BuildWeightTrendUseCase
import com.snackpact.core.domain.ParseWeightFromOcrUseCase
import com.snackpact.core.domain.TrendRange
import com.snackpact.core.domain.ValidateWeightUseCase
import com.snackpact.core.domain.WeightSeries
import com.snackpact.core.domain.repository.AuthRepository
import com.snackpact.core.domain.repository.WeightLogRepository
import com.snackpact.core.model.MilestoneBadge
import com.snackpact.core.model.UserProfile
import com.snackpact.core.model.WeightLog
import com.snackpact.core.model.WeightSource
import com.snackpact.core.ocr.WeightOcrEngine
import com.snackpact.core.ui.MviViewModel
import com.snackpact.core.ui.UiEffect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject

enum class WeightTarget { ME, PARTNER }

data class WeightUiState(
    val logs: List<WeightLog> = emptyList(),
    val myLogs: List<WeightLog> = emptyList(),
    val partnerLogs: List<WeightLog> = emptyList(),
    val currentUserId: String = "",
    val myNickname: String = "我",
    val partnerName: String? = null,
    val isBound: Boolean = false,
    val range: TrendRange = TrendRange.THIRTY_DAYS,
    val mySeries: WeightSeries = WeightSeries(ownerId = ""),
    val partnerSeries: WeightSeries = WeightSeries(ownerId = ""),
    val showAddSheet: Boolean = false,
    val target: WeightTarget = WeightTarget.ME,
    val weightInput: String = "",
    val dateInput: String = LocalDate.now().format(DateTimeFormatter.ofPattern("MM-dd")),
    val noteInput: String = "",
    val source: WeightSource = WeightSource.MANUAL,
    val previewImage: ImageBitmap? = null,
    val isRecognizing: Boolean = false,
    val ocrNotice: String? = null,
    val badges: List<MilestoneBadge> = emptyList()
) {
    /** 我的最新体重（全部日志，不受趋势窗口影响）。 */
    val latestWeightKg: Double? get() = myLogs.lastOrNull()?.weightKg

    /** 我的阶段变化（最早一条 → 最新一条）。 */
    val deltaKg: Double? get() = if (myLogs.size >= 2) myLogs.last().weightKg - myLogs.first().weightKg else null

    /** 搭档最新体重。 */
    val partnerLatestKg: Double? get() = partnerLogs.lastOrNull()?.weightKg
}

sealed interface WeightIntent {
    data object OpenAddSheet : WeightIntent
    data object CloseAddSheet : WeightIntent
    data class TargetChanged(val target: WeightTarget) : WeightIntent
    data class WeightChanged(val value: String) : WeightIntent
    data class DateChanged(val value: String) : WeightIntent
    data class NoteChanged(val value: String) : WeightIntent
    /** 传入拍照/相册图片的 Uri 字符串，执行本地 OCR 并回填体重。 */
    data class RecognizeImage(val imageUri: String) : WeightIntent
    data object ClearPhoto : WeightIntent
    data class RangeChanged(val range: TrendRange) : WeightIntent
    data object SubmitWeight : WeightIntent
}

@HiltViewModel
class WeightViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val weightRepository: WeightLogRepository,
    private val validateWeight: ValidateWeightUseCase,
    private val buildWeightTrend: BuildWeightTrendUseCase,
    private val parseWeightFromOcr: ParseWeightFromOcrUseCase,
    private val ocrEngine: WeightOcrEngine
) : MviViewModel<WeightUiState, WeightIntent, UiEffect>(WeightUiState()) {

    private var latestUser: UserProfile? = null
    private var latestLogs: List<WeightLog> = emptyList()

    init {
        viewModelScope.launch {
            combine(authRepository.currentUser, weightRepository.observeWeightLogs()) { user, logs ->
                user to logs
            }.collect { (user, logs) ->
                latestUser = user
                latestLogs = logs
                applyState(user, logs, currentState.range)
            }
        }
    }

    override fun onIntent(intent: WeightIntent) {
        when (intent) {
            WeightIntent.OpenAddSheet -> setState {
                copy(
                    showAddSheet = true,
                    target = WeightTarget.ME,
                    weightInput = "",
                    noteInput = "",
                    dateInput = LocalDate.now().format(DateTimeFormatter.ofPattern("MM-dd")),
                    source = WeightSource.MANUAL,
                    previewImage = null,
                    ocrNotice = null,
                    isRecognizing = false
                )
            }
            WeightIntent.CloseAddSheet -> setState { copy(showAddSheet = false) }
            is WeightIntent.TargetChanged -> setState {
                copy(target = if (!isBound) WeightTarget.ME else intent.target)
            }
            is WeightIntent.WeightChanged -> setState { copy(weightInput = intent.value) }
            is WeightIntent.DateChanged -> setState { copy(dateInput = intent.value) }
            is WeightIntent.NoteChanged -> setState { copy(noteInput = intent.value) }
            is WeightIntent.RecognizeImage -> recognizeImage(intent.imageUri)
            WeightIntent.ClearPhoto -> setState {
                copy(previewImage = null, ocrNotice = null, source = WeightSource.MANUAL)
            }
            is WeightIntent.RangeChanged -> {
                setState { copy(range = intent.range) }
                applyState(latestUser, latestLogs, intent.range)
            }
            WeightIntent.SubmitWeight -> submitWeight()
        }
    }

    private fun applyState(user: UserProfile?, logs: List<WeightLog>, range: TrendRange) {
        val today = LocalDate.now()
        val sorted = logs.sortedWith(compareBy<WeightLog> { it.recordedDate }.thenBy { it.id })
        val meId = user?.id.orEmpty()
        val myLogs = if (meId.isBlank()) emptyList() else sorted.filter { it.userId == meId }
        val partnerId = user?.partnerId
        val partnerLogs = if (partnerId != null) sorted.filter { it.userId == partnerId } else emptyList()
        val mySeries = buildWeightTrend(sorted, meId, range, today)
        val partnerSeries = partnerId?.let { buildWeightTrend(sorted, it, range, today) } ?: WeightSeries("")
        setState {
            copy(
                logs = sorted,
                myLogs = myLogs,
                partnerLogs = partnerLogs,
                currentUserId = meId,
                myNickname = user?.nickname ?: "我",
                partnerName = user?.partnerNickname,
                isBound = partnerId != null,
                range = range,
                mySeries = mySeries,
                partnerSeries = partnerSeries,
                badges = buildBadges(myLogs),
                target = if (partnerId == null) WeightTarget.ME else target
            )
        }
    }

    private fun recognizeImage(imageUri: String) = viewModelScope.launch {
        if (currentState.isRecognizing) return@launch
        setState { copy(isRecognizing = true, ocrNotice = null) }
        when (val result = ocrEngine.recognize(imageUri)) {
            is AppResult.Success -> {
                val thumbnail = result.data.thumbnail?.asImageBitmap()
                when (val parsed = parseWeightFromOcr(result.data.text)) {
                    is AppResult.Success -> setState {
                        copy(
                            isRecognizing = false,
                            previewImage = thumbnail ?: this.previewImage,
                            weightInput = "%.1f".format(parsed.data.weightKg),
                            source = WeightSource.PHOTO_OCR,
                            ocrNotice = "已识别 %.1f kg，请核对后保存".format(parsed.data.weightKg)
                        )
                    }
                    is AppResult.Failure -> setState {
                        copy(
                            isRecognizing = false,
                            previewImage = thumbnail ?: this.previewImage,
                            ocrNotice = parsed.error.message
                        )
                    }
                }
            }
            is AppResult.Failure -> setState {
                copy(isRecognizing = false, ocrNotice = result.error.message)
            }
        }
    }

    private fun submitWeight() = viewModelScope.launch {
        val numeric = currentState.weightInput.trim().toDoubleOrNull() ?: Double.NaN
        when (val validated = validateWeight(numeric, currentState.dateInput, currentState.noteInput)) {
            is AppResult.Success -> {
                val user = latestUser
                val partnerId = user?.partnerId
                val targetUserId: String = when {
                    currentState.target == WeightTarget.PARTNER && partnerId != null -> partnerId
                    else -> user?.id.orEmpty()
                }
                val entry = validated.data.copy(
                    id = "w_${UUID.randomUUID()}",
                    userId = targetUserId,
                    source = currentState.source
                )
                when (val result = weightRepository.recordWeight(entry)) {
                    is AppResult.Success -> {
                        val forPartner = targetUserId != user?.id
                        setState {
                            copy(
                                showAddSheet = false,
                                noteInput = "",
                                weightInput = "",
                                previewImage = null,
                                source = WeightSource.MANUAL,
                                ocrNotice = null,
                                target = WeightTarget.ME,
                                isRecognizing = false
                            )
                        }
                        val message = if (forPartner) {
                            "已为搭档「${user?.partnerNickname ?: "搭档"}」记录体重 %.1f kg".format(entry.weightKg)
                        } else {
                            "已记录体重 %.1f kg".format(entry.weightKg)
                        }
                        emitEffect(UiEffect.ShowMessage(message))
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
