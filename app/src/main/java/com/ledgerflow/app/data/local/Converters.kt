package com.ledgerflow.app.data.local

import androidx.room.TypeConverter
import com.ledgerflow.app.data.local.entity.CaptureSource
import com.ledgerflow.app.data.local.entity.TaskPriority
import com.ledgerflow.app.data.local.entity.TaskRecurrence
import com.ledgerflow.app.data.local.entity.TransactionType

class Converters {
    @TypeConverter
    fun fromTransactionType(value: TransactionType): String = value.name

    @TypeConverter
    fun toTransactionType(value: String): TransactionType = TransactionType.valueOf(value)

    @TypeConverter
    fun fromCaptureSource(value: CaptureSource): String = value.name

    @TypeConverter
    fun toCaptureSource(value: String): CaptureSource = CaptureSource.valueOf(value)

    @TypeConverter
    fun fromTaskPriority(value: TaskPriority): String = value.name

    @TypeConverter
    fun toTaskPriority(value: String): TaskPriority = TaskPriority.valueOf(value)

    @TypeConverter
    fun fromTaskRecurrence(value: TaskRecurrence): String = value.name

    @TypeConverter
    fun toTaskRecurrence(value: String): TaskRecurrence = TaskRecurrence.valueOf(value)
}
