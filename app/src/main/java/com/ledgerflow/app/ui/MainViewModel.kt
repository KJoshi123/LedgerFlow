package com.ledgerflow.app.ui

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerflow.app.LedgerFlowApp
import com.ledgerflow.app.capture.SmsInboxScanner
import com.ledgerflow.app.capture.TransactionParser
import com.ledgerflow.app.data.local.entity.CaptureSource
import com.ledgerflow.app.data.local.entity.TaskEntity
import com.ledgerflow.app.data.local.entity.TaskPriority
import com.ledgerflow.app.data.local.entity.TaskRecurrence
import com.ledgerflow.app.data.local.entity.TransactionEntity
import com.ledgerflow.app.data.local.entity.TransactionType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LedgerFlowApp
    private val txRepo = app.transactionRepository
    private val taskRepo = app.taskRepository

    val transactions: StateFlow<List<TransactionEntity>> = txRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<TaskEntity>> = taskRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun addManualTransaction(
        amount: Double,
        type: TransactionType,
        merchant: String,
        category: String
    ) {
        val now = System.currentTimeMillis()
        val entity = TransactionEntity(
            amount = amount,
            type = type,
            merchant = merchant.ifBlank { if (type == TransactionType.DEBIT) "Manual Expense" else "Manual Income" },
            category = category.ifBlank { "Other" },
            source = CaptureSource.MANUAL,
            timestamp = now,
            dedupKey = TransactionParser.buildDedupKey(amount, type, now) + "_m$now"
        )
        viewModelScope.launch {
            txRepo.insertIfNew(entity)
            _statusMessage.value = "Transaction saved"
        }
    }

    fun deleteTransaction(tx: TransactionEntity) {
        viewModelScope.launch { txRepo.delete(tx) }
    }

    fun scanSmsInbox(context: Context) {
        viewModelScope.launch {
            val count = SmsInboxScanner.scanRecentSms(context, txRepo, daysBack = 30)
            _statusMessage.value = if (count > 0) {
                "Imported $count new transaction(s) from SMS"
            } else {
                "No new SMS transactions found"
            }
        }
    }

    fun addTask(
        title: String,
        priority: TaskPriority,
        dueDate: Long?,
        category: String = "Personal",
        recurrence: TaskRecurrence = TaskRecurrence.NONE
    ) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            taskRepo.addTask(
                TaskEntity(
                    title = trimmed,
                    priority = priority,
                    dueDate = dueDate,
                    category = category,
                    recurrence = recurrence
                )
            )
        }
    }

    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch { taskRepo.toggleCompleted(task) }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch { taskRepo.deleteTask(task) }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return flat.contains(context.packageName)
    }
}
