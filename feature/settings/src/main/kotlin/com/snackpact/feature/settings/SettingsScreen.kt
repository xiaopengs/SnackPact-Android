package com.snackpact.feature.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snackpact.core.designsystem.SnackColors
import com.snackpact.core.ui.SnackConfirmDialog
import com.snackpact.core.ui.UiEffect

@Composable
fun SettingsRoute(
    onOpenAuth: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.onIntent(SettingsIntent.ToggleNightReminder)
        } else {
            onShowMessage("未授予通知权限，无法开启夜间防破戒提醒")
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            if (effect is UiEffect.ShowMessage) onShowMessage(effect.message)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SnackColors.SurfaceBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("搭档与配额设置", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = SnackColors.TextPrimary)

        Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        if (state.isBound) {
                            Text("搭档：${state.partnerName ?: "搭档"}", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("已双向绑定 · 实时同步中", fontSize = 11.sp, color = SnackColors.EmeraldPrimary)
                        } else {
                            Text("尚未绑定搭档", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("绑定后即可共享月度配额", fontSize = 11.sp, color = SnackColors.TextSecondary)
                        }
                    }
                    if (state.isBound) {
                        TextButton(onClick = { viewModel.onIntent(SettingsIntent.OpenUnbindDialog) }) {
                            Text("解绑", color = SnackColors.RoseDanger)
                        }
                    }
                }
                Text("我的邀请码：${state.myInviteCode.ifBlank { "登录后生成" }}", fontSize = 12.sp, color = SnackColors.TextSecondary)
            }
        }

        Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("每月共享夜宵总额度", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("修改后实时同步给搭档", fontSize = 11.sp, color = SnackColors.TextSecondary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.onIntent(SettingsIntent.AdjustTotalQuota(-1)) }) { Text("-") }
                        Text("${state.totalQuota}", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        OutlinedButton(onClick = { viewModel.onIntent(SettingsIntent.AdjustTotalQuota(+1)) }) { Text("+") }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("夜间防破戒提醒（21:30）", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("WorkManager 每日温和推送", fontSize = 11.sp, color = SnackColors.TextSecondary)
                    }
                    Switch(
                        checked = state.nightReminderEnabled,
                        onCheckedChange = {
                            val needsPermission = !state.nightReminderEnabled &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            if (needsPermission) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.onIntent(SettingsIntent.ToggleNightReminder)
                            }
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onOpenAuth,
            colors = ButtonDefaults.buttonColors(containerColor = SnackColors.TextPrimary),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp)
        ) {
            Text(if (state.isBound) "切换账号 / 预览登录流程" else "去绑定搭档")
        }
    }

    if (state.showUnbindDialog) {
        SnackConfirmDialog(
            title = "确认解除搭档绑定？",
            message = "解绑后将不再与「${state.partnerName ?: "搭档"}」共享本月夜宵配额与实时状态同步。",
            confirmText = "确认解绑",
            isDestructive = true,
            onConfirm = { viewModel.onIntent(SettingsIntent.ConfirmUnbind) },
            onDismiss = { viewModel.onIntent(SettingsIntent.CloseUnbindDialog) }
        )
    }
}
