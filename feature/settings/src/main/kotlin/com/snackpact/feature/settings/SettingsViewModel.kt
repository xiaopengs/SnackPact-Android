package com.snackpact.feature.settings

import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.AuthValidator
import com.snackpact.core.domain.ReminderScheduler
import com.snackpact.core.domain.ValidateQuotaConfigUseCase
import com.snackpact.core.domain.repository.AuthRepository
import com.snackpact.core.domain.repository.QuotaRepository
import com.snackpact.core.ui.MviViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject

data class SettingsUiState(
    val nickname: String = "",
    val phoneMasked: String = "未绑定",
    val accountId: String = "",
    val partnerName: String? = null,
    val myInviteCode: String = "",
    val isBound: Boolean = false,
    val totalQuota: Int = 4,
    val warnThreshold: Double = 0.80,
    val nightReminderEnabled: Boolean = true,
    val usedCount: Int = 0,
    val showUnbindDialog: Boolean = false,
    val showEditNickname: Boolean = false,
    val nicknameInput: String = "",
    val showLogoutDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val isBusy: Boolean = false
)

sealed interface SettingsIntent {
    data class AdjustTotalQuota(val delta: Int) : SettingsIntent
    data object ToggleNightReminder : SettingsIntent
    data object OpenUnbindDialog : SettingsIntent
    data object CloseUnbindDialog : SettingsIntent
    data object ConfirmUnbind : SettingsIntent
    data object OpenEditNickname : SettingsIntent
    data object CloseEditNickname : SettingsIntent
    data class NicknameChanged(val value: String) : SettingsIntent
    data object SubmitNickname : SettingsIntent
    data object OpenLogoutDialog : SettingsIntent
    data object CloseLogoutDialog : SettingsIntent
    data object ConfirmLogout : SettingsIntent
    data object OpenDeleteDialog : SettingsIntent
    data object CloseDeleteDialog : SettingsIntent
    data object ConfirmDelete : SettingsIntent
}

sealed interface SettingsEffect {
    data class ShowMessage(val message: String) : SettingsEffect
    data object NavigateToAuth : SettingsEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val quotaRepository: QuotaRepository,
    private val validateQuotaConfig: ValidateQuotaConfigUseCase,
    private val reminderScheduler: ReminderScheduler
) : MviViewModel<SettingsUiState, SettingsIntent, SettingsEffect>(SettingsUiState()) {

    private var currentPairKey: String? = null

    init {
        viewModelScope.launch {
            authRepository.currentUser.collect { user ->
                currentPairKey = user?.pairKey
                setState {
                    copy(
                        nickname = user?.nickname.orEmpty(),
                        phoneMasked = AuthValidator.maskPhone(user?.phone),
                        accountId = user?.id?.take(8).orEmpty(),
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
            SettingsIntent.OpenEditNickname -> setState {
                copy(showEditNickname = true, nicknameInput = nickname)
            }
            SettingsIntent.CloseEditNickname -> setState { copy(showEditNickname = false) }
            is SettingsIntent.NicknameChanged -> setState { copy(nicknameInput = intent.value) }
            SettingsIntent.SubmitNickname -> submitNickname()
            SettingsIntent.OpenLogoutDialog -> setState { copy(showLogoutDialog = true) }
            SettingsIntent.CloseLogoutDialog -> setState { copy(showLogoutDialog = false) }
            SettingsIntent.ConfirmLogout -> confirmLogout()
            SettingsIntent.OpenDeleteDialog -> setState { copy(showDeleteDialog = true) }
            SettingsIntent.CloseDeleteDialog -> setState { copy(showDeleteDialog = false) }
            SettingsIntent.ConfirmDelete -> confirmDelete()
        }
    }

    private fun adjustTotalQuota(delta: Int) = viewModelScope.launch {
        val pairKey = currentPairKey
        if (pairKey == null) {
            emitEffect(SettingsEffect.ShowMessage("请先绑定搭档，再调整共享额度"))
            return@launch
        }
        val next = currentState.totalQuota + delta
        if (next < currentState.usedCount) {
            emitEffect(SettingsEffect.ShowMessage("本月已使用 ${currentState.usedCount} 次，总额度不能低于已用次数"))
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
                    is AppResult.Success -> emitEffect(SettingsEffect.ShowMessage("月度共享额度已更新为 ${validated.data.first} 次"))
                    is AppResult.Failure -> emitEffect(SettingsEffect.ShowMessage(result.error.message))
                }
            }
            is AppResult.Failure -> emitEffect(SettingsEffect.ShowMessage(validated.error.message))
        }
    }

    private fun toggleNightReminder() = viewModelScope.launch {
        val pairKey = currentPairKey
        if (pairKey == null) {
            emitEffect(SettingsEffect.ShowMessage("请先绑定搭档，再设置夜间提醒"))
            return@launch
        }
        val next = !currentState.nightReminderEnabled
        when (val result = quotaRepository.setNightReminder(pairKey, YearMonth.now().toString(), next)) {
            is AppResult.Success -> {
                reminderScheduler.sync(next)
                emitEffect(SettingsEffect.ShowMessage(if (next) "已开启每日 21:30 防破戒提醒" else "已关闭夜间防破戒提醒"))
            }
            is AppResult.Failure -> emitEffect(SettingsEffect.ShowMessage(result.error.message))
        }
    }

    private fun confirmUnbind() = viewModelScope.launch {
        val partner = currentState.partnerName ?: "搭档"
        when (val result = authRepository.unbindPartner()) {
            is AppResult.Success -> {
                setState { copy(showUnbindDialog = false) }
                emitEffect(SettingsEffect.ShowMessage("已解除与「$partner」的绑定"))
            }
            is AppResult.Failure -> {
                setState { copy(showUnbindDialog = false) }
                emitEffect(SettingsEffect.ShowMessage(result.error.message))
            }
        }
    }

    private fun submitNickname() = viewModelScope.launch {
        val nickname = currentState.nicknameInput.trim()
        if (!AuthValidator.isValidNickname(nickname)) {
            emitEffect(SettingsEffect.ShowMessage("昵称需为 2~16 位中文、字母、数字或下划线"))
            return@launch
        }
        when (val result = authRepository.updateNickname(nickname)) {
            is AppResult.Success -> {
                setState { copy(showEditNickname = false, nicknameInput = "") }
                emitEffect(SettingsEffect.ShowMessage("昵称已更新为「${result.data.nickname}」"))
            }
            is AppResult.Failure -> emitEffect(SettingsEffect.ShowMessage(result.error.message))
        }
    }

    private fun confirmLogout() = viewModelScope.launch {
        if (currentState.isBusy) return@launch
        setState { copy(isBusy = true) }
        authRepository.logout()
        setState { copy(isBusy = false, showLogoutDialog = false) }
        emitEffect(SettingsEffect.ShowMessage("已退出登录"))
        emitEffect(SettingsEffect.NavigateToAuth)
    }

    private fun confirmDelete() = viewModelScope.launch {
        if (currentState.isBusy) return@launch
        setState { copy(isBusy = true) }
        when (val result = authRepository.deleteAccount()) {
            is AppResult.Success -> {
                setState { copy(isBusy = false, showDeleteDialog = false) }
                emitEffect(SettingsEffect.ShowMessage("账号已注销，相关数据已清除"))
                emitEffect(SettingsEffect.NavigateToAuth)
            }
            is AppResult.Failure -> {
                setState { copy(isBusy = false, showDeleteDialog = false) }
                emitEffect(SettingsEffect.ShowMessage(result.error.message))
            }
        }
    }
}
