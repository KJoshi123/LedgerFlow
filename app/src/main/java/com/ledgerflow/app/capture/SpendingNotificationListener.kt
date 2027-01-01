package com.ledgerflow.app.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ledgerflow.app.LedgerFlowApp
import com.ledgerflow.app.data.local.entity.CaptureSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class SpendingNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val packageName = sbn.packageName ?: return

        if (packageName == applicationContext.packageName) return
        if (!isCandidatePackage(packageName)) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val fullMessage = "$title $text".trim()

        val parsed = TransactionParser.parse(
            rawText = fullMessage,
            source = CaptureSource.NOTIFICATION,
            timestampMillis = sbn.postTime,
            senderHint = title
        ) ?: return

        val app = applicationContext as? LedgerFlowApp ?: return
        scope.launch {
            app.transactionRepository.insertIfNew(parsed)
        }
    }

    private fun isCandidatePackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return ALLOWED_PACKAGE_HINTS.any { lower.contains(it) }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        private val ALLOWED_PACKAGE_HINTS = listOf(
            "paisa",      // Google Pay
            "phonepe",
            "paytm",
            "cred",
            "bhim",
            "amazon",
            "messaging",
            "mms",
            "sms",
            "hdfc",
            "icici",
            "sbi",
            "axis",
            "kotak",
            "idfc",
            "indusind",
            "slice",
            "jupiter",
            "fi.money",
            "onecard"
        )
    }
}
