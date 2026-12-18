package com.snackpact.feature.weight

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snackpact.core.designsystem.SnackColors
import com.snackpact.core.ui.UiEffect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightRoute(
    onShowMessage: (String) -> Unit,
    viewModel: WeightViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            if (effect is UiEffect.ShowMessage) onShowMessage(effect.message)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(SnackColors.SurfaceBg).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("体重与自律激励", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = SnackColors.TextPrimary)
                    Text("夜宵减少与体重趋势对比追踪", fontSize = 12.sp, color = SnackColors.TextSecondary)
                }
                Button(
                    onClick = { viewModel.onIntent(WeightIntent.OpenAddSheet) },
                    colors = ButtonDefaults.buttonColors(containerColor = SnackColors.EmeraldPrimary),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("+ 记体重", fontSize = 12.sp)
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("最新体重", fontSize = 11.sp, color = SnackColors.TextSecondary)
                        Text(state.latestWeightKg?.let { "%.1f kg".format(it) } ?: "暂无记录", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("阶段变化", fontSize = 11.sp, color = SnackColors.TextSecondary)
                        val delta = state.deltaKg
                        val deltaColor = if (delta == null || delta <= 0) SnackColors.EmeraldPrimary else SnackColors.RoseDanger
                        Text(
                            text = delta?.let { "%+.1f kg".format(it) } ?: "--",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = deltaColor
                        )
                    }
                }
            }
        }

        item {
            Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("近期体重变化趋势 (kg)", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    if (state.logs.size < 2) {
                        Text(
                            text = "至少记录 2 条体重后展示趋势曲线",
                            fontSize = 12.sp,
                            color = SnackColors.TextSecondary,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                    Canvas(modifier = Modifier.fillMaxWidth().height(if (state.logs.size >= 2) 160.dp else 0.dp)) {
                        if (state.logs.size >= 2) {
                            val minW = state.logs.minOf { it.weightKg } - 0.5
                            val maxW = state.logs.maxOf { it.weightKg } + 0.5
                            val range = (maxW - minW).coerceAtLeast(0.5)
                            val path = Path()
                            state.logs.forEachIndexed { idx, entry ->
                                val x = size.width * idx / (state.logs.size - 1).coerceAtLeast(1)
                                val y = size.height * (1f - ((entry.weightKg - minW) / range).toFloat())
                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                drawCircle(color = SnackColors.EmeraldPrimary, radius = 5.dp.toPx(), center = Offset(x, y))
                            }
                            drawPath(
                                path = path,
                                color = SnackColors.EmeraldPrimary,
                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }
                }
            }
        }

        item {
            Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("近期体重记录", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (state.logs.isEmpty()) {
                        Text("暂无记录，点击右上角「+ 记体重」开始追踪", fontSize = 12.sp, color = SnackColors.TextSecondary)
                    } else {
                        state.logs.takeLast(5).reversed().forEach { log ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(log.dateLabel, fontSize = 12.sp, color = SnackColors.TextSecondary)
                                Text(
                                    text = "%.1f kg%s".format(log.weightKg, if (log.note.isBlank()) "" else " · ${log.note}"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SnackColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("自律里程碑徽章", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (state.badges.isEmpty()) {
                        Text("记录体重后解锁自律徽章", fontSize = 12.sp, color = SnackColors.TextSecondary)
                    }
                    state.badges.forEach { badge ->
                        Surface(
                            color = if (badge.unlocked) SnackColors.EmeraldSoft else SnackColors.SurfaceBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(badge.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(badge.subtitle, fontSize = 11.sp, color = if (badge.unlocked) SnackColors.EmeraldPrimary else SnackColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (state.showAddSheet) {
        ModalBottomSheet(onDismissRequest = { viewModel.onIntent(WeightIntent.CloseAddSheet) }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("记录今日体重", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                OutlinedTextField(
                    value = state.weightInput,
                    onValueChange = { viewModel.onIntent(WeightIntent.WeightChanged(it)) },
                    label = { Text("体重 (kg)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.dateInput,
                    onValueChange = { viewModel.onIntent(WeightIntent.DateChanged(it)) },
                    label = { Text("日期 (MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.noteInput,
                    onValueChange = { viewModel.onIntent(WeightIntent.NoteChanged(it)) },
                    label = { Text("备注（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.onIntent(WeightIntent.SubmitWeight) },
                    colors = ButtonDefaults.buttonColors(containerColor = SnackColors.TextPrimary),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("保存体重记录", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}
