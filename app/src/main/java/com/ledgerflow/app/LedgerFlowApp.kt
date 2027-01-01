package com.ledgerflow.app

import android.app.Application
import com.ledgerflow.app.ai.AiPrefs
import com.ledgerflow.app.ai.SmartCategorizer
import com.ledgerflow.app.data.local.AppDatabase
import com.ledgerflow.app.data.repository.TaskRepository
import com.ledgerflow.app.data.repository.TransactionRepository

class LedgerFlowApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val transactionRepository: TransactionRepository by lazy {
        TransactionRepository(database.transactionDao())
    }
    val taskRepository: TaskRepository by lazy {
        TaskRepository(database.taskDao())
    }
    val aiPrefs: AiPrefs by lazy { AiPrefs(this) }
    val smartCategorizer: SmartCategorizer by lazy {
        SmartCategorizer(database.merchantRuleDao(), aiPrefs)
    }
}
