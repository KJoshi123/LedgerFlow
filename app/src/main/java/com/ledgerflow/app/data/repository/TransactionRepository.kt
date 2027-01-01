package com.ledgerflow.app.data.repository

import com.ledgerflow.app.data.local.dao.TransactionDao
import com.ledgerflow.app.data.local.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

class TransactionRepository(private val dao: TransactionDao) {
    fun observeAll(): Flow<List<TransactionEntity>> = dao.observeAll()

    fun observeSince(sinceMillis: Long): Flow<List<TransactionEntity>> =
        dao.observeSince(sinceMillis)

    suspend fun getUncategorized(): List<TransactionEntity> = dao.getUncategorized()

    suspend fun insertIfNew(transaction: TransactionEntity): Boolean =
        dao.insertIgnoreDuplicate(transaction) != -1L

    suspend fun insertAllIfNew(transactions: List<TransactionEntity>): Int =
        dao.insertAllIgnoreDuplicates(transactions).count { it != -1L }

    suspend fun updateCategoryById(id: Long, category: String) =
        dao.updateCategoryById(id, category)

    suspend fun updateCommentById(id: Long, comment: String) =
        dao.updateCommentById(id, comment)

    suspend fun updateCategoryForMatchingMerchant(merchant: String, category: String) =
        dao.updateCategoryForMatchingMerchant(merchant, category)

    suspend fun delete(transaction: TransactionEntity) = dao.delete(transaction)
}
