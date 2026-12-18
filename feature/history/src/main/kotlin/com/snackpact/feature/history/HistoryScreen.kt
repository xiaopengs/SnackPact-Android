package com.snackpact.feature.history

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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snackpact.core.designsystem.SnackColors
import com.snackpact.core.designsystem.SnackLogItemRow
import com.snackpact.core.model.LogFilter
import com.snackpact.core.ui.UiEffect

@Composable
fun HistoryRoute(
    onShowMessage: (String) -> Unit,
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            if (effect is UiEffect.ShowMessage) onShowMessage(effect.message)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(SnackColors.SurfaceBg).padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Text("打卡历史记录", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = SnackColors.TextPrimary)
        Text("支持本人短时误触撤回，同步恢复共享额度", fontSize = 12.sp, color = SnackColors.TextSecondary)
        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = state.filter == LogFilter.ALL, onClick = { viewModel.onIntent(HistoryIntent.SetFilter(LogFilter.ALL)) }, label = { Text("全部") })
            FilterChip(selected = state.filter == LogFilter.ME, onClick = { viewModel.onIntent(HistoryIntent.SetFilter(LogFilter.ME)) }, label = { Text("我的") })
            FilterChip(selected = state.filter == LogFilter.PARTNER, onClick = { viewModel.onIntent(HistoryIntent.SetFilter(LogFilter.PARTNER)) }, label = { Text(state.partnerName ?: "搭档") })
        }

        Surface(
            color = SnackColors.CardBg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        ) {
            Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("本月累计消耗", fontSize = 12.sp, color = SnackColors.TextSecondary)
                Text("${state.usedCount} / ${state.totalQuota} 次", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SnackColors.TextPrimary)
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.filteredLogs.isEmpty()) {
                item {
                    Text(
                        text = if (state.isBound) "暂无打卡记录，保持自律中 💪" else "绑定搭档后即可同步双方的夜宵打卡记录",
                        color = SnackColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }
            items(state.filteredLogs, key = { it.id }) { log ->
                SnackLogItemRow(
                    log = log,
                    onUndo = if (log.canUndo) ({ viewModel.onIntent(HistoryIntent.UndoLog(log.id)) }) else null
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
