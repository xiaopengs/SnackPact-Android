package com.snackpact.feature.weight

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snackpact.core.designsystem.SnackColors
import com.snackpact.core.domain.TrendRange
import com.snackpact.core.domain.WeightSeries
import com.snackpact.core.model.WeightSource
import com.snackpact.core.ui.UiEffect
import java.io.File

private val PartnerSeriesColor = SnackColors.AmberWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightRoute(
    onShowMessage: (String) -> Unit,
    viewModel: WeightViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<String?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.onIntent(WeightIntent.RecognizeImage(uri))
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.onIntent(WeightIntent.RecognizeImage(uri.toString()))
        }
    }

    // 使用应用私有缓存目录 + FileProvider 输出拍照结果，不申请存储权限，也不声明 CAMERA 权限（交由系统相机 App 完成拍摄）
    fun launchCamera() {
        val uri = createCaptureUri(context)
        pendingCameraUri = uri.toString()
        cameraLauncher.launch(android.net.Uri.parse(uri.toString()))
    }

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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("体重与自律激励", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = SnackColors.TextPrimary)
                    Text(
                        if (state.isBound) "双人体重实时同步 · 日志自动生成变化趋势" else "记录体重并生成变化趋势，绑定搭档后同步可见",
                        fontSize = 11.sp,
                        color = SnackColors.TextSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.onIntent(WeightIntent.OpenAddSheet)
                            launchCamera()
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Text("拍照", fontSize = 12.sp, color = SnackColors.TextPrimary)
                    }
                    Button(
                        onClick = { viewModel.onIntent(WeightIntent.OpenAddSheet) },
                        colors = ButtonDefaults.buttonColors(containerColor = SnackColors.EmeraldPrimary),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Text("+ 记体重", fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("我的最新体重", fontSize = 11.sp, color = SnackColors.TextSecondary)
                        Text(
                            text = state.latestWeightKg?.let { "%.1f kg".format(it) } ?: "暂无记录",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = SnackColors.TextPrimary
                        )
                        val delta = state.deltaKg
                        Text(
                            text = delta?.let { "阶段 %+.1f kg".format(it) } ?: "记录 2 条后显示变化",
                            fontSize = 10.sp,
                            color = if (delta == null || delta <= 0) SnackColors.EmeraldPrimary else SnackColors.RoseDanger
                        )
                    }
                }
                Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (state.isBound) {
                            Text("搭档（${state.partnerName ?: "搭档"}）最新", fontSize = 11.sp, color = SnackColors.TextSecondary)
                            Text(
                                text = state.partnerLatestKg?.let { "%.1f kg".format(it) } ?: "暂无记录",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = SnackColors.TextPrimary
                            )
                            val partnerDelta = state.partnerSeries.changeKg
                            Text(
                                text = partnerDelta?.let { "近期 %+.1f kg".format(it) } ?: "实时同步中",
                                fontSize = 10.sp,
                                color = if (partnerDelta == null || partnerDelta <= 0) PartnerSeriesColor else SnackColors.RoseDanger
                            )
                        } else {
                            Text("搭档体重", fontSize = 11.sp, color = SnackColors.TextSecondary)
                            Text("未绑定", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = SnackColors.TextSecondary)
                            Text("绑定后可互看并同步记录", fontSize = 10.sp, color = SnackColors.TextSecondary)
                        }
                    }
                }
            }
        }

        item {
            Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("体重变化趋势 (kg)", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TrendRange.entries.forEach { range ->
                                val selected = state.range == range
                                Surface(
                                    color = if (selected) SnackColors.EmeraldPrimary else SnackColors.SurfaceBg,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.clickable { viewModel.onIntent(WeightIntent.RangeChanged(range)) }
                                ) {
                                    Text(
                                        text = range.label,
                                        fontSize = 11.sp,
                                        color = if (selected) Color.White else SnackColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        LegendDot(color = SnackColors.EmeraldPrimary, label = "我（${state.myNickname}）")
                        if (state.isBound) {
                            LegendDot(color = PartnerSeriesColor, label = "搭档（${state.partnerName ?: "搭档"}）")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (state.mySeries.points.size < 2 && (!state.isBound || state.partnerSeries.points.size < 2)) {
                        Text(
                            text = "当前时间范围内至少记录 2 条体重后展示趋势曲线",
                            fontSize = 12.sp,
                            color = SnackColors.TextSecondary,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    } else {
                        WeightTrendChart(
                            mySeries = state.mySeries,
                            partnerSeries = if (state.isBound) state.partnerSeries else null
                        )
                    }
                }
            }
        }

        item {
            Surface(color = SnackColors.CardBg, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("体重记录（双人同步）", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (state.logs.isEmpty()) {
                        Text("暂无记录，点击右上角「+ 记体重」或「拍照」开始追踪", fontSize = 12.sp, color = SnackColors.TextSecondary)
                    } else {
                        state.logs
                            .sortedWith(compareByDescending<com.snackpact.core.model.WeightLog> { it.recordedDate }.thenByDescending { it.id })
                            .take(8)
                            .forEach { log ->
                                val isMine = log.userId == state.currentUserId
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(
                                                color = if (isMine) SnackColors.EmeraldSoft else SnackColors.AmberSoft,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = if (isMine) "我" else state.partnerName ?: "搭档",
                                                    fontSize = 10.sp,
                                                    color = if (isMine) SnackColors.EmeraldPrimary else PartnerSeriesColor,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                            Text(log.dateLabel, fontSize = 11.sp, color = SnackColors.TextSecondary)
                                            if (log.source == WeightSource.PHOTO_OCR) {
                                                Text("拍照识别", fontSize = 10.sp, color = SnackColors.TextSecondary)
                                            }
                                        }
                                        if (log.note.isNotBlank()) {
                                            Text(log.note, fontSize = 11.sp, color = SnackColors.TextSecondary)
                                        }
                                    }
                                    Text(
                                        text = "%.1f kg".format(log.weightKg),
                                        fontSize = 13.sp,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("记录体重", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                if (state.isBound) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TargetChip(
                            label = "记给我（${state.myNickname}）",
                            selected = state.target == WeightTarget.ME,
                            modifier = Modifier.weight(1f)
                        ) { viewModel.onIntent(WeightIntent.TargetChanged(WeightTarget.ME)) }
                        TargetChip(
                            label = "记给搭档（${state.partnerName ?: "搭档"}）",
                            selected = state.target == WeightTarget.PARTNER,
                            modifier = Modifier.weight(1f)
                        ) { viewModel.onIntent(WeightIntent.TargetChanged(WeightTarget.PARTNER)) }
                    }
                }

                Surface(color = SnackColors.SurfaceBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("拍照识别体重（离线 OCR）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SnackColors.TextPrimary)
                        state.previewImage?.let { image ->
                            Image(
                                bitmap = image,
                                contentDescription = "待识别的体重照片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp))
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { launchCamera() },
                                enabled = !state.isRecognizing,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("拍照识别", fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { galleryLauncher.launch("image/*") },
                                enabled = !state.isRecognizing,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("从相册选择", fontSize = 12.sp) }
                        }
                        if (state.isRecognizing) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = SnackColors.EmeraldPrimary)
                                Text("正在本地识别体重数字…", fontSize = 11.sp, color = SnackColors.TextSecondary)
                            }
                        }
                        state.ocrNotice?.let { notice ->
                            Text(
                                text = notice,
                                fontSize = 11.sp,
                                color = if (notice.startsWith("已识别")) SnackColors.EmeraldPrimary else SnackColors.RoseDanger
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = state.weightInput,
                    onValueChange = { viewModel.onIntent(WeightIntent.WeightChanged(it)) },
                    label = { Text("体重 (kg)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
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
                    enabled = !state.isRecognizing,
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

private fun createCaptureUri(context: Context): android.net.Uri {
    val dir = File(context.cacheDir, "ocr").apply { mkdirs() }
    val file = File(dir, "weight_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Text(label, fontSize = 10.sp, color = SnackColors.TextSecondary)
    }
}

@Composable
private fun TargetChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        color = if (selected) SnackColors.EmeraldSoft else SnackColors.SurfaceBg,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) SnackColors.EmeraldPrimary else SnackColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun WeightTrendChart(mySeries: WeightSeries, partnerSeries: WeightSeries?) {
    val allWeights = buildList {
        addAll(mySeries.points.map { it.weightKg })
        partnerSeries?.points?.forEach { add(it.weightKg) }
    }
    if (allWeights.isEmpty()) return
    val minW = allWeights.min() - 0.5
    val maxW = allWeights.max() + 0.5
    val range = (maxW - minW).coerceAtLeast(0.5)
    val allDates = buildList {
        addAll(mySeries.points.map { it.date })
        partnerSeries?.points?.forEach { add(it.date) }
    }.sorted()
    val firstDate = allDates.firstOrNull()?.takeLast(5).orEmpty()
    val lastDate = allDates.lastOrNull()?.takeLast(5).orEmpty()

    Row(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.height(160.dp).width(38.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text("%.1f".format(maxW), fontSize = 9.sp, color = SnackColors.TextSecondary)
            Text("%.1f".format((maxW + minW) / 2), fontSize = 9.sp, color = SnackColors.TextSecondary)
            Text("%.1f".format(minW), fontSize = 9.sp, color = SnackColors.TextSecondary)
        }
        Canvas(modifier = Modifier.weight(1f).height(160.dp)) {
            // 三条水平网格线（上/中/下）
            for (i in 0..2) {
                val y = size.height * i / 2f
                drawLine(
                    color = SnackColors.OutlineSoft,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }
            fun drawSeries(series: WeightSeries, color: Color) {
                val points = series.points
                if (points.isEmpty()) return
                val path = Path()
                points.forEachIndexed { index, point ->
                    val x = if (points.size == 1) size.width / 2f else size.width * index / (points.size - 1)
                    val y = size.height * (1f - ((point.weightKg - minW) / range).toFloat())
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    drawCircle(color = color, radius = 3.5.dp.toPx(), center = Offset(x, y))
                }
                if (points.size >= 2) {
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
            partnerSeries?.let { drawSeries(it, PartnerSeriesColor) }
            drawSeries(mySeries, SnackColors.EmeraldPrimary)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 38.dp, top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(firstDate, fontSize = 9.sp, color = SnackColors.TextSecondary)
        Text(lastDate, fontSize = 9.sp, color = SnackColors.TextSecondary)
    }
}
