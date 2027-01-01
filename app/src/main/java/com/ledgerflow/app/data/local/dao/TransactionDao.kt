package com.ledgerflow.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ledgerflow.app.data.local.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE timestamp >= :sinceMillis ORDER BY timestamp DESC")
    fun observeSince(sinceMillis: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE category = 'Other' OR category = '' ORDER BY timestamp DESC")
    suspend fun getUncategorized(): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreDuplicate(transaction: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnoreDuplicates(transactions: List<TransactionEntity>): List<Long>

    @Query("UPDATE transactions SET category = :category WHERE id = :id")
    suspend fun updateCategoryById(id: Long, category: String)

    @Query("UPDATE transactions SET comment = :comment WHERE id = :id")
    suspend fun updateCommentById(id: Long, comment: String)

    @Query("UPDATE transactions SET category = :category WHERE LOWER(merchant) = LOWER(:merchant) OR LOWER(rawMessage) LIKE '%' || LOWER(:merchant) || '%'")
    suspend fun updateCategoryForMatchingMerchant(merchant: String, category: String)

    @Delete
    suspend fun delete(transaction: TransactionEntity)
}
