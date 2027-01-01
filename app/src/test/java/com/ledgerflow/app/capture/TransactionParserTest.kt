package com.ledgerflow.app.capture

import com.ledgerflow.app.data.local.entity.CaptureSource
import com.ledgerflow.app.data.local.entity.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TransactionParserTest {

    @Test
    fun parsesUpiDebitMessage() {
        val msg = "Rs. 450.00 debited from A/c XX1234 paid to Swiggy on 01-Jan-27 via UPI. Ref 123456."
        val tx = TransactionParser.parse(msg, CaptureSource.SMS, 1_700_000_000_000L)
        assertNotNull(tx)
        assertEquals(450.0, tx!!.amount, 0.001)
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals("Food", tx.category)
        assertEquals("XX1234", tx.accountHint)
    }

    @Test
    fun parsesCreditMessage() {
        val msg = "INR 12,500.50 credited to your A/c XX9876 on 01-Jan-27. Salary credited."
        val tx = TransactionParser.parse(msg, CaptureSource.SMS, 1_700_000_000_000L)
        assertNotNull(tx)
        assertEquals(12500.50, tx!!.amount, 0.001)
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals("Salary", tx.category)
    }

    @Test
    fun parsesRupeeSymbolNotification() {
        val msg = "Paid ₹1,299 to Amazon via PhonePe"
        val tx = TransactionParser.parse(msg, CaptureSource.NOTIFICATION, 1_700_000_000_000L)
        assertNotNull(tx)
        assertEquals(1299.0, tx!!.amount, 0.001)
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals("Shopping", tx.category)
    }

    @Test
    fun ignoresOtpMessages() {
        val msg = "Your OTP for transaction of Rs. 500 is 482910. Do not share."
        assertNull(TransactionParser.parse(msg, CaptureSource.SMS))
    }

    @Test
    fun producesSameDedupKeyWithinTwoMinuteBucket() {
        val base = 1_700_000_040_000L
        val k1 = TransactionParser.buildDedupKey(250.0, TransactionType.DEBIT, base)
        val k2 = TransactionParser.buildDedupKey(250.0, TransactionType.DEBIT, base + 15_000L)
        assertEquals(k1, k2)
    }
}
