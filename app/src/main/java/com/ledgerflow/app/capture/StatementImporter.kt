package com.ledgerflow.app.capture

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ledgerflow.app.data.local.entity.CaptureSource
import com.ledgerflow.app.data.repository.TransactionRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object StatementImporter {

    @Volatile
    private var pdfBoxReady = false

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        repository: TransactionRepository
    ): Int = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val displayName = queryDisplayName(context, uri).lowercase()
        val isPdf = mime.contains("pdf") || displayName.endsWith(".pdf")

        val extractedText = if (isPdf) {
            if (!pdfBoxReady) {
                PDFBoxResourceLoader.init(context.applicationContext)
                pdfBoxReady = true
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                PDDocument.load(stream).use { doc ->
                    PDFTextStripper().getText(doc)
                }
            }.orEmpty()
        } else {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        }

        if (extractedText.isBlank()) return@withContext 0
        val parsed = StatementParser.parseText(extractedText, source = CaptureSource.STATEMENT)
        if (parsed.isEmpty()) 0 else repository.insertAllIfNew(parsed)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx).orEmpty()
            }
        }
        return uri.lastPathSegment.orEmpty()
    }
}
