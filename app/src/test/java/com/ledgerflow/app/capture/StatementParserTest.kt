package com.ledgerflow.app.capture

import com.ledgerflow.app.data.local.entity.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class StatementParserTest {

    @Test
    fun parsesPhonePeStyleLines() {
        val sample = """
            Jan 01, 2027 Paid to Swiggy DEBIT ₹450.00
            Dec 28, 2026 Received from Rahul CREDIT ₹1,200
        """.trimIndent()

        val parsed = StatementParser.parseText(sample)
        assertEquals(2, parsed.size)

        assertEquals(450.0, parsed[0].amount, 0.001)
        assertEquals(TransactionType.DEBIT, parsed[0].type)
        assertEquals("Food", parsed[0].category)

        assertEquals(1200.0, parsed[1].amount, 0.001)
        assertEquals(TransactionType.CREDIT, parsed[1].type)
    }

    @Test
    fun parsesCsvStatementWithHeader() {
        val csv = """
            Date,Description,Type,Amount
            01-01-2027,Amazon Pay Order,DEBIT,999.50
            02-01-2027,Salary Deposit,CREDIT,50000.00
        """.trimIndent()

        val parsed = StatementParser.parseText(csv)
        assertEquals(2, parsed.size)
        assertEquals("Shopping", parsed[0].category)
        assertEquals(999.50, parsed[0].amount, 0.001)
        assertEquals(TransactionType.CREDIT, parsed[1].type)
        assertEquals("Salary", parsed[1].category)
    }

    @Test
    fun deduplicatesRepeatedEntries() {
        val dup = """
            Jan 01, 2027 Paid to Zomato DEBIT ₹320.00
            Jan 01, 2027 Paid to Zomato DEBIT ₹320.00
        """.trimIndent()

        val parsed = StatementParser.parseText(dup)
        assertEquals(1, parsed.size)
    }
}
