package com.ledgerflow.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class TransactionType {
    DEBIT, CREDIT
}

enum class CaptureSource {
    NOTIFICATION, SMS, MANUAL, STATEMENT, SHARE
}

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["dedupKey"], unique = true)]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    val type: TransactionType,
    val merchant: String,
    val category: String,
    val source: CaptureSource,
    val accountHint: String = "",
    val rawMessage: String = "",
    val comment: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val dedupKey: String
)
