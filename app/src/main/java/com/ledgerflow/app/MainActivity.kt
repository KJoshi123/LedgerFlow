package com.ledgerflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ledgerflow.app.ui.MainViewModel
import com.ledgerflow.app.ui.screens.DashboardScreen
import com.ledgerflow.app.ui.screens.SettingsScreen
import com.ledgerflow.app.ui.screens.SpendingScreen
import com.ledgerflow.app.ui.screens.TasksScreen
import com.ledgerflow.app.ui.theme.LedgerFlowTheme

enum class AppTab(val route: String, val label: String, val icon: ImageVector) {
    Dashboard("dashboard", "Overview", Icons.Default.Dashboard),
    Spending("spending", "Spending", Icons.Default.AccountBalanceWallet),
    Tasks("tasks", "Tasks", Icons.Default.CheckCircle),
    Settings("settings", "Setup", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LedgerFlowTheme {
                LedgerFlowRoot()
            }
        }
    }
}

@Composable
private fun LedgerFlowRoot(vm: MainViewModel = viewModel()) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: AppTab.Dashboard.route

    val transactions by vm.transactions.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearStatusMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(AppTab.Dashboard.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = AppTab.Dashboard.route,
            modifier = Modifier.padding(padding)
        ) {
            composable(AppTab.Dashboard.route) {
                DashboardScreen(
                    transactions = transactions,
                    tasks = tasks,
                    onToggleTask = vm::toggleTask,
                    onOpenSpending = { navController.navigate(AppTab.Spending.route) },
                    onOpenTasks = { navController.navigate(AppTab.Tasks.route) }
                )
            }
            composable(AppTab.Spending.route) {
                SpendingScreen(
                    transactions = transactions,
                    onAddManual = vm::addManualTransaction,
                    onDelete = vm::deleteTransaction,
                    onScanSms = vm::scanSmsInbox
                )
            }
            composable(AppTab.Tasks.route) {
                TasksScreen(
                    tasks = tasks,
                    onAddTask = vm::addTask,
                    onToggleTask = vm::toggleTask,
                    onDeleteTask = vm::deleteTask
                )
            }
            composable(AppTab.Settings.route) {
                SettingsScreen(
                    isNotificationAccessEnabled = vm::isNotificationListenerEnabled,
                    onScanSms = vm::scanSmsInbox
                )
            }
        }
    }
}
