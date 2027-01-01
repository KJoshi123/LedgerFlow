package com.ledgerflow.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledgerflow.app.data.local.entity.TaskEntity
import com.ledgerflow.app.data.local.entity.TransactionEntity
import com.ledgerflow.app.data.local.entity.TransactionType
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

private enum class OverviewPeriod(val label: String) {
    THIS_MONTH("This Month"),
    LAST_30("Last 30 Days"),
    ALL("All Time")
}

private fun categoryAccentColor(category: String): Color = when (category) {
    "Food" -> Color(0xFFEA580C)
    "Groceries" -> Color(0xFF16A34A)
    "Travel" -> Color(0xFF2563EB)
    "Shopping" -> Color(0xFF9333EA)
    "Bills" -> Color(0xFF0891B2)
    "Rent" -> Color(0xFF4F46E5)
    "Entertainment" -> Color(0xFFDB2777)
    "Health" -> Color(0xFFDC2626)
    "Finance" -> Color(0xFF0F766E)
    "Education" -> Color(0xFFCA8A04)
    else -> Color(0xFF64748B)
}

@Composable
fun DashboardScreen(
    transactions: List<TransactionEntity>,
    tasks: List<TaskEntity>,
    isOnline: Boolean,
    onToggleTask: (TaskEntity) -> Unit,
    onOpenSpending: () -> Unit,
    onOpenTasks: () -> Unit
) {
    val currency = remember { NumberFormat.getCurrencyInstance(Locale("en", "IN")) }
    val monthStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val thirtyDaysAgo = remember { System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30) }

    var period by remember { mutableStateOf(OverviewPeriod.ALL) }
    var autoPicked by remember { mutableStateOf(false) }

    // Smart default: show This Month if it has transactions, otherwise show All Time so imported history appears immediately.
    LaunchedEffect(transactions.size) {
        if (!autoPicked && transactions.isNotEmpty()) {
            period = if (transactions.any { it.timestamp >= monthStart }) {
                OverviewPeriod.THIS_MONTH
            } else {
                OverviewPeriod.ALL
            }
            autoPicked = true
        }
    }

    val scopedTx = remember(transactions, period) {
        when (period) {
            OverviewPeriod.THIS_MONTH -> transactions.filter { it.timestamp >= monthStart }
            OverviewPeriod.LAST_30 -> transactions.filter { it.timestamp >= thirtyDaysAgo }
            OverviewPeriod.ALL -> transactions
        }
    }

    val totalDebit = scopedTx.filter { it.type == TransactionType.DEBIT }.sumOf { it.amount }
    val totalCredit = scopedTx.filter { it.type == TransactionType.CREDIT }.sumOf { it.amount }
    val netFlow = totalCredit - totalDebit

    val categoryBreakdown = scopedTx
        .filter { it.type == TransactionType.DEBIT }
        .groupBy { it.category.ifBlank { "Other" } }
        .mapValues { (_, list) -> list.sumOf { it.amount } }
        .entries
        .sortedByDescending { it.value }
        .take(6)

    val topTasks = tasks.filter { !it.isCompleted }.take(5)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "LedgerFlow",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${scopedTx.size} transaction(s) • ${period.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isOnline) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isOnline) Color(0xFF16A34A) else Color(0xFF64748B))
                        )
                        Text(
                            text = if (isOnline) "Online" else "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOnline) Color(0xFF166534) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverviewPeriod.entries.forEach { p ->
                    FilterChip(
                        selected = period == p,
                        onClick = { period = p },
                        label = { Text(p.label) }
                    )
                }
            }
        }

        item {
            if (isOnline) {
                // Beautiful gradient hero card when online
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF0F766E), Color(0xFF4F46E5))
                                )
                            )
                            .padding(20.dp)
                    ) {
                        Text("Net Cash Flow", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = (if (netFlow >= 0) "+" else "-") + currency.format(kotlin.math.abs(netFlow)),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(12.dp)
                            ) {
                                Text("Spent", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                                Text(currency.format(totalDebit), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(12.dp)
                            ) {
                                Text("Received", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                                Text(currency.format(totalCredit), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }
                }
            } else {
                // Minimal clean flat cards when offline
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SummaryCard(
                        title = "Spent",
                        value = currency.format(totalDebit),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryCard(
                        title = "Received",
                        value = currency.format(totalCredit),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = if (isOnline) RoundedCornerShape(16.dp) else RoundedCornerShape(10.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = if (isOnline) 2.dp else 0.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Top Categories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = onOpenSpending) { Text("View all") }
                    }
                    if (categoryBreakdown.isEmpty()) {
                        Text(
                            "No expenses in ${period.label.lowercase()}. Import a PhonePe PDF/CSV statement or add one in Spending.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        categoryBreakdown.forEach { (category, amount) ->
                            val ratio = if (totalDebit > 0) (amount / totalDebit).toFloat().coerceIn(0f, 1f) else 0f
                            val pct = (ratio * 100).toInt()
                            val accent = if (isOnline) categoryAccentColor(category) else MaterialTheme.colorScheme.primary
                            Column(modifier = Modifier.padding(vertical = 5.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("$category ($pct%)", style = MaterialTheme.typography.bodyMedium)
                                    Text(currency.format(amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    color = accent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (isOnline) 8.dp else 5.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Priority Tasks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onOpenTasks) { Text("Manage") }
            }
        }

        if (topTasks.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "You're all caught up! Add a task in the Tasks tab.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(topTasks, key = { it.id }) { task ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = if (isOnline) 2.dp else 0.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = task.isCompleted, onCheckedChange = { onToggleTask(task) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(task.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${task.priority.label} • ${task.category}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(
    title: String,
    value: String,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}
