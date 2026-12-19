package com.snackpact.feature.auth

import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.domain.AuthValidator
import com.snackpact.core.domain.repository.AuthRepository
import com.snackpact.core.ui.MviViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val phone: String = "13800138000",
    val otp: String = "684210",
    val nickname: String = "",
    val inviteCodeInput: String = "ORANGE-2026",
    val myInviteCode: String = "SNACK-8842",
    val step: AuthStep = AuthStep.LOGIN,
    val isSubmitting: Boolean = false,
    val isSendingOtp: Boolean = false,
    val errorMessage: String? = null
)

/** 账号流程：手机号验证码登录/注册 → 设置昵称 → 绑定搭档（可跳过）。 */
enum class AuthStep { LOGIN, PROFILE, BIND_PARTNER }

sealed interface AuthIntent {
    data class PhoneChanged(val value: String) : AuthIntent
    data class OtpChanged(val value: String) : AuthIntent
    data class NicknameChanged(val value: String) : AuthIntent
    data class InviteCodeChanged(val value: String) : AuthIntent
    data object SendOtp : AuthIntent
    data object SubmitLogin : AuthIntent
    data object SubmitProfile : AuthIntent
    data object SubmitBind : AuthIntent
    data object SkipBind : AuthIntent
    data object BackToProfile : AuthIntent
    data object BackToLogin : AuthIntent
}

sealed interface AuthEffect {
    data object NavigateHome : AuthEffect
    data class ShowMessage(val message: String) : AuthEffect
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : MviViewModel<AuthUiState, AuthIntent, AuthEffect>(AuthUiState()) {

    override fun onIntent(intent: AuthIntent) {
        when (intent) {
            is AuthIntent.PhoneChanged -> setState { copy(phone = intent.value, errorMessage = null) }
            is AuthIntent.OtpChanged -> setState { copy(otp = intent.value, errorMessage = null) }
            is AuthIntent.NicknameChanged -> setState { copy(nickname = intent.value, errorMessage = null) }
            is AuthIntent.InviteCodeChanged -> setState { copy(inviteCodeInput = intent.value, errorMessage = null) }
            AuthIntent.BackToLogin -> setState { copy(step = AuthStep.LOGIN, errorMessage = null) }
            AuthIntent.BackToProfile -> setState { copy(step = AuthStep.PROFILE, errorMessage = null) }
            AuthIntent.SendOtp -> sendOtp()
            AuthIntent.SubmitLogin -> submitLogin()
            AuthIntent.SubmitProfile -> submitProfile()
            AuthIntent.SubmitBind -> submitBind()
            AuthIntent.SkipBind -> emitEffect(AuthEffect.NavigateHome)
        }
    }

    private fun sendOtp() = viewModelScope.launch {
        if (currentState.isSendingOtp) return@launch
        if (!AuthValidator.isValidPhone(currentState.phone)) {
            setState { copy(errorMessage = "请输入正确的 11 位手机号") }
            return@launch
        }
        setState { copy(isSendingOtp = true, errorMessage = null) }
        when (val result = authRepository.sendOtp(currentState.phone)) {
            is AppResult.Success -> {
                setState { copy(isSendingOtp = false) }
                emitEffect(AuthEffect.ShowMessage("验证码已发送，请查收短信"))
            }
            is AppResult.Failure -> setState {
                copy(isSendingOtp = false, errorMessage = result.error.message)
            }
        }
    }

    private fun submitLogin() = viewModelScope.launch {
        if (currentState.isSubmitting) return@launch
        if (!AuthValidator.isValidPhone(currentState.phone)) {
            setState { copy(errorMessage = "请输入正确的 11 位手机号") }
            return@launch
        }
        if (!AuthValidator.isValidOtp(currentState.otp)) {
            setState { copy(errorMessage = "请输入 6 位短信验证码") }
            return@launch
        }
        setState { copy(isSubmitting = true, errorMessage = null) }
        when (val result = authRepository.loginWithPhone(currentState.phone, currentState.otp)) {
            is AppResult.Success -> setState {
                copy(
                    isSubmitting = false,
                    myInviteCode = result.data.inviteCode,
                    nickname = result.data.nickname.takeUnless { it.isBlank() || it == DEFAULT_NICKNAME }.orEmpty(),
                    step = AuthStep.PROFILE
                )
            }
            is AppResult.Failure -> setState {
                copy(isSubmitting = false, errorMessage = result.error.message)
            }
        }
    }

    private fun submitProfile() = viewModelScope.launch {
        if (currentState.isSubmitting) return@launch
        val nickname = currentState.nickname.trim()
        if (!AuthValidator.isValidNickname(nickname)) {
            setState { copy(errorMessage = "昵称需为 2~16 位中文、字母、数字或下划线") }
            return@launch
        }
        setState { copy(isSubmitting = true, errorMessage = null) }
        when (val result = authRepository.updateNickname(nickname)) {
            is AppResult.Success -> {
                setState {
                    copy(
                        isSubmitting = false,
                        nickname = result.data.nickname,
                        myInviteCode = result.data.inviteCode,
                        step = AuthStep.BIND_PARTNER
                    )
                }
                emitEffect(AuthEffect.ShowMessage("昵称已设置为「${result.data.nickname}」"))
            }
            is AppResult.Failure -> setState {
                copy(isSubmitting = false, errorMessage = result.error.message)
            }
        }
    }

    private fun submitBind() = viewModelScope.launch {
        if (currentState.isSubmitting) return@launch
        setState { copy(isSubmitting = true, errorMessage = null) }
        when (val result = authRepository.bindPartner(currentState.inviteCodeInput)) {
            is AppResult.Success -> {
                setState { copy(isSubmitting = false) }
                emitEffect(AuthEffect.ShowMessage("已成功绑定搭档「${result.data.partnerNickname ?: "搭档"}」"))
                emitEffect(AuthEffect.NavigateHome)
            }
            is AppResult.Failure -> setState {
                copy(isSubmitting = false, errorMessage = result.error.message)
            }
        }
    }

    companion object {
        private const val DEFAULT_NICKNAME = "夜宵契约用户"
    }
}
