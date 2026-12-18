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
    val inviteCodeInput: String = "ORANGE-2026",
    val myInviteCode: String = "SNACK-8842",
    val step: AuthStep = AuthStep.LOGIN,
    val isSubmitting: Boolean = false,
    val isSendingOtp: Boolean = false,
    val errorMessage: String? = null
)

enum class AuthStep { LOGIN, BIND_PARTNER }

sealed interface AuthIntent {
    data class PhoneChanged(val value: String) : AuthIntent
    data class OtpChanged(val value: String) : AuthIntent
    data class InviteCodeChanged(val value: String) : AuthIntent
    data object SendOtp : AuthIntent
    data object SubmitLogin : AuthIntent
    data object SubmitBind : AuthIntent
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
            is AuthIntent.InviteCodeChanged -> setState { copy(inviteCodeInput = intent.value, errorMessage = null) }
            AuthIntent.BackToLogin -> setState { copy(step = AuthStep.LOGIN, errorMessage = null) }
            AuthIntent.SendOtp -> sendOtp()
            AuthIntent.SubmitLogin -> submitLogin()
            AuthIntent.SubmitBind -> submitBind()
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
                    step = AuthStep.BIND_PARTNER
                )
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
}
