package com.ledgerflow.app.capture

import android.content.Context
import android.provider.Telephony
import com.ledgerflow.app.data.local.entity.CaptureSource
import com.ledgerflow.app.data.repository.TransactionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object SmsInboxScanner {
    suspend fun scanRecentSms(
        context: Context,
        repository: TransactionRepository,
        daysBack: Int = 30
    ): Int = withContext(Dispatchers.IO) {
        val sinceMillis = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(daysBack.toLong())
        val projection = arrayOf(
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE
        )
        val selection = "${Telephony.Sms.DATE} >= ?"
        val selectionArgs = arrayOf(sinceMillis.toString())

        val parsedList = buildList {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                while (cursor.moveToNext()) {
                    val address = if (addrIdx >= 0) cursor.getString(addrIdx).orEmpty() else ""
                    val body = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty() else ""
                    val date = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()
                    TransactionParser.parse(
                        rawText = body,
                        source = CaptureSource.SMS,
                        timestampMillis = date,
                        senderHint = address
                    )?.let { add(it) }
                }
            }
        }
        if (parsedList.isEmpty()) 0 else repository.insertAllIfNew(parsedList)
    }
}
