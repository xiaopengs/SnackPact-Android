package com.snackpact.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snackpact.core.designsystem.QuotaRing
import com.snackpact.core.designsystem.SnackColors
import com.snackpact.core.designsystem.SnackLogItemRow
import com.snackpact.core.designsystem.StatusAlertBanner
import com.snackpact.core.model.QuotaStatus

@Composable
fun DashboardRoute(
    onGoHistory: () -> Unit,
    onGoWeight: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.effect.collect { eff ->
            if (eff is DashboardEffect.ShowMessage) onShowMessage(eff.message)
        }
    }

    DashboardScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onGoHistory = onGoHistory,
        onGoWeight = onGoWeight
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onIntent: (DashboardIntent) -> Unit,
    onGoHistory: () -> Unit,
    onGoWeight: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SnackColors.SurfaceBg)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(if (state.isBound) "${state.myNickname} & ${state.partnerNickname ?: "搭档"}" else "未绑定搭档", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = SnackColors.TextPrimary)
                    Text(if (state.isBound) "${state.quota.monthKey} · 实时共享配额" else "前往「设置」绑定搭档后开启共享配额", fontSize = 12.sp, color = SnackColors.EmeraldPrimary)
                }
                Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(14.dp)) {
                    Text(
                        text = "连续自律 ${state.streakDays} 天",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SnackColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        item {
            StatusAlertBanner(
                status = state.quotaStatus,
                remaining = state.quota.remainingCount,
                exceededCount = state.quota.exceededCount
            )
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = SnackColors.CardBg,
                shape = RoundedCornerShape(28.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    QuotaRing(
                        remaining = state.quota.remainingCount,
                        total = state.quota.totalQuota,
                        status = state.quotaStatus,
                        breakdownText = "我 ${state.myUsedCount} 次 · 搭档 ${state.partnerUsedCount} 次"
                    )
                    Spacer(Modifier.height(12.dp))
                    val btnColor = when (state.quotaStatus) {
                        QuotaStatus.NORMAL -> SnackColors.EmeraldPrimary
                        QuotaStatus.WARNING -> SnackColors.AmberWarning
                        QuotaStatus.EXCEEDED -> SnackColors.RoseDanger
                    }
                    Button(
                        onClick = { onIntent(DashboardIntent.OpenCheckInSheet) },
                        enabled = state.isBound,
                        colors = ButtonDefaults.buttonColors(containerColor = btnColor),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = if (state.quotaStatus == QuotaStatus.EXCEEDED) "超限夜宵打卡（需确认）" else "夜宵打卡（扣减 1 次额度）",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (state.isBound) {
                        OutlinedButton(
                            onClick = { onIntent(DashboardIntent.SimulatePartnerCheckIn) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("模拟搭档「${state.partnerNickname ?: "搭档"}」实时打卡", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(onClick = onGoWeight, color = SnackColors.CardBg, shape = RoundedCornerShape(18.dp), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("记体重", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SnackColors.TextPrimary)
                        Text(state.latestWeightKg?.let { "当前 %.1f kg".format(it) } ?: "暂无记录", fontSize = 11.sp, color = SnackColors.TextSecondary)
                    }
                }
                Surface(onClick = { onIntent(DashboardIntent.EncouragePartner) }, color = SnackColors.CardBg, shape = RoundedCornerShape(18.dp), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("鼓励${state.partnerNickname ?: "搭档"}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SnackColors.TextPrimary)
                        Text("发送早睡提醒", fontSize = 11.sp, color = SnackColors.TextSecondary)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("最近夜宵动态", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SnackColors.TextPrimary)
                TextButton(onClick = onGoHistory) {
                    Text("查看全部 →", color = SnackColors.EmeraldPrimary, fontSize = 12.sp)
                }
            }
        }

        items(state.recentLogs, key = { it.id }) { log ->
            SnackLogItemRow(
                log = log,
                onUndo = if (log.canUndo) ({ onIntent(DashboardIntent.UndoLog(log.id)) }) else null
            )
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (state.showCheckInSheet) {
        ModalBottomSheet(onDismissRequest = { onIntent(DashboardIntent.DismissCheckInSheet) }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("记录一次夜宵", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                if (state.quotaStatus == QuotaStatus.EXCEEDED) {
                    Text(
                        "本月共享额度已用完！继续打卡将触发超限警示。",
                        color = SnackColors.RoseDanger,
                        fontSize = 12.sp
                    )
                }
                OutlinedTextField(
                    value = state.noteInput,
                    onValueChange = { onIntent(DashboardIntent.NoteChanged(it)) },
                    label = { Text("吃了什么？（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onIntent(DashboardIntent.ConfirmCheckIn) },
                    colors = ButtonDefaults.buttonColors(containerColor = SnackColors.EmeraldPrimary),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("确认打卡并扣减 1 次额度", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}
