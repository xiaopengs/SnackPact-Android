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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snackpact.core.designsystem.SnackColors
import com.snackpact.core.ui.SnackConfirmDialog

@Composable
fun SettingsRoute(
    onOpenAuth: () -> Unit,
    onLoggedOut: () -> Unit,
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
            when (effect) {
                is SettingsEffect.ShowMessage -> onShowMessage(effect.message)
                SettingsEffect.NavigateToAuth -> onLoggedOut()
            }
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
        Text("账号与搭档设置", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = SnackColors.TextPrimary)

        // 账号体系：账号资料 / 邀请码 / 退出登录 / 注销账号
        Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.nickname.ifBlank { "未设置昵称" },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = SnackColors.TextPrimary
                        )
                        Text(
                            text = "手机号 ${state.phoneMasked} · 账号 ID ${state.accountId.ifBlank { "--" }}",
                            fontSize = 11.sp,
                            color = SnackColors.TextSecondary
                        )
                    }
                    TextButton(onClick = { viewModel.onIntent(SettingsIntent.OpenEditNickname) }) {
                        Text("编辑昵称")
                    }
                }
                Text("我的邀请码：${state.myInviteCode.ifBlank { "登录后生成" }}", fontSize = 12.sp, color = SnackColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.onIntent(SettingsIntent.OpenLogoutDialog) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("退出登录", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { viewModel.onIntent(SettingsIntent.OpenDeleteDialog) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("注销账号", fontSize = 12.sp, color = SnackColors.RoseDanger)
                    }
                }
            }
        }

        Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        if (state.isBound) {
                            Text("搭档：${state.partnerName ?: "搭档"}", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("已双向绑定 · 实时同步中", fontSize = 11.sp, color = SnackColors.EmeraldPrimary)
                        } else {
                            Text("尚未绑定搭档", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("绑定后即可共享月度配额与体重记录", fontSize = 11.sp, color = SnackColors.TextSecondary)
                        }
                    }
                    if (state.isBound) {
                        TextButton(onClick = { viewModel.onIntent(SettingsIntent.OpenUnbindDialog) }) {
                            Text("解绑", color = SnackColors.RoseDanger)
                        }
                    }
                }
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

        Text(
            text = "账号体系：手机号验证码登录/注册 · 首次登录建档并设置昵称 · 邀请码双向绑定搭档 · 支持修改昵称、退出登录与注销账号（注销会同步清除配额、打卡与体重数据）。",
            fontSize = 10.sp,
            color = SnackColors.TextSecondary
        )
    }

    if (state.showUnbindDialog) {
        SnackConfirmDialog(
            title = "确认解除搭档绑定？",
            message = "解绑后将不再与「${state.partnerName ?: "搭档"}」共享本月夜宵配额、实时状态同步与体重记录。",
            confirmText = "确认解绑",
            isDestructive = true,
            onConfirm = { viewModel.onIntent(SettingsIntent.ConfirmUnbind) },
            onDismiss = { viewModel.onIntent(SettingsIntent.CloseUnbindDialog) }
        )
    }

    if (state.showEditNickname) {
        AlertDialog(
            onDismissRequest = { viewModel.onIntent(SettingsIntent.CloseEditNickname) },
            title = { Text("修改昵称") },
            text = {
                OutlinedTextField(
                    value = state.nicknameInput,
                    onValueChange = { viewModel.onIntent(SettingsIntent.NicknameChanged(it)) },
                    label = { Text("昵称（2~16 位）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.onIntent(SettingsIntent.SubmitNickname) }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onIntent(SettingsIntent.CloseEditNickname) }) { Text("取消") }
            }
        )
    }

    if (state.showLogoutDialog) {
        SnackConfirmDialog(
            title = "确认退出登录？",
            message = "退出后需重新使用手机号验证码登录，已绑定的搭档关系会保留。",
            confirmText = "退出登录",
            isDestructive = false,
            onConfirm = { viewModel.onIntent(SettingsIntent.ConfirmLogout) },
            onDismiss = { viewModel.onIntent(SettingsIntent.CloseLogoutDialog) }
        )
    }

    if (state.showDeleteDialog) {
        SnackConfirmDialog(
            title = "确认注销账号？",
            message = "注销后账号档案、体重记录与夜宵打卡记录将被清除且无法恢复，搭档也会被自动解绑。",
            confirmText = "确认注销",
            isDestructive = true,
            onConfirm = { viewModel.onIntent(SettingsIntent.ConfirmDelete) },
            onDismiss = { viewModel.onIntent(SettingsIntent.CloseDeleteDialog) }
        )
    }
}
