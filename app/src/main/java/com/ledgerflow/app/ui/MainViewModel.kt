package com.ledgerflow.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerflow.app.LedgerFlowApp
import com.ledgerflow.app.ai.SmartCategoryResult
import com.ledgerflow.app.capture.StatementImporter
import com.ledgerflow.app.capture.StatementParser
import com.ledgerflow.app.capture.TransactionParser
import com.ledgerflow.app.data.local.entity.CaptureSource
import com.ledgerflow.app.data.local.entity.MerchantRuleEntity
import com.ledgerflow.app.data.local.entity.TaskEntity
import com.ledgerflow.app.data.local.entity.TaskPriority
import com.ledgerflow.app.data.local.entity.TaskRecurrence
import com.ledgerflow.app.data.local.entity.TransactionEntity
import com.ledgerflow.app.data.local.entity.TransactionType
import com.ledgerflow.app.util.NetworkMonitor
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
    private val ruleDao = app.database.merchantRuleDao()
    private val categorizer = app.smartCategorizer
    private val aiPrefs = app.aiPrefs

    val isOnline: StateFlow<Boolean> = NetworkMonitor.observeOnline(application)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NetworkMonitor.isCurrentlyOnline(application))

    val transactions: StateFlow<List<TransactionEntity>> = txRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<TaskEntity>> = taskRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val learnedRules: StateFlow<List<MerchantRuleEntity>> = ruleDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _isCategorizing = MutableStateFlow(false)
    val isCategorizing: StateFlow<Boolean> = _isCategorizing.asStateFlow()

    private val _lookupResult = MutableStateFlow<SmartCategoryResult?>(null)
    val lookupResult: StateFlow<SmartCategoryResult?> = _lookupResult.asStateFlow()

    private val _geminiApiKey = MutableStateFlow(aiPrefs.geminiApiKey)
    val geminiApiKey: StateFlow<String> = _geminiApiKey.asStateFlow()

    private val _autoWebLookup = MutableStateFlow(aiPrefs.autoWebLookupOnImport)
    val autoWebLookup: StateFlow<Boolean> = _autoWebLookup.asStateFlow()

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearLookupResult() {
        _lookupResult.value = null
    }

    fun saveGeminiApiKey(key: String) {
        aiPrefs.geminiApiKey = key
        _geminiApiKey.value = aiPrefs.geminiApiKey
        _statusMessage.value = if (aiPrefs.geminiApiKey.isBlank()) {
            "Gemini API key cleared (using Web + local rules)"
        } else {
            "Gemini AI key saved on device"
        }
    }

    fun setAutoWebLookup(enabled: Boolean) {
        aiPrefs.autoWebLookupOnImport = enabled
        _autoWebLookup.value = enabled
    }

    fun addManualTransaction(
        amount: Double,
        type: TransactionType,
        merchant: String,
        category: String,
        comment: String = ""
    ) {
        val now = System.currentTimeMillis()
        val resolvedMerchant = merchant.ifBlank { if (type == TransactionType.DEBIT) "Manual Expense" else "Manual Income" }
        val baseEntity = TransactionEntity(
            amount = amount,
            type = type,
            merchant = resolvedMerchant,
            category = category.ifBlank { "Other" },
            source = CaptureSource.MANUAL,
            comment = comment.trim(),
            timestamp = now,
            dedupKey = TransactionParser.buildDedupKey(amount, type, now) + "_m$now"
        )
        viewModelScope.launch {
            val finalEntity = if (baseEntity.category == "Other") {
                val smart = categorizer.classifyLocally(baseEntity)
                baseEntity.copy(category = smart.category)
            } else baseEntity
            txRepo.insertIfNew(finalEntity)
            _statusMessage.value = "Transaction saved (${finalEntity.category})"
        }
    }

    fun updateTransactionComment(tx: TransactionEntity, comment: String) {
        viewModelScope.launch {
            val cleaned = comment.trim()
            txRepo.updateCommentById(tx.id, cleaned)
            _statusMessage.value = if (cleaned.isEmpty()) "Comment cleared" else "Comment saved"
        }
    }

    fun importStatementUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val count = StatementImporter.importFromUri(context, uri, txRepo)
                if (count > 0 && aiPrefs.autoWebLookupOnImport) {
                    _statusMessage.value = "Imported $count transaction(s). Running smart AI categorization..."
                    runSmartCategorizeInternal(limit = 15, silentIfZero = true)
                } else {
                    _statusMessage.value = if (count > 0) {
                        "Imported $count new transaction(s) from statement"
                    } else {
                        "No new transactions found in that file"
                    }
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
            val refined = parsed.map { tx ->
                val smart = categorizer.classifyLocally(tx)
                if (smart.category != "Other") tx.copy(category = smart.category) else tx
            }
            val added = txRepo.insertAllIfNew(refined)
            if (added > 0 && aiPrefs.autoWebLookupOnImport && refined.any { it.category == "Other" }) {
                runSmartCategorizeInternal(limit = 5, silentIfZero = true)
            } else {
                _statusMessage.value = if (added > 0) {
                    "Added $added new transaction(s)"
                } else {
                    "Transaction already recorded (duplicate skipped)"
                }
            }
        }
    }

    fun setTransactionCategoryAndLearn(
        tx: TransactionEntity,
        newCategory: String,
        applyToMatching: Boolean = true
    ) {
        viewModelScope.launch {
            txRepo.updateCategoryById(tx.id, newCategory)
            val pattern = categorizer.normalizePattern(tx.merchant)
            if (pattern.length >= 2 && !pattern.equals("payment", true)) {
                ruleDao.upsert(
                    MerchantRuleEntity(
                        pattern = pattern,
                        category = newCategory,
                        learnedFrom = "USER",
                        evidence = "Learned from your edit for '${tx.merchant}'"
                    )
                )
                if (applyToMatching) {
                    txRepo.updateCategoryForMatchingMerchant(tx.merchant, newCategory)
                }
            }
            val upi = categorizer.extractUpiId(tx)
            if (upi != null) {
                ruleDao.upsert(
                    MerchantRuleEntity(
                        pattern = upi,
                        category = newCategory,
                        learnedFrom = "USER",
                        evidence = "Learned from UPI ID $upi"
                    )
                )
            }
            _statusMessage.value = "Categorized as $newCategory (remembered for future payments)"
        }
    }

    fun lookupMerchantOnline(tx: TransactionEntity) {
        viewModelScope.launch {
            _isCategorizing.value = true
            _lookupResult.value = null
            try {
                val res = categorizer.categorizeWithWebAndAi(tx, forceLookup = true)
                _lookupResult.value = res
                if (res.category != "Other") {
                    txRepo.updateCategoryById(tx.id, res.category)
                    txRepo.updateCategoryForMatchingMerchant(tx.merchant, res.category)
                    _statusMessage.value = "${res.source}: Categorized as ${res.category}"
                }
            } finally {
                _isCategorizing.value = false
            }
        }
    }

    fun smartCategorizeAllUncategorized() {
        viewModelScope.launch {
            runSmartCategorizeInternal(limit = 20, silentIfZero = false)
        }
    }

    private suspend fun runSmartCategorizeInternal(limit: Int, silentIfZero: Boolean) {
        _isCategorizing.value = true
        try {
            val uncategorized = txRepo.getUncategorized().take(limit)
            if (uncategorized.isEmpty()) {
                if (!silentIfZero) _statusMessage.value = "All transactions are already categorized!"
                return
            }
            var updated = 0
            for (tx in uncategorized) {
                val res = categorizer.categorizeWithWebAndAi(tx, forceLookup = false)
                if (res.category != "Other") {
                    txRepo.updateCategoryById(tx.id, res.category)
                    updated++
                }
            }
            _statusMessage.value = if (updated > 0) {
                "Smart AI categorized $updated of ${uncategorized.size} uncategorized payment(s)"
            } else {
                "Could not auto-identify remaining merchants. Tap any item to teach LedgerFlow."
            }
        } finally {
            _isCategorizing.value = false
        }
    }

    fun deleteLearnedRule(rule: MerchantRuleEntity) {
        viewModelScope.launch { ruleDao.delete(rule) }
    }

    fun extractUpiId(tx: TransactionEntity): String? = categorizer.extractUpiId(tx)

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
