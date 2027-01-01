package com.ledgerflow.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.ledgerflow.app.data.local.entity.TaskEntity
import com.ledgerflow.app.data.local.entity.TaskPriority
import com.ledgerflow.app.data.local.entity.TaskRecurrence
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private enum class TaskFilter(val label: String) {
    ACTIVE("Active"),
    HIGH("High+"),
    ALL("All"),
    DONE("Done")
}

@Composable
fun TasksScreen(
    tasks: List<TaskEntity>,
    onAddTask: (String, TaskPriority, Long?, String, TaskRecurrence) -> Unit,
    onToggleTask: (TaskEntity) -> Unit,
    onDeleteTask: (TaskEntity) -> Unit
) {
    var quickTitle by remember { mutableStateOf("") }
    var selectedPriority by remember { mutableStateOf(TaskPriority.MEDIUM) }
    var selectedRecurrence by remember { mutableStateOf(TaskRecurrence.NONE) }
    var dueDaysOffset by remember { mutableStateOf<Int?>(0) } // 0 = Today
    var filter by remember { mutableStateOf(TaskFilter.ACTIVE) }
    val dateFmt = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }

    val filtered = tasks.filter { task ->
        when (filter) {
            TaskFilter.ACTIVE -> !task.isCompleted
            TaskFilter.HIGH -> !task.isCompleted && (task.priority == TaskPriority.HIGH || task.priority == TaskPriority.URGENT)
            TaskFilter.ALL -> true
            TaskFilter.DONE -> task.isCompleted
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text("Tasks", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        // Fast quick-add bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = quickTitle,
                onValueChange = { quickTitle = it },
                label = { Text("Quick add task...") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            FilledIconButton(onClick = {
                if (quickTitle.isNotBlank()) {
                    val due = dueDaysOffset?.let {
                        System.currentTimeMillis() + TimeUnit.DAYS.toMillis(it.toLong())
                    }
                    onAddTask(quickTitle, selectedPriority, due, "Personal", selectedRecurrence)
                    quickTitle = ""
                }
            }) {
                Icon(Icons.Default.Add, contentDescription = "Add task")
            }
        }

        Spacer(Modifier.height(6.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(TaskPriority.entries) { p ->
                FilterChip(
                    selected = selectedPriority == p,
                    onClick = { selectedPriority = p },
                    label = { Text(p.label) }
                )
            }
            item {
                FilterChip(
                    selected = dueDaysOffset == 0,
                    onClick = { dueDaysOffset = if (dueDaysOffset == 0) 1 else if (dueDaysOffset == 1) 7 else 0 },
                    label = {
                        Text(
                            when (dueDaysOffset) {
                                0 -> "Today"
                                1 -> "Tomorrow"
                                7 -> "Next week"
                                else -> "No date"
                            }
                        )
                    }
                )
            }
            item {
                FilterChip(
                    selected = selectedRecurrence != TaskRecurrence.NONE,
                    onClick = {
                        selectedRecurrence = when (selectedRecurrence) {
                            TaskRecurrence.NONE -> TaskRecurrence.DAILY
                            TaskRecurrence.DAILY -> TaskRecurrence.WEEKLY
                            TaskRecurrence.WEEKLY -> TaskRecurrence.MONTHLY
                            TaskRecurrence.MONTHLY -> TaskRecurrence.NONE
                        }
                    },
                    label = {
                        Text(if (selectedRecurrence == TaskRecurrence.NONE) "Repeat: Off" else "Repeat: ${selectedRecurrence.label}")
                    }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Text(
                "No tasks in this view.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp)
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { task ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = task.isCompleted,
                                onCheckedChange = { onToggleTask(task) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                )
                                val dueLabel = task.dueDate?.let { " • Due ${dateFmt.format(Date(it))}" }.orEmpty()
                                val repeatLabel = if (task.recurrence != TaskRecurrence.NONE) " • ${task.recurrence.label}" else ""
                                Text(
                                    text = "${task.priority.label}$dueLabel$repeatLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteTask(task) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }
        }
    }
}
