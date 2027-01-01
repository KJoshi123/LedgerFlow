package com.ledgerflow.app.capture

import com.ledgerflow.app.data.local.entity.CaptureSource
import com.ledgerflow.app.data.local.entity.TransactionEntity
import com.ledgerflow.app.data.local.entity.TransactionType
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale

object StatementParser {

    // Matches PhonePe-style statement rows, e.g.:
    // "Jan 01, 2027 Paid to Swiggy DEBIT ₹450.00"
    // "Dec 28, 2026 Received from Rahul CREDIT Rs. 1,200"
    private val PHONEPE_LINE_REGEX = Regex(
        """(?i)(?:\b([A-Za-z]{3}\s+\d{1,2},?\s+\d{4})\b|\b(\d{1,2}[\s\-][A-Za-z]{3},?[\s\-]\d{2,4})\b|\b(\d{1,2}[/-]\d{1,2}[/-]\d{2,4})\b)?\s*(.+?)\s+\b(DEBIT|CREDIT|DR|CR)\b\s*(?:₹|rs\.?|inr)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    )

    private val DATE_FORMATS = listOf(
        "MMM dd, yyyy",
        "MMM d, yyyy",
        "MMM dd yyyy",
        "dd MMM yyyy",
        "d MMM yyyy",
        "dd MMM, yyyy",
        "dd-MMM-yyyy",
        "dd-MMM-yy",
        "dd-MM-yyyy",
        "dd/MM/yyyy",
        "dd-MM-yy",
        "dd/MM/yy",
        "yyyy-MM-dd"
    )

    fun parseText(
        content: String,
        source: CaptureSource = CaptureSource.STATEMENT
    ): List<TransactionEntity> {
        val results = mutableListOf<TransactionEntity>()
        val seenKeys = mutableSetOf<String>()

        fun addUnique(tx: TransactionEntity) {
            if (seenKeys.add(tx.dedupKey)) {
                results.add(tx)
            }
        }

        val lines = content
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split("\n")
            .map { it.trim() }
            .filter { it.length >= 6 }

        // 1) Try PhonePe / structured statement line matching across joined 1-line & 2-line windows
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val phonePeMatch = parsePhonePeLine(line, source)
            if (phonePeMatch != null) {
                addUnique(phonePeMatch)
                i++
                continue
            }

            // Try CSV line if it contains at least 2 commas
            if (line.count { it == ',' } >= 2 && !isHeaderLine(line)) {
                val csvTx = parseCsvLine(line, source)
                if (csvTx != null) {
                    addUnique(csvTx)
                    i++
                    continue
                }
            }

            // Try single-line SMS/notification format
            val msgTx = TransactionParser.parse(line, source)
            if (msgTx != null) {
                addUnique(msgTx)
                i++
                continue
            }

            // Try combining with the next line (common in PhonePe PDFs where date/merchant wraps)
            if (i + 1 < lines.size) {
                val combined = "$line ${lines[i + 1]}"
                val combinedMatch = parsePhonePeLine(combined, source)
                if (combinedMatch != null) {
                    addUnique(combinedMatch)
                    i += 2
                    continue
                }
            }

            i++
        }

        return results
    }

    private fun parsePhonePeLine(line: String, source: CaptureSource): TransactionEntity? {
        val match = PHONEPE_LINE_REGEX.find(line) ?: return null
        val dateStr = match.groupValues[1]
            .ifBlank { match.groupValues[2] }
            .ifBlank { match.groupValues[3] }
        val rawDesc = match.groupValues[4].trim()
        val typeToken = match.groupValues[5].uppercase(Locale.US)
        val amount = match.groupValues[6].replace(",", "").toDoubleOrNull() ?: return null
        if (amount <= 0.0 || rawDesc.length < 2) return null

        val lowerDesc = rawDesc.lowercase(Locale.getDefault())
        if (lowerDesc.contains("opening balance") || lowerDesc.contains("closing balance")) return null

        val type = when (typeToken) {
            "CREDIT", "CR" -> TransactionType.CREDIT
            else -> TransactionType.DEBIT
        }

        val merchant = rawDesc
            .replace(Regex("""(?i)^(?:paid\s+to|received\s+from|payment\s+to|transfer\s+to)\s+"""), "")
            .replace(Regex("""(?i)\s*(?:transaction\s*id|utr\s*no|ref\s*no).*$"""), "")
            .trim()
            .take(40)
            .ifBlank { if (type == TransactionType.CREDIT) "Received" else "Payment" }

        val timestamp = parseDate(dateStr) ?: System.currentTimeMillis()
        val category = TransactionParser.inferCategory(merchant, lowerDesc, type)
        val dedupKey = statementDedupKey(amount, type, merchant, timestamp)

        return TransactionEntity(
            amount = amount,
            type = type,
            merchant = merchant,
            category = category,
            source = source,
            rawMessage = line.take(400),
            timestamp = timestamp,
            dedupKey = dedupKey
        )
    }

    private fun parseCsvLine(line: String, source: CaptureSource): TransactionEntity? {
        val cols = splitCsv(line).map { it.trim().trim('"') }
        if (cols.size < 3) return null

        val dateCol = cols.firstOrNull { parseDate(it) != null }
        val timestamp = parseDate(dateCol) ?: System.currentTimeMillis()

        val typeCol = cols.firstOrNull {
            val u = it.uppercase(Locale.US)
            u == "DEBIT" || u == "CREDIT" || u == "DR" || u == "CR"
        }

        val amountToken = cols.asReversed().firstOrNull { token ->
            val cleaned = token.replace("₹", "")
                .replace("Rs.", "", ignoreCase = true)
                .replace("Rs", "", ignoreCase = true)
                .replace("INR", "", ignoreCase = true)
                .replace(",", "")
                .trim()
            cleaned.matches(Regex("""^-?\d+(?:\.\d{1,2})?$""")) && (cleaned.toDoubleOrNull() ?: 0.0) != 0.0
        } ?: return null

        val rawAmount = amountToken
            .replace("₹", "")
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace("INR", "", ignoreCase = true)
            .replace(",", "")
            .trim()
            .toDoubleOrNull() ?: return null

        val type = when {
            typeCol != null -> {
                val u = typeCol.uppercase(Locale.US)
                if (u == "CREDIT" || u == "CR") TransactionType.CREDIT else TransactionType.DEBIT
            }
            rawAmount < 0 -> TransactionType.DEBIT
            line.lowercase(Locale.getDefault()).contains("received") ||
                line.lowercase(Locale.getDefault()).contains("credit") -> TransactionType.CREDIT
            else -> TransactionType.DEBIT
        }

        val amount = kotlin.math.abs(rawAmount)
        if (amount <= 0.0) return null

        val merchant = cols.firstOrNull { col ->
            col.isNotBlank() &&
                col != dateCol &&
                col != typeCol &&
                col != amountToken &&
                col.any { it.isLetter() }
        }?.take(40) ?: "Statement Entry"

        val category = TransactionParser.inferCategory(merchant, line.lowercase(Locale.getDefault()), type)
        val dedupKey = statementDedupKey(amount, type, merchant, timestamp)

        return TransactionEntity(
            amount = amount,
            type = type,
            merchant = merchant,
            category = category,
            source = source,
            rawMessage = line.take(400),
            timestamp = timestamp,
            dedupKey = dedupKey
        )
    }

    private fun isHeaderLine(line: String): Boolean {
        val lower = line.lowercase(Locale.US)
        return (lower.contains("date") && lower.contains("amount")) ||
            (lower.contains("description") && lower.contains("debit"))
    }

    private fun splitCsv(line: String): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result.add(sb.toString())
                    sb.clear()
                }
                else -> sb.append(ch)
            }
        }
        result.add(sb.toString())
        return result
    }

    private fun parseDate(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        for (pattern in DATE_FORMATS) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val parsed = fmt.parse(cleaned)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // try next format
            }
        }
        return null
    }

    private fun statementDedupKey(
        amount: Double,
        type: TransactionType,
        merchant: String,
        timestampMillis: Long
    ): String {
        val dayBucket = timestampMillis / (24L * 60L * 60L * 1000L)
        val raw = "${type.name}|${"%.2f".format(Locale.US, amount)}|${merchant.lowercase(Locale.US).trim()}|$dayBucket"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }
}
