package com.snackpact.core.common

/**
 * 通用页面级数据状态契约，与 core:ui 中的 UiStateView 配套使用。
 */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object Empty : UiState<Nothing>
    data class Error(val error: AppError) : UiState<Nothing>
    data class Content<out T>(val data: T) : UiState<T>
}
