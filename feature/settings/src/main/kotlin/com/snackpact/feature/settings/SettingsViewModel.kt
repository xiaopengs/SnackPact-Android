package com.snackpact.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.AuthRepository
import com.snackpact.core.data.QuotaRepository
import com.snackpact.core.domain.ValidateQuotaConfigUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val partnerName: String = "小橘",
    val myInviteCode: String = "SNACK-8842",
    val totalQuota: Int = 4,
    val warnThreshold: Double = 0.80,
    val nightReminderEnabled: Boolean = true,
    val showUnbindDialog: Boolean = false
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val quotaRepository: QuotaRepository,
    private val validateQuotaConfig: ValidateQuotaConfigUseCase
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())

    private companion object {
        const val PAIR_KEY = "demo_pair_azhe_xiaoju"
        const val MONTH_KEY = "2026-12"
    }
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            quotaRepository.observeQuota(PAIR_KEY, MONTH_KEY).collect { q ->
                _state.update {
                    it.copy(
                        totalQuota = q.totalQuota,
                        warnThreshold = q.warnThreshold,
                        nightReminderEnabled = q.nightReminderEnabled
                    )
                }
            }
        }
    }

    fun adjustTotalQuota(delta: Int) = viewModelScope.launch {
        val next = state.value.totalQuota + delta
        when (val validated = validateQuotaConfig(next, state.value.warnThreshold)) {
            is AppResult.Success -> {
                quotaRepository.updateQuotaConfig(PAIR_KEY, MONTH_KEY, validated.data.first, validated.data.second)
                _messages.tryEmit("月度共享额度已更新为 ${validated.data.first} 次")
            }
            is AppResult.Failure -> _messages.tryEmit(validated.error.message)
        }
    }

    fun toggleNightReminder() = viewModelScope.launch {
        val next = !state.value.nightReminderEnabled
        quotaRepository.setNightReminder(PAIR_KEY, MONTH_KEY, next)
        _messages.tryEmit(if (next) "已开启每日 21:30 防破戒提醒" else "已关闭夜间防破戒提醒")
    }

    fun openUnbindDialog() = _state.update { it.copy(showUnbindDialog = true) }
    fun closeUnbindDialog() = _state.update { it.copy(showUnbindDialog = false) }

    fun confirmUnbind(onUnbound: () -> Unit) = viewModelScope.launch {
        authRepository.unbindPartner()
        _state.update { it.copy(showUnbindDialog = false) }
        _messages.tryEmit("已解除与「小橘」的绑定")
        onUnbound()
    }
}
