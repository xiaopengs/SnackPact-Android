package com.snackpact.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snackpact.core.designsystem.SnackColors

@Composable
fun AuthRoute(
    onFinished: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // 系统返回键在账号流程内回退上一步，而不是直接退出登录页
    BackHandler(enabled = state.step != AuthStep.LOGIN) {
        when (state.step) {
            AuthStep.BIND_PARTNER -> viewModel.onIntent(AuthIntent.BackToProfile)
            AuthStep.PROFILE -> viewModel.onIntent(AuthIntent.BackToLogin)
            AuthStep.LOGIN -> Unit
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            when (effect) {
                AuthEffect.NavigateHome -> onFinished()
                is AuthEffect.ShowMessage -> onShowMessage(effect.message)
            }
        }
    }

    AuthScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onSkipToMain = onFinished
    )
}

@Composable
fun AuthScreen(
    state: AuthUiState,
    onIntent: (AuthIntent) -> Unit,
    onSkipToMain: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SnackColors.SurfaceBg)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("夜宵契约", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = SnackColors.TextPrimary)
        Text(
            text = when (state.step) {
                AuthStep.LOGIN -> "手机号验证码登录 / 注册，首次登录自动创建账号档案。"
                AuthStep.PROFILE -> "设置昵称，让搭档在共享记录里认出你。"
                AuthStep.BIND_PARTNER -> "输入搭档的邀请码完成双向绑定，也可稍后再绑。"
            },
            fontSize = 13.sp,
            color = SnackColors.TextSecondary,
            modifier = Modifier.padding(top = 6.dp)
        )
        Spacer(Modifier.height(12.dp))
        StepIndicator(current = state.step)
        Spacer(Modifier.height(16.dp))

        when (state.step) {
            AuthStep.LOGIN -> {
                Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(24.dp)) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = state.phone,
                            onValueChange = { onIntent(AuthIntent.PhoneChanged(it)) },
                            label = { Text("手机号（Supabase Auth）") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = state.otp,
                                onValueChange = { onIntent(AuthIntent.OtpChanged(it)) },
                                label = { Text("短信验证码") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { onIntent(AuthIntent.SendOtp) },
                                enabled = !state.isSendingOtp,
                                modifier = Modifier.height(56.dp)
                            ) {
                                Text(if (state.isSendingOtp) "发送中…" else "获取验证码")
                            }
                        }
                        state.errorMessage?.let {
                            Text(it, color = SnackColors.RoseDanger, fontSize = 12.sp)
                        }
                        Button(
                            onClick = { onIntent(AuthIntent.SubmitLogin) },
                            enabled = !state.isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = SnackColors.EmeraldPrimary),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(if (state.isSubmitting) "登录中..." else "登录 / 注册")
                        }
                    }
                }
            }

            AuthStep.PROFILE -> {
                Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(24.dp)) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("设置昵称", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = SnackColors.TextPrimary)
                        OutlinedTextField(
                            value = state.nickname,
                            onValueChange = { onIntent(AuthIntent.NicknameChanged(it)) },
                            label = { Text("昵称（2~16 位）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        state.errorMessage?.let {
                            Text(it, color = SnackColors.RoseDanger, fontSize = 12.sp)
                        }
                        Button(
                            onClick = { onIntent(AuthIntent.SubmitProfile) },
                            enabled = !state.isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = SnackColors.EmeraldPrimary),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(if (state.isSubmitting) "保存中..." else "下一步：绑定搭档")
                        }
                        TextButton(onClick = { onIntent(AuthIntent.BackToLogin) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text("返回上一步")
                        }
                    }
                }
            }

            AuthStep.BIND_PARTNER -> {
                Surface(color = SnackColors.EmeraldSoft, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("我的专属邀请码", fontSize = 12.sp, color = SnackColors.EmeraldPrimary)
                        Text(state.myInviteCode, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = SnackColors.TextPrimary)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(24.dp)) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = state.inviteCodeInput,
                            onValueChange = { onIntent(AuthIntent.InviteCodeChanged(it)) },
                            label = { Text("输入搭档邀请码") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        state.errorMessage?.let {
                            Text(it, color = SnackColors.RoseDanger, fontSize = 12.sp)
                        }
                        Button(
                            onClick = { onIntent(AuthIntent.SubmitBind) },
                            enabled = !state.isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = SnackColors.TextPrimary),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("立即绑定并进入首页")
                        }
                        TextButton(onClick = { onIntent(AuthIntent.SkipBind) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text("稍后再说，先进入首页", color = SnackColors.EmeraldPrimary)
                        }
                        TextButton(onClick = { onIntent(AuthIntent.BackToProfile) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text("返回上一步")
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onSkipToMain, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("跳过并返回仪表盘预览", color = SnackColors.TextSecondary)
        }
    }
}

@Composable
private fun StepIndicator(current: AuthStep) {
    val steps = listOf(
        AuthStep.LOGIN to "1 登录/注册",
        AuthStep.PROFILE to "2 设置昵称",
        AuthStep.BIND_PARTNER to "3 绑定搭档"
    )
    val currentIndex = steps.indexOfFirst { it.first == current }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { index, (_, label) ->
            val active = index <= currentIndex
            Surface(
                color = if (active) SnackColors.EmeraldSoft else SnackColors.CardBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    color = if (active) SnackColors.EmeraldPrimary else SnackColors.TextSecondary,
                    fontWeight = if (index == currentIndex) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}
