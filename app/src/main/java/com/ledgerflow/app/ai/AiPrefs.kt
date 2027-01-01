package com.ledgerflow.app.ai

import android.content.Context

class AiPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("ledgerflow_ai_prefs", Context.MODE_PRIVATE)

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply()

    var autoWebLookupOnImport: Boolean
        get() = prefs.getBoolean(KEY_AUTO_WEB_LOOKUP, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_WEB_LOOKUP, value).apply()

    companion object {
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_AUTO_WEB_LOOKUP = "auto_web_lookup"
    }
}
