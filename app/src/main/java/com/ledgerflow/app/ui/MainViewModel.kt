package com.ledgerflow.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerflow.app.LedgerFlowApp
import com.ledgerflow.app.capture.StatementImporter
import com.ledgerflow.app.capture.StatementParser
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

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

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

    fun importStatementUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val count = StatementImporter.importFromUri(context, uri, txRepo)
                _statusMessage.value = if (count > 0) {
                    "Imported $count new transaction(s) from statement"
                } else {
                    "No new transactions found in that file"
                }
            } catch (e: Exception) {
                _statusMessage.value = "Could not read file: ${e.message ?: "unsupported format"}"
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun importPastedText(text: String, source: CaptureSource = CaptureSource.SHARE) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            val parsed = StatementParser.parseText(cleaned, source = source)
            if (parsed.isEmpty()) {
                _statusMessage.value = "No transaction detected in the shared/pasted text"
                return@launch
            }
            val added = txRepo.insertAllIfNew(parsed)
            _statusMessage.value = if (added > 0) {
                "Added $added new transaction(s)"
            } else {
                "Transaction already recorded (duplicate skipped)"
            }
        }
    }

    fun deleteTransaction(tx: TransactionEntity) {
        viewModelScope.launch { txRepo.delete(tx) }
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
}
