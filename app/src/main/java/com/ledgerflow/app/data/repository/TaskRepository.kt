package com.ledgerflow.app.data.repository

import com.ledgerflow.app.data.local.dao.TaskDao
import com.ledgerflow.app.data.local.entity.TaskEntity
import com.ledgerflow.app.data.local.entity.TaskRecurrence
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit

class TaskRepository(private val dao: TaskDao) {
    fun observeAll(): Flow<List<TaskEntity>> = dao.observeAll()

    suspend fun addTask(task: TaskEntity): Long = dao.insert(task)

    suspend fun updateTask(task: TaskEntity) = dao.update(task)

    suspend fun toggleCompleted(task: TaskEntity) {
        val nowCompleted = !task.isCompleted
        dao.update(
            task.copy(
                isCompleted = nowCompleted,
                completedAt = if (nowCompleted) System.currentTimeMillis() else null
            )
        )
        // If completing a recurring task, automatically schedule the next occurrence.
        if (nowCompleted && task.recurrence != TaskRecurrence.NONE) {
            val baseDate = task.dueDate ?: System.currentTimeMillis()
            val nextDate = when (task.recurrence) {
                TaskRecurrence.DAILY -> baseDate + TimeUnit.DAYS.toMillis(1)
                TaskRecurrence.WEEKLY -> baseDate + TimeUnit.DAYS.toMillis(7)
                TaskRecurrence.MONTHLY -> baseDate + TimeUnit.DAYS.toMillis(30)
                TaskRecurrence.NONE -> baseDate
            }
            dao.insert(
                task.copy(
                    id = 0,
                    dueDate = nextDate,
                    isCompleted = false,
                    createdAt = System.currentTimeMillis(),
                    completedAt = null
                )
            )
        }
    }

    suspend fun deleteTask(task: TaskEntity) = dao.delete(task)
}
