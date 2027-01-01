package com.ledgerflow.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ledgerflow.app.ai.SmartCategoryResult
import com.ledgerflow.app.capture.TransactionParser
import com.ledgerflow.app.data.local.entity.TransactionEntity
import com.ledgerflow.app.data.local.entity.TransactionType
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SortOption(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    HIGHEST("Highest ₹"),
    LOWEST("Lowest ₹"),
    NAME("A–Z")
}

@Composable
fun SpendingScreen(
    transactions: List<TransactionEntity>,
    isOnline: Boolean,
    isImporting: Boolean,
    isCategorizing: Boolean,
    lookupResult: SmartCategoryResult?,
    extractUpiId: (TransactionEntity) -> String?,
    onAddManual: (Double, TransactionType, String, String, String) -> Unit,
    onDelete: (TransactionEntity) -> Unit,
    onImportStatement: (Context, Uri) -> Unit,
    onPasteText: (String) -> Unit,
    onSmartCategorizeAll: () -> Unit,
    onLookupMerchantOnline: (TransactionEntity) -> Unit,
    onSetCategoryAndLearn: (TransactionEntity, String) -> Unit,
    onUpdateComment: (TransactionEntity, String) -> Unit,
    onClearLookup: () -> Unit
) {
    val context = LocalContext.current
    val currency = remember { NumberFormat.getCurrencyInstance(Locale("en", "IN")) }
    val fullDateFmt = remember { SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()) }

    var filterType by remember { mutableStateOf<TransactionType?>(null) }
    var sortOption by remember { mutableStateOf(SortOption.NEWEST) }
    var search by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var selectedTx by remember { mutableStateOf<TransactionEntity?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            onImportStatement(context, uri)
        }
    }

    val uncategorizedCount = transactions.count { it.category == "Other" || it.category.isBlank() }

    val filtered = remember(transactions, filterType, search, sortOption) {
        val base = transactions.filter { tx ->
            (filterType == null || tx.type == filterType) &&
                (search.isBlank() ||
                    tx.merchant.contains(search, ignoreCase = true) ||
                    tx.category.contains(search, ignoreCase = true) ||
                    tx.comment.contains(search, ignoreCase = true) ||
                    tx.rawMessage.contains(search, ignoreCase = true))
        }
        when (sortOption) {
            SortOption.NEWEST -> base.sortedByDescending { it.timestamp }
            SortOption.OLDEST -> base.sortedBy { it.timestamp }
            SortOption.HIGHEST -> base.sortedByDescending { it.amount }
            SortOption.LOWEST -> base.sortedBy { it.amount }
            SortOption.NAME -> base.sortedBy { it.merchant.lowercase(Locale.getDefault()) }
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add transaction")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            Text("Spending", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        filePicker.launch(
                            arrayOf("application/pdf", "text/csv", "text/comma-separated-values", "text/plain", "*/*")
                        )
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !isImporting
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Text("  Import PDF/CSV")
                }
                OutlinedButton(
                    onClick = { showPasteDialog = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null)
                    Text("  Paste Text")
                }
            }

            if (uncategorizedCount > 0 && isOnline) {
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onSmartCategorizeAll,
                    enabled = !isCategorizing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Text("  AI & Web Categorize ($uncategorizedCount uncategorized)")
                }
            }

            if (isImporting || isCategorizing) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search merchant, category or comment") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(6.dp))

            // Type filter row
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = filterType == null,
                    onClick = { filterType = null },
                    label = { Text("All (${transactions.size})") }
                )
                FilterChip(
                    selected = filterType == TransactionType.DEBIT,
                    onClick = { filterType = TransactionType.DEBIT },
                    label = { Text("Debit") }
                )
                FilterChip(
                    selected = filterType == TransactionType.CREDIT,
                    onClick = { filterType = TransactionType.CREDIT },
                    label = { Text("Credit") }
                )
            }

            // Sort row
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(SortOption.entries) { opt ->
                    FilterChip(
                        selected = sortOption == opt,
                        onClick = { sortOption = opt },
                        label = { Text("Sort: ${opt.label}") }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            if (filtered.isEmpty()) {
                Text(
                    "No transactions yet. Tap Import PDF/CSV for your PhonePe/bank statement, Paste Text, or Share a payment SMS to LedgerFlow.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 24.dp)
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { tx ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onClearLookup()
                                    selectedTx = tx
                                },
                            shape = if (isOnline) RoundedCornerShape(14.dp) else RoundedCornerShape(8.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (isOnline) 2.dp else 0.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tx.merchant,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = (if (tx.type == TransactionType.DEBIT) "-" else "+") + currency.format(tx.amount),
                                        color = if (tx.type == TransactionType.DEBIT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    IconButton(onClick = { onDelete(tx) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete")
                                    }
                                }

                                // Always show full date AND time on a dedicated uncrowded line
                                Text(
                                    text = fullDateFmt.format(Date(tx.timestamp)),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Spacer(Modifier.height(4.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (tx.category == "Other") {
                                            MaterialTheme.colorScheme.errorContainer
                                        } else {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        }
                                    ) {
                                        Text(
                                            text = tx.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            color = if (tx.category == "Other") {
                                                MaterialTheme.colorScheme.onErrorContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            }
                                        )
                                    }
                                    Text(
                                        text = tx.source.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (tx.comment.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Note: ${tx.comment}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddTransactionDialog(
            onDismiss = { showAddDialog = false },
            onSave = { amount, type, merchant, category, comment ->
                onAddManual(amount, type, merchant, category, comment)
                showAddDialog = false
            }
        )
    }

    if (showPasteDialog) {
        PasteTransactionDialog(
            onDismiss = { showPasteDialog = false },
            onParse = { text ->
                onPasteText(text)
                showPasteDialog = false
            }
        )
    }

    selectedTx?.let { tx ->
        CategoryLearnDialog(
            tx = tx,
            upiId = extractUpiId(tx),
            isOnline = isOnline,
            isCategorizing = isCategorizing,
            lookupResult = lookupResult,
            onDismiss = {
                onClearLookup()
                selectedTx = null
            },
            onLookupOnline = { onLookupMerchantOnline(tx) },
            onSaveComment = { comment ->
                onUpdateComment(tx, comment)
                selectedTx = tx.copy(comment = comment)
            },
            onPickCategory = { cat ->
                onSetCategoryAndLearn(tx, cat)
                onClearLookup()
                selectedTx = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryLearnDialog(
    tx: TransactionEntity,
    upiId: String?,
    isOnline: Boolean,
    isCategorizing: Boolean,
    lookupResult: SmartCategoryResult?,
    onDismiss: () -> Unit,
    onLookupOnline: () -> Unit,
    onSaveComment: (String) -> Unit,
    onPickCategory: (String) -> Unit
) {
    var commentDraft by remember(tx.id) { mutableStateOf(tx.comment) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit & Smart Categorize") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(tx.merchant, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!upiId.isNullOrBlank()) {
                    Text("UPI ID: $upiId", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                if (tx.rawMessage.isNotBlank()) {
                    Text(
                        tx.rawMessage.take(180),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Editable payment comment
                OutlinedTextField(
                    value = commentDraft,
                    onValueChange = { commentDraft = it },
                    label = { Text("Comment / Note") },
                    placeholder = { Text("e.g. Lunch with team, monthly rent") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { onSaveComment(commentDraft) }) {
                    Text("Save Comment")
                }

                if (isOnline) {
                    Button(
                        onClick = onLookupOnline,
                        enabled = !isCategorizing,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.TravelExplore, contentDescription = null)
                        Text("  Search Web & AI Who Owns This")
                    }
                } else {
                    Text(
                        "Offline mode — connect to internet for Web/AI merchant lookup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isCategorizing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                lookupResult?.let { res ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                "${res.source} → ${res.category}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (res.evidence.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(res.evidence, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                Text(
                    "Pick a category (remembered for matching past & future payments):",
                    style = MaterialTheme.typography.labelMedium
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TransactionParser.ALL_CATEGORIES.forEach { cat ->
                        FilterChip(
                            selected = tx.category.equals(cat, ignoreCase = true) || lookupResult?.category == cat,
                            onClick = { onPickCategory(cat) },
                            label = { Text(cat) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun PasteTransactionDialog(
    onDismiss: () -> Unit,
    onParse: (String) -> Unit
) {
    var rawText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paste Payment Text") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Paste one or more PhonePe, GPay, Paytm, or bank SMS lines. LedgerFlow extracts amount, merchant, and category automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Paste SMS or receipt text") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (rawText.isNotBlank()) onParse(rawText)
            }) { Text("Auto-Parse") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddTransactionDialog(
    onDismiss: () -> Unit,
    onSave: (Double, TransactionType, String, String, String) -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var merchant by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Other") }
    var comment by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(TransactionType.DEBIT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == TransactionType.DEBIT,
                        onClick = { type = TransactionType.DEBIT },
                        label = { Text("Expense") }
                    )
                    FilterChip(
                        selected = type == TransactionType.CREDIT,
                        onClick = { type = TransactionType.CREDIT },
                        label = { Text("Income") }
                    )
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    label = { Text("Merchant / UPI ID") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text("Comment / Note (optional)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category (leave Other for auto)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = amountText.toDoubleOrNull()
                if (amount != null && amount > 0) {
                    onSave(amount, type, merchant, category, comment)
                }
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
