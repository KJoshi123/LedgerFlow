package com.ledgerflow.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "merchant_rules")
data class MerchantRuleEntity(
    /** Normalized lowercase key: merchant name, UPI ID, or comment keyword */
    @PrimaryKey val pattern: String,
    val category: String,
    /** "USER", "WEB", or "AI" */
    val learnedFrom: String = "USER",
    val evidence: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)
