package com.ledgerflow.app.ai

import com.ledgerflow.app.capture.TransactionParser
import com.ledgerflow.app.data.local.dao.MerchantRuleDao
import com.ledgerflow.app.data.local.entity.MerchantRuleEntity
import com.ledgerflow.app.data.local.entity.TransactionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class SmartCategoryResult(
    val category: String,
    val source: String, // "LEARNED", "RULES", "WEB", "AI", "OTHER"
    val evidence: String = "",
    val upiId: String? = null
)

class SmartCategorizer(
    private val ruleDao: MerchantRuleDao,
    private val prefs: AiPrefs
) {
    private val upiRegex = Regex("""([a-zA-Z0-9._\-]{2,}@[a-zA-Z]{2,})""")

    fun extractUpiId(tx: TransactionEntity): String? {
        return upiRegex.find("${tx.merchant} ${tx.rawMessage}")?.groupValues?.getOrNull(1)
            ?.lowercase(Locale.US)
    }

    fun normalizePattern(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("""^(paid to|received from|payment to|transfer to)\s+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(50)
    }

    /**
     * Fast local-only categorization: Learned Rules -> Rich built-in Indian merchant rules.
     */
    suspend fun classifyLocally(tx: TransactionEntity): SmartCategoryResult = withContext(Dispatchers.IO) {
        val upi = extractUpiId(tx)
        val combined = "${tx.merchant} ${tx.rawMessage}".lowercase(Locale.US)

        // 1) Learned rules (longest/most specific pattern wins)
        val rules = ruleDao.getAllSortedBySpecificity()
        for (rule in rules) {
            if (rule.pattern.length >= 2 && combined.contains(rule.pattern)) {
                return@withContext SmartCategoryResult(
                    category = rule.category,
                    source = "LEARNED",
                    evidence = rule.evidence.ifBlank { "Remembered rule for '${rule.pattern}'" },
                    upiId = upi
                )
            }
        }

        // 2) Rich built-in keyword rules
        val inferred = TransactionParser.inferCategory(tx.merchant, combined, tx.type)
        if (inferred != "Other") {
            return@withContext SmartCategoryResult(
                category = inferred,
                source = "RULES",
                evidence = "Matched built-in merchant/keyword pattern",
                upiId = upi
            )
        }

        SmartCategoryResult(category = "Other", source = "OTHER", upiId = upi)
    }

    /**
     * Full smart categorization: Learned Rules -> Keyword Rules -> Live Web Search -> Optional Gemini AI.
     * Saves newly discovered WEB / AI rules into Room so the app learns permanently.
     */
    suspend fun categorizeWithWebAndAi(
        tx: TransactionEntity,
        forceLookup: Boolean = false
    ): SmartCategoryResult = withContext(Dispatchers.IO) {
        val upi = extractUpiId(tx)

        if (!forceLookup) {
            val local = classifyLocally(tx)
            if (local.category != "Other") return@withContext local
        }

        val queryTerm = buildSearchQuery(tx.merchant, upi)
        val webSnippet = searchWebOwner(queryTerm)

        // Try Gemini AI if the user configured an API key (uses merchant + UPI + comment + web snippet)
        val apiKey = prefs.geminiApiKey
        if (apiKey.isNotBlank()) {
            val aiResult = classifyWithGemini(
                apiKey = apiKey,
                merchant = tx.merchant,
                upiId = upi,
                comment = tx.rawMessage,
                amount = tx.amount,
                type = tx.type.name,
                webSnippet = webSnippet
            )
            if (aiResult != null && aiResult.first != "Other") {
                val pattern = normalizePattern(upi ?: tx.merchant)
                if (pattern.length >= 2) {
                    ruleDao.upsert(
                        MerchantRuleEntity(
                            pattern = pattern,
                            category = aiResult.first,
                            learnedFrom = "AI",
                            evidence = aiResult.second
                        )
                    )
                }
                return@withContext SmartCategoryResult(
                    category = aiResult.first,
                    source = "AI",
                    evidence = aiResult.second,
                    upiId = upi
                )
            }
        }

        // Fallback to classifying the web search snippet with our keyword engine
        if (webSnippet.isNotBlank()) {
            val webCategory = TransactionParser.inferCategory(
                merchant = tx.merchant,
                fullLowerText = "${tx.merchant} ${tx.rawMessage} $webSnippet".lowercase(Locale.US),
                type = tx.type
            )
            if (webCategory != "Other") {
                val evidence = "Web: ${webSnippet.take(140)}"
                val pattern = normalizePattern(upi ?: tx.merchant)
                if (pattern.length >= 2) {
                    ruleDao.upsert(
                        MerchantRuleEntity(
                            pattern = pattern,
                            category = webCategory,
                            learnedFrom = "WEB",
                            evidence = evidence
                        )
                    )
                }
                return@withContext SmartCategoryResult(
                    category = webCategory,
                    source = "WEB",
                    evidence = evidence,
                    upiId = upi
                )
            }
            return@withContext SmartCategoryResult(
                category = "Other",
                source = "WEB",
                evidence = "Found online, pick a category to teach LedgerFlow: ${webSnippet.take(120)}",
                upiId = upi
            )
        }

        SmartCategoryResult(
            category = "Other",
            source = "OTHER",
            evidence = "No web match found — tap a category below to teach LedgerFlow",
            upiId = upi
        )
    }

    private fun buildSearchQuery(merchant: String, upiId: String?): String {
        val upiOwner = upiId?.substringBefore("@")
            ?.replace(Regex("""[._\-\d]+"""), " ")
            ?.trim()
            .orEmpty()
        val base = when {
            merchant.isNotBlank() && merchant.length >= 3 && !merchant.equals("Payment", true) -> merchant
            upiOwner.length >= 3 -> upiOwner
            else -> merchant
        }
        return "$base business merchant India".trim()
    }

    internal fun searchWebOwner(query: String): String {
        if (query.isBlank()) return ""
        // 1) Try DuckDuckGo Instant Answer JSON API first (fast, clean)
        val ddgApi = runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val text = httpGet("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
            val json = JSONObject(text)
            val abstractText = json.optString("AbstractText").trim()
            if (abstractText.isNotBlank()) return@runCatching abstractText
            val heading = json.optString("Heading").trim()
            val related = json.optJSONArray("RelatedTopics")
            val firstTopic = if (related != null && related.length() > 0) {
                related.optJSONObject(0)?.optString("Text").orEmpty()
            } else ""
            "$heading $firstTopic".trim()
        }.getOrDefault("")
        if (ddgApi.length >= 12) return ddgApi

        // 2) Fallback: DuckDuckGo lightweight HTML search snippets
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val html = httpGet("https://html.duckduckgo.com/html/?q=$encoded")
            val snippetMatches = Regex("""class="result__snippet"[^>]*>(.*?)</""", RegexOption.DOT_MATCHES_ALL)
                .findAll(html)
                .take(3)
                .map { stripHtml(it.groupValues[1]) }
                .filter { it.isNotBlank() }
                .joinToString(" | ")
            snippetMatches.take(500)
        }.getOrDefault("")
    }

    private fun classifyWithGemini(
        apiKey: String,
        merchant: String,
        upiId: String?,
        comment: String,
        amount: Double,
        type: String,
        webSnippet: String
    ): Pair<String, String>? = runCatching {
        val allowed = TransactionParser.ALL_CATEGORIES.joinToString(", ")
        val prompt = """
            Categorize this Indian payment into EXACTLY ONE of: $allowed.
            Merchant: $merchant
            UPI ID: ${upiId ?: "unknown"}
            Comment/Raw: ${comment.take(250)}
            Amount: INR $amount ($type)
            Web Search Info: ${webSnippet.take(350)}

            Respond strictly as JSON: {"category":"<one allowed category>","reason":"<max 10 words who owns it>"}
        """.trimIndent()

        val body = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", prompt))
                )
            )
        ).toString()

        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode !in 200..299) return null
        val respText = conn.inputStream.bufferedReader().use { it.readText() }
        val respJson = JSONObject(respText)
        val rawAnswer = respJson.getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
            .trim()

        val jsonMatch = Regex("""\{.*\}""", RegexOption.DOT_MATCHES_ALL).find(rawAnswer)?.value ?: return null
        val parsed = JSONObject(jsonMatch)
        val rawCategory = parsed.optString("category").trim()
        val matched = TransactionParser.ALL_CATEGORIES.firstOrNull {
            it.equals(rawCategory, ignoreCase = true)
        } ?: return null
        val reason = parsed.optString("reason").ifBlank { "AI categorized as $matched" }
        matched to reason
    }.getOrNull()

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 7000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) LedgerFlow/1.0")
        }
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    private fun stripHtml(raw: String): String {
        return raw
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
