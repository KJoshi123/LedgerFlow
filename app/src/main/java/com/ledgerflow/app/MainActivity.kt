package com.ledgerflow.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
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
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ledgerflow.app.data.local.entity.CaptureSource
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
    Settings("settings", "AI & Import", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)
        setContent {
            LedgerFlowTheme {
                LedgerFlowRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                vm.importPastedText(sharedText, CaptureSource.SHARE)
            }
        }
    }
}

@Composable
private fun LedgerFlowRoot(vm: MainViewModel) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: AppTab.Dashboard.route

    val isOnline by vm.isOnline.collectAsState()
    val transactions by vm.transactions.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val learnedRules by vm.learnedRules.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()
    val isImporting by vm.isImporting.collectAsState()
    val isCategorizing by vm.isCategorizing.collectAsState()
    val lookupResult by vm.lookupResult.collectAsState()
    val geminiApiKey by vm.geminiApiKey.collectAsState()
    val autoWebLookup by vm.autoWebLookup.collectAsState()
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
                    isOnline = isOnline,
                    onToggleTask = vm::toggleTask,
                    onOpenSpending = {
                        navController.navigate(AppTab.Spending.route) {
                            popUpTo(AppTab.Dashboard.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenTasks = {
                        navController.navigate(AppTab.Tasks.route) {
                            popUpTo(AppTab.Dashboard.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(AppTab.Spending.route) {
                SpendingScreen(
                    transactions = transactions,
                    isOnline = isOnline,
                    isImporting = isImporting,
                    isCategorizing = isCategorizing,
                    lookupResult = lookupResult,
                    extractUpiId = vm::extractUpiId,
                    onAddManual = vm::addManualTransaction,
                    onDelete = vm::deleteTransaction,
                    onImportStatement = vm::importStatementUri,
                    onPasteText = { vm.importPastedText(it, CaptureSource.SHARE) },
                    onSmartCategorizeAll = vm::smartCategorizeAllUncategorized,
                    onLookupMerchantOnline = vm::lookupMerchantOnline,
                    onSetCategoryAndLearn = { tx, cat -> vm.setTransactionCategoryAndLearn(tx, cat) },
                    onUpdateComment = vm::updateTransactionComment,
                    onClearLookup = vm::clearLookupResult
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
                    isImporting = isImporting,
                    geminiApiKey = geminiApiKey,
                    autoWebLookup = autoWebLookup,
                    learnedRules = learnedRules,
                    onImportStatement = vm::importStatementUri,
                    onSaveGeminiKey = vm::saveGeminiApiKey,
                    onToggleAutoWebLookup = vm::setAutoWebLookup,
                    onDeleteRule = vm::deleteLearnedRule
                )
            }
        }
    }
}
