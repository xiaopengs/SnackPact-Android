package com.snackpact.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snackpact.core.common.AppResult
import com.snackpact.core.data.AuthRepository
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
) : ViewModel() {
    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    private val _effect = MutableSharedFlow<AuthEffect>(extraBufferCapacity = 8)
    val effect: SharedFlow<AuthEffect> = _effect.asSharedFlow()

    fun onIntent(intent: AuthIntent) {
        when (intent) {
            is AuthIntent.PhoneChanged -> _state.update { it.copy(phone = intent.value, errorMessage = null) }
            is AuthIntent.OtpChanged -> _state.update { it.copy(otp = intent.value, errorMessage = null) }
            is AuthIntent.InviteCodeChanged -> _state.update { it.copy(inviteCodeInput = intent.value, errorMessage = null) }
            AuthIntent.BackToLogin -> _state.update { it.copy(step = AuthStep.LOGIN, errorMessage = null) }
            AuthIntent.SendOtp -> sendOtp()
            AuthIntent.SubmitLogin -> submitLogin()
            AuthIntent.SubmitBind -> submitBind()
        }
    }

    private fun sendOtp() = viewModelScope.launch {
        if (state.value.isSendingOtp) return@launch
        _state.update { it.copy(isSendingOtp = true, errorMessage = null) }
        when (val result = authRepository.sendOtp(state.value.phone)) {
            is AppResult.Success -> {
                _state.update { it.copy(isSendingOtp = false) }
                _effect.tryEmit(AuthEffect.ShowMessage("验证码已发送，请查收短信"))
            }
            is AppResult.Failure -> _state.update {
                it.copy(isSendingOtp = false, errorMessage = result.error.message)
            }
        }
    }

    private fun submitLogin() = viewModelScope.launch {
        if (state.value.isSubmitting) return@launch
        _state.update { it.copy(isSubmitting = true, errorMessage = null) }
        when (val result = authRepository.loginWithPhone(state.value.phone, state.value.otp)) {
            is AppResult.Success -> _state.update {
                it.copy(
                    isSubmitting = false,
                    myInviteCode = result.data.inviteCode,
                    step = AuthStep.BIND_PARTNER
                )
            }
            is AppResult.Failure -> _state.update {
                it.copy(isSubmitting = false, errorMessage = result.error.message)
            }
        }
    }

    private fun submitBind() = viewModelScope.launch {
        if (state.value.isSubmitting) return@launch
        _state.update { it.copy(isSubmitting = true, errorMessage = null) }
        when (val result = authRepository.bindPartner(state.value.inviteCodeInput)) {
            is AppResult.Success -> {
                _state.update { it.copy(isSubmitting = false) }
                _effect.tryEmit(AuthEffect.ShowMessage("已成功绑定搭档「${result.data.partnerNickname ?: "搭档"}」"))
                _effect.tryEmit(AuthEffect.NavigateHome)
            }
            is AppResult.Failure -> _state.update {
                it.copy(isSubmitting = false, errorMessage = result.error.message)
            }
        }
    }
}
