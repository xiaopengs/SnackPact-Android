package com.snackpact.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snackpact.core.model.QuotaStatus
import com.snackpact.core.model.SnackLog

@Composable
fun QuotaRing(
    remaining: Int,
    total: Int,
    status: QuotaStatus,
    breakdownText: String,
    modifier: Modifier = Modifier
) {
    val targetSweep = if (total <= 0) 0f else (remaining.coerceAtLeast(0).toFloat() / total.toFloat()) * 360f
    val animatedSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = tween(durationMillis = 550),
        label = "quotaSweep"
    )
    val ringColor = when (status) {
        QuotaStatus.NORMAL -> SnackColors.EmeraldPrimary
        QuotaStatus.WARNING -> SnackColors.AmberWarning
        QuotaStatus.EXCEEDED -> SnackColors.RoseDanger
    }

    Box(modifier = modifier.size(180.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(168.dp)) {
            val strokeWidth = 14.dp.toPx()
            drawArc(
                color = SnackColors.OutlineSoft,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokeWidth)
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = animatedSweep,
                useCenter = false,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("剩余可用", fontSize = 11.sp, color = SnackColors.TextSecondary)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${remaining.coerceAtLeast(0)}",
                    fontSize = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = SnackColors.TextPrimary
                )
                Text(
                    text = " / $total 次",
                    fontSize = 13.sp,
                    color = SnackColors.TextSecondary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Text(breakdownText, fontSize = 11.sp, color = SnackColors.TextSecondary)
        }
    }
}

@Composable
fun StatusAlertBanner(
    status: QuotaStatus,
    remaining: Int,
    exceededCount: Int = 0,
    modifier: Modifier = Modifier
) {
    if (status == QuotaStatus.NORMAL) return
    val bg = if (status == QuotaStatus.EXCEEDED) SnackColors.RoseSoft else SnackColors.AmberSoft
    val fg = if (status == QuotaStatus.EXCEEDED) SnackColors.RoseDanger else SnackColors.AmberWarning
    val title = if (status == QuotaStatus.EXCEEDED) {
        if (exceededCount > 0) "本月共享夜宵额度已超限 $exceededCount 次！" else "本月共享夜宵额度已用完！"
    } else {
        "本月仅剩 $remaining 次共享额度"
    }
    val desc = if (status == QuotaStatus.EXCEEDED) {
        "继续打卡将触发超限警示并向搭档推送提醒。"
    } else {
        "已接近月度红线，请和搭档一起守住最后的机会！"
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = bg,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = fg)
            Text(desc, fontSize = 11.sp, color = SnackColors.TextPrimary.copy(alpha = 0.8f))
        }
    }
}

@Composable
fun SnackLogItemRow(
    log: SnackLog,
    onUndo: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SnackColors.CardBg,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 0.5.dp
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val badgeBg = if (log.isMine) SnackColors.EmeraldSoft else SnackColors.AmberSoft
            val badgeFg = if (log.isMine) SnackColors.EmeraldPrimary else SnackColors.AmberWarning
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (log.isMine) "我" else log.authorName.filterNot { it.isWhitespace() }.take(1).ifBlank { "搭" },
                    color = badgeFg,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(log.note, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SnackColors.TextPrimary)
                Text("${log.authorName} · ${log.displayTime}", fontSize = 11.sp, color = SnackColors.TextSecondary)
            }
            if (onUndo != null && log.isUndoable()) {
                Surface(
                    onClick = onUndo,
                    color = SnackColors.RoseSoft,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "撤回",
                        color = SnackColors.RoseDanger,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            } else {
                Text("-1 次", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SnackColors.RoseDanger)
            }
        }
    }
}
