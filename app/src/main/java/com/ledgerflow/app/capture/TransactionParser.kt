package com.ledgerflow.app.capture

import com.ledgerflow.app.data.local.entity.CaptureSource
import com.ledgerflow.app.data.local.entity.TransactionEntity
import com.ledgerflow.app.data.local.entity.TransactionType
import java.security.MessageDigest
import java.util.Locale

object TransactionParser {

    // Matches Rs. 1,234.50 | INR 500 | ₹249.00 | Rs 1200
    private val AMOUNT_REGEX = Regex(
        """(?i)(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    )

    private val DEBIT_KEYWORDS = listOf(
        "debited", "spent", "paid", "sent", "withdrawn", "purchase",
        "debited by", "payment of", "charged", "deducted", "autopay"
    )

    private val CREDIT_KEYWORDS = listOf(
        "credited", "received", "refund", "deposited", "cashback",
        "added to", "reversal"
    )

    private val IGNORE_KEYWORDS = listOf(
        "otp", "one time password", "verification code", "balance is",
        "due date", "minimum amount due", "offer", "apply now", "approved for",
        "declined", "failed"
    )

    private val ACCOUNT_REGEX = Regex(
        """(?i)(?:a/c|acct|account|card)\s*(?:no\.?|ending\s*with)?\s*([x*\d]{3,6})"""
    )

    private val MERCHANT_PATTERNS = listOf(
        Regex("""(?i)(?:paid\s+to|sent\s+to|to\s+vpa|transfer\s+to)\s+([A-Za-z0-9@._&'\-\s]{2,40}?)(?:\s+(?:on|via|ref|upi|from|using|avbl|bal)|[.,;\n]|$)"""),
        Regex("""(?i)(?:at|merchant)\s+([A-Za-z0-9@._&'\-\s]{2,40}?)(?:\s+(?:on|via|ref|upi|from|using|avbl|bal)|[.,;\n]|$)"""),
        Regex("""(?i)(?:trf\s+to|info[:\s]+)\s*([A-Za-z0-9@._&'\-\s]{2,40}?)(?:\s+(?:ref|upi|on|via)|[.,;\n]|$)""")
    )

    fun parse(
        rawText: String,
        source: CaptureSource,
        timestampMillis: Long = System.currentTimeMillis(),
        senderHint: String = ""
    ): TransactionEntity? {
        val cleaned = rawText.trim().replace(Regex("\\s+"), " ")
        if (cleaned.length < 10) return null

        val lower = cleaned.lowercase(Locale.getDefault())
        if (IGNORE_KEYWORDS.any { lower.contains(it) }) return null

        val hasDebit = DEBIT_KEYWORDS.any { lower.contains(it) }
        val hasCredit = CREDIT_KEYWORDS.any { lower.contains(it) }
        if (!hasDebit && !hasCredit) return null

        val type = when {
            hasDebit && !hasCredit -> TransactionType.DEBIT
            hasCredit && !hasDebit -> TransactionType.CREDIT
            else -> {
                val firstDebit = DEBIT_KEYWORDS.mapNotNull { lower.indexOf(it).takeIf { i -> i >= 0 } }.minOrNull() ?: Int.MAX_VALUE
                val firstCredit = CREDIT_KEYWORDS.mapNotNull { lower.indexOf(it).takeIf { i -> i >= 0 } }.minOrNull() ?: Int.MAX_VALUE
                if (firstDebit <= firstCredit) TransactionType.DEBIT else TransactionType.CREDIT
            }
        }

        val amountMatch = AMOUNT_REGEX.find(cleaned) ?: return null
        val amountValue = amountMatch.groupValues[1]
            .replace(",", "")
            .toDoubleOrNull() ?: return null
        if (amountValue <= 0.0) return null

        val merchant = extractMerchant(cleaned, senderHint, type)
        val accountHint = ACCOUNT_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.uppercase(Locale.getDefault()) ?: ""
        val category = inferCategory(merchant, lower, type)
        val dedupKey = buildDedupKey(amountValue, type, timestampMillis)

        return TransactionEntity(
            amount = amountValue,
            type = type,
            merchant = merchant,
            category = category,
            source = source,
            accountHint = accountHint,
            rawMessage = cleaned.take(500),
            timestamp = timestampMillis,
            dedupKey = dedupKey
        )
    }

    private fun extractMerchant(text: String, senderHint: String, type: TransactionType): String {
        for (pattern in MERCHANT_PATTERNS) {
            val candidate = pattern.find(text)?.groupValues?.getOrNull(1)
                ?.trim()
                ?.trimEnd('-', '.', ',')
            if (!candidate.isNullOrBlank() && candidate.length >= 2) {
                return candidate
                    .split(" ")
                    .joinToString(" ") { word ->
                        word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                    }
                    .take(36)
            }
        }
        return when {
            senderHint.isNotBlank() -> senderHint.take(24)
            type == TransactionType.CREDIT -> "Credit Received"
            else -> "Payment"
        }
    }

    val ALL_CATEGORIES = listOf(
        "Food",
        "Groceries",
        "Travel",
        "Shopping",
        "Bills",
        "Entertainment",
        "Health",
        "Finance",
        "Education",
        "Rent",
        "Personal",
        "Salary",
        "Income",
        "Other"
    )

    fun inferCategory(merchant: String, fullLowerText: String, type: TransactionType): String {
        val combined = "${merchant.lowercase(Locale.getDefault())} $fullLowerText"
        if (type == TransactionType.CREDIT) {
            return when {
                combined.containsAny("salary", "payroll", "stipend") -> "Salary"
                combined.containsAny("refund", "reversal", "cashback") -> "Income"
                else -> "Income"
            }
        }
        return when {
            combined.containsAny(
                "swiggy", "zomato", "dominos", "pizza", "cafe", "coffee", "starbucks", "restaurant",
                "food", "burger", "kfc", "mcdonald", "subway", "biryani", "chai", "tea", "bakery",
                "sweet", "sweets", "juice", "dhaba", "hotel", "mess", "tiffin", "canteen", "eat",
                "dine", "dining", "snacks", "kitchen", "eatsure", "behrouz", "haldiram"
            ) -> "Food"
            combined.containsAny(
                "blinkit", "zepto", "instamart", "bigbasket", "dmart", "grocery", "groceries",
                "supermarket", "fresh", "kirana", "sabzi", "vegetable", "fruit", "milk", "dairy",
                "amul", "mother dairy", "reliance smart", "jiomart", "more retail", "spencer", "mart",
                "provisions", "general store", "meat", "fish", "chicken", "egg"
            ) -> "Groceries"
            combined.containsAny(
                "uber", "ola", "rapido", "metro", "irctc", "petrol", "diesel", "fuel", "shell",
                "indigo", "flight", "train", "bus", "redbus", "makemytrip", "goibibo", "yatra",
                "cleartrip", "auto", "cab", "taxi", "toll", "fastag", "parking", "hpcl", "bpcl",
                "iocl", "indian oil", "bharat petroleum", "hindustan petroleum", "namma yatri", "blusmart"
            ) -> "Travel"
            combined.containsAny(
                "amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "apple", "store",
                "decathlon", "lenskart", "croma", "vijay sales", "reliance digital", "ikea", "zara",
                "h&m", "uniqlo", "westside", "pantaloons", "shoppers", "lifestyle", "mall", "bazaar",
                "fashion", "cloth", "shoe", "electronics", "mobile", "gift"
            ) -> "Shopping"
            combined.containsAny(
                "electricity", "bescom", "tata power", "adani", "msedcl", "airtel", "jio", "vodafone",
                "vi ", "bsnl", "broadband", "act fibernet", "wifi", "recharge", "postpaid", "prepaid",
                "dth", "tata play", "bill", "gas", "indane", "hp gas", "bharat gas", "water",
                "maintenance", "society", "urban company", "laundry", "cylinder"
            ) -> "Bills"
            combined.containsAny(
                "rent", "pg ", "hostel", "landlord", "nobroker", "flat", "deposit", "brokerage"
            ) -> "Rent"
            combined.containsAny(
                "netflix", "spotify", "hotstar", "disney", "prime", "youtube", "sony liv", "zee5",
                "bookmyshow", "pvr", "inox", "cinema", "movie", "game", "gaming", "playstation",
                "steam", "pubg", "concert", "event", "club", "bar", "pub"
            ) -> "Entertainment"
            combined.containsAny(
                "apollo", "pharmacy", "medplus", "1mg", "pharmeasy", "netmeds", "hospital", "clinic",
                "health", "doctor", "dental", "diagnostic", "pathology", "lab", "medicine", "medical",
                "chemist", "gym", "cult", "fitness", "yoga", "insurance", "lic"
            ) -> "Health"
            combined.containsAny(
                "emi", "loan", "sip", "mutual fund", "zerodha", "groww", "upstox", "angel one",
                "indmoney", "kuvera", "coin", "cred", "credit card", "investment", "stock", "nps",
                "ppf", "fd ", "tax", "itr", "bank fee", "interest"
            ) -> "Finance"
            combined.containsAny(
                "school", "college", "tuition", "fees", "university", "course", "udemy", "coursera",
                "byju", "unacademy", "book", "stationery", "exam", "coaching", "library"
            ) -> "Education"
            combined.containsAny(
                "salon", "barber", "haircut", "spa", "grooming", "parlour", "parlor", "beauty",
                "donation", "charity", "temple", "gift"
            ) -> "Personal"
            else -> "Other"
        }
    }

    private fun String.containsAny(vararg keywords: String): Boolean =
        keywords.any { this.contains(it) }

    /**
     * Rounds timestamp to a 2-minute bucket so a payment captured by both
     * NotificationListenerService and SmsReceiver produces the same key.
     */
    fun buildDedupKey(amount: Double, type: TransactionType, timestampMillis: Long): String {
        val bucket = timestampMillis / (2 * 60 * 1000L)
        val raw = "${type.name}|${"%.2f".format(Locale.US, amount)}|$bucket"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }
}
