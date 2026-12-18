package com.snackpact.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.AuthRepository
import com.snackpact.core.data.QuotaRepository
import com.snackpact.core.domain.ValidateQuotaConfigUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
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
    val showUnbindDialog: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val quotaRepository: QuotaRepository,
    private val validateQuotaConfig: ValidateQuotaConfigUseCase
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var currentPairKey: String? = null

    init {
        viewModelScope.launch {
            authRepository.currentUser.collect { user ->
                currentPairKey = user?.pairKey
                _state.update {
                    it.copy(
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
                    _state.update {
                        it.copy(
                            totalQuota = quota.totalQuota,
                            warnThreshold = quota.warnThreshold,
                            nightReminderEnabled = quota.nightReminderEnabled
                        )
                    }
                }
            }
        }
    }

    fun adjustTotalQuota(delta: Int) = viewModelScope.launch {
        val pairKey = currentPairKey
        if (pairKey == null) {
            _messages.tryEmit("请先绑定搭档，再调整共享额度")
            return@launch
        }
        val next = state.value.totalQuota + delta
        when (val validated = validateQuotaConfig(next, state.value.warnThreshold)) {
            is AppResult.Success -> {
                when (val result = quotaRepository.updateQuotaConfig(
                    pairKey = pairKey,
                    monthKey = YearMonth.now().toString(),
                    totalQuota = validated.data.first,
                    warnThreshold = validated.data.second
                )) {
                    is AppResult.Success -> _messages.tryEmit("月度共享额度已更新为 ${validated.data.first} 次")
                    is AppResult.Failure -> _messages.tryEmit(result.error.message)
                }
            }
            is AppResult.Failure -> _messages.tryEmit(validated.error.message)
        }
    }

    fun toggleNightReminder() = viewModelScope.launch {
        val pairKey = currentPairKey
        if (pairKey == null) {
            _messages.tryEmit("请先绑定搭档，再设置夜间提醒")
            return@launch
        }
        val next = !state.value.nightReminderEnabled
        when (val result = quotaRepository.setNightReminder(pairKey, YearMonth.now().toString(), next)) {
            is AppResult.Success -> _messages.tryEmit(if (next) "已开启每日 21:30 防破戒提醒" else "已关闭夜间防破戒提醒")
            is AppResult.Failure -> _messages.tryEmit(result.error.message)
        }
    }

    fun openUnbindDialog() = _state.update { it.copy(showUnbindDialog = true) }
    fun closeUnbindDialog() = _state.update { it.copy(showUnbindDialog = false) }

    fun confirmUnbind() = viewModelScope.launch {
        val partner = state.value.partnerName ?: "搭档"
        when (val result = authRepository.unbindPartner()) {
            is AppResult.Success -> {
                _state.update { it.copy(showUnbindDialog = false) }
                _messages.tryEmit("已解除与「$partner」的绑定")
            }
            is AppResult.Failure -> {
                _state.update { it.copy(showUnbindDialog = false) }
                _messages.tryEmit(result.error.message)
            }
        }
    }
}
