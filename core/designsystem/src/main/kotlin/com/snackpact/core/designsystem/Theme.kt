package com.snackpact.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object SnackColors {
    val EmeraldPrimary = Color(0xFF059669)
    val EmeraldSoft = Color(0xFFECFDF5)
    val AmberWarning = Color(0xFFF59E0B)
    val AmberSoft = Color(0xFFFFFBEB)
    val RoseDanger = Color(0xFFEF4444)
    val RoseSoft = Color(0xFFFEF2F2)
    val SurfaceBg = Color(0xFFF8FAFC)
    val CardBg = Color(0xFFFFFFFF)
    val TextPrimary = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF64748B)
    val OutlineSoft = Color(0xFFE2E8F0)
}

private val LightColors = lightColorScheme(
    primary = SnackColors.EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = SnackColors.EmeraldSoft,
    background = SnackColors.SurfaceBg,
    surface = SnackColors.CardBg,
    onSurface = SnackColors.TextPrimary,
    onSurfaceVariant = SnackColors.TextSecondary,
    error = SnackColors.RoseDanger,
    outlineVariant = SnackColors.OutlineSoft
)

@Composable
fun SnackPactTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}
