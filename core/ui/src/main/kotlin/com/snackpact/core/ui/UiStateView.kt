package com.snackpact.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.snackpact.core.common.UiState
import com.snackpact.core.designsystem.SnackColors

/**
 * 通用可复用页面状态容器，统一处理 Loading / Empty / Error / Content 四态。
 */
@Composable
fun <T> UiStateView(
    state: UiState<T>,
    emptyText: String = "暂无数据",
    onRetry: (() -> Unit)? = null,
    content: @Composable (T) -> Unit
) {
    when (state) {
        UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = SnackColors.EmeraldPrimary)
        }
        UiState.Empty -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = SnackColors.TextSecondary)
        }
        is UiState.Error -> Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(state.error.message, color = SnackColors.RoseDanger)
            if (onRetry != null) {
                Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) {
                    Text("重试")
                }
            }
        }
        is UiState.Content -> content(state.data)
    }
}
