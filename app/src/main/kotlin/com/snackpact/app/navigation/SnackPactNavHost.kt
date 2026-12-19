package com.snackpact.app.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.snackpact.feature.auth.AuthRoute
import com.snackpact.feature.dashboard.DashboardRoute
import com.snackpact.feature.history.HistoryRoute
import com.snackpact.feature.settings.SettingsRoute
import com.snackpact.feature.weight.WeightRoute
import kotlinx.coroutines.launch

const val AUTH_ROUTE = "auth"

enum class AppRoute(val route: String, val label: String, val icon: ImageVector) {
    DASHBOARD("dashboard", "首页", Icons.Default.Home),
    HISTORY("history", "记录", Icons.Default.History),
    WEIGHT("weight", "体重", Icons.AutoMirrored.Filled.ShowChart),
    SETTINGS("settings", "设置", Icons.Default.Settings)
}

/** 底部导航与仪表盘快捷入口共用的跨 Tab 跳转，避免返回栈无限叠加并保留各 Tab 滚动状态。 */
private fun NavHostController.navigateToTab(tab: AppRoute) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun SnackPactNavHost() {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    val showMessage: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val showBottomBar = currentRoute != AUTH_ROUTE

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    AppRoute.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { navController.navigateToTab(tab) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppRoute.DASHBOARD.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(AUTH_ROUTE) {
                AuthRoute(
                    onFinished = {
                        navController.navigate(AppRoute.DASHBOARD.route) {
                            popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                    onShowMessage = showMessage
                )
            }
            composable(AppRoute.DASHBOARD.route) {
                DashboardRoute(
                    onGoHistory = { navController.navigateToTab(AppRoute.HISTORY) },
                    onGoWeight = { navController.navigateToTab(AppRoute.WEIGHT) },
                    onShowMessage = showMessage
                )
            }
            composable(AppRoute.HISTORY.route) {
                HistoryRoute(onShowMessage = showMessage)
            }
            composable(AppRoute.WEIGHT.route) {
                WeightRoute(onShowMessage = showMessage)
            }
            composable(AppRoute.SETTINGS.route) {
                SettingsRoute(
                    onOpenAuth = {
                        navController.navigate(AUTH_ROUTE) { launchSingleTop = true }
                    },
                    onLoggedOut = {
                        navController.navigate(AUTH_ROUTE) {
                            popUpTo(AppRoute.DASHBOARD.route) { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                    onShowMessage = showMessage
                )
            }
        }
    }
}
