package com.ledgerflow.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class TaskPriority(val rank: Int, val label: String) {
    URGENT(4, "Urgent"),
    HIGH(3, "High"),
    MEDIUM(2, "Medium"),
    LOW(1, "Low")
}

enum class TaskRecurrence(val label: String) {
    NONE("None"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly")
}

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val dueDate: Long? = null,
    val isCompleted: Boolean = false,
    val category: String = "Personal",
    val recurrence: TaskRecurrence = TaskRecurrence.NONE,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
)
