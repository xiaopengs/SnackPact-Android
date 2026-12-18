package com.snackpact.feature.settings

import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.ReminderScheduler
import com.snackpact.core.domain.ValidateQuotaConfigUseCase
import com.snackpact.core.domain.repository.AuthRepository
import com.snackpact.core.domain.repository.QuotaRepository
import com.snackpact.core.ui.MviViewModel
import com.snackpact.core.ui.UiEffect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject

data class SettingsUiState(
    val partnerName: String? = null,
    val myInviteCode: String = "",
    val isBound: Boolean = false,
    val totalQuota: Int = 4,
    val warnThreshold: Double = 0.80,
    val nightReminderEnabled: Boolean = true,
    val usedCount: Int = 0,
    val showUnbindDialog: Boolean = false
)

sealed interface SettingsIntent {
    data class AdjustTotalQuota(val delta: Int) : SettingsIntent
    data object ToggleNightReminder : SettingsIntent
    data object OpenUnbindDialog : SettingsIntent
    data object CloseUnbindDialog : SettingsIntent
    data object ConfirmUnbind : SettingsIntent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val quotaRepository: QuotaRepository,
    private val validateQuotaConfig: ValidateQuotaConfigUseCase,
    private val reminderScheduler: ReminderScheduler
) : MviViewModel<SettingsUiState, SettingsIntent, UiEffect>(SettingsUiState()) {

    private var currentPairKey: String? = null

    init {
        viewModelScope.launch {
            authRepository.currentUser.collect { user ->
                currentPairKey = user?.pairKey
                setState {
                    copy(
                        partnerName = user?.partnerNickname,
                        myInviteCode = user?.inviteCode.orEmpty(),
                        isBound = user?.pairKey != null
                    )
                }
            }
        }
        viewModelScope.launch {
            authRepository.currentUser.flatMapLatest { user ->
                val pairKey = user?.pairKey
                if (pairKey == null) {
                    flowOf(null)
                } else {
                    quotaRepository.observeQuota(pairKey, YearMonth.now().toString())
                }
            }.collect { quota ->
                if (quota != null) {
                    setState {
                        copy(
                            totalQuota = quota.totalQuota,
                            warnThreshold = quota.warnThreshold,
                            nightReminderEnabled = quota.nightReminderEnabled,
                            usedCount = quota.usedCount
                        )
                    }
                }
            }
        }
    }

    override fun onIntent(intent: SettingsIntent) {
        when (intent) {
            is SettingsIntent.AdjustTotalQuota -> adjustTotalQuota(intent.delta)
            SettingsIntent.ToggleNightReminder -> toggleNightReminder()
            SettingsIntent.OpenUnbindDialog -> setState { copy(showUnbindDialog = true) }
            SettingsIntent.CloseUnbindDialog -> setState { copy(showUnbindDialog = false) }
            SettingsIntent.ConfirmUnbind -> confirmUnbind()
        }
    }

    private fun adjustTotalQuota(delta: Int) = viewModelScope.launch {
        val pairKey = currentPairKey
        if (pairKey == null) {
            emitEffect(UiEffect.ShowMessage("请先绑定搭档，再调整共享额度"))
            return@launch
        }
        val next = currentState.totalQuota + delta
        if (next < currentState.usedCount) {
            emitEffect(UiEffect.ShowMessage("本月已使用 ${currentState.usedCount} 次，总额度不能低于已用次数"))
            return@launch
        }
        when (val validated = validateQuotaConfig(next, currentState.warnThreshold)) {
            is AppResult.Success -> {
                when (val result = quotaRepository.updateQuotaConfig(
                    pairKey = pairKey,
                    monthKey = YearMonth.now().toString(),
                    totalQuota = validated.data.first,
                    warnThreshold = validated.data.second
                )) {
                    is AppResult.Success -> emitEffect(UiEffect.ShowMessage("月度共享额度已更新为 ${validated.data.first} 次"))
                    is AppResult.Failure -> emitEffect(UiEffect.ShowMessage(result.error.message))
                }
            }
            is AppResult.Failure -> emitEffect(UiEffect.ShowMessage(validated.error.message))
        }
    }

    private fun toggleNightReminder() = viewModelScope.launch {
        val pairKey = currentPairKey
        if (pairKey == null) {
            emitEffect(UiEffect.ShowMessage("请先绑定搭档，再设置夜间提醒"))
            return@launch
        }
        val next = !currentState.nightReminderEnabled
        when (val result = quotaRepository.setNightReminder(pairKey, YearMonth.now().toString(), next)) {
            is AppResult.Success -> {
                reminderScheduler.sync(next)
                emitEffect(UiEffect.ShowMessage(if (next) "已开启每日 21:30 防破戒提醒" else "已关闭夜间防破戒提醒"))
            }
            is AppResult.Failure -> emitEffect(UiEffect.ShowMessage(result.error.message))
        }
    }

    private fun confirmUnbind() = viewModelScope.launch {
        val partner = currentState.partnerName ?: "搭档"
        when (val result = authRepository.unbindPartner()) {
            is AppResult.Success -> {
                setState { copy(showUnbindDialog = false) }
                emitEffect(UiEffect.ShowMessage("已解除与「$partner」的绑定"))
            }
            is AppResult.Failure -> {
                setState { copy(showUnbindDialog = false) }
                emitEffect(UiEffect.ShowMessage(result.error.message))
            }
        }
    }
}
