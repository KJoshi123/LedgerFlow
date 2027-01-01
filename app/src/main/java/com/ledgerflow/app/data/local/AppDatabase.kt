package com.ledgerflow.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ledgerflow.app.data.local.dao.MerchantRuleDao
import com.ledgerflow.app.data.local.dao.TaskDao
import com.ledgerflow.app.data.local.dao.TransactionDao
import com.ledgerflow.app.data.local.entity.MerchantRuleEntity
import com.ledgerflow.app.data.local.entity.TaskEntity
import com.ledgerflow.app.data.local.entity.TransactionEntity

@Database(
    entities = [TransactionEntity::class, TaskEntity::class, MerchantRuleEntity::class],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun taskDao(): TaskDao
    abstract fun merchantRuleDao(): MerchantRuleDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `merchant_rules` (
                        `pattern` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `learnedFrom` TEXT NOT NULL,
                        `evidence` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`pattern`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ledgerflow.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
