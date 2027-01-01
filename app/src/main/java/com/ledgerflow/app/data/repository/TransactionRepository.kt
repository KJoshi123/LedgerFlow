package com.ledgerflow.app.data.repository

import com.ledgerflow.app.data.local.dao.TransactionDao
import com.ledgerflow.app.data.local.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

class TransactionRepository(private val dao: TransactionDao) {
    fun observeAll(): Flow<List<TransactionEntity>> = dao.observeAll()

    fun observeSince(sinceMillis: Long): Flow<List<TransactionEntity>> =
        dao.observeSince(sinceMillis)

    suspend fun insertIfNew(transaction: TransactionEntity): Boolean =
        dao.insertIgnoreDuplicate(transaction) != -1L

    suspend fun insertAllIfNew(transactions: List<TransactionEntity>): Int =
        dao.insertAllIgnoreDuplicates(transactions).count { it != -1L }

    suspend fun delete(transaction: TransactionEntity) = dao.delete(transaction)
}
