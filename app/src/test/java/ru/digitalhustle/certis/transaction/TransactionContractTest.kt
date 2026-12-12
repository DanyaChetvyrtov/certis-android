package ru.digitalhustle.certis.transaction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

class TransactionContractTest {
    @Test
    fun `transaction list reads exact amounts and recognizes transfer postings`() {
        val page = parseTransactionPage(
            """
            {
              "items": [
                {
                  "id": "465a8e4a-53ab-420a-afc0-15ddfc9dc94d",
                  "accountId": "465a8e4a-53ab-420a-afc0-15ddfc9dc94e",
                  "type": "EXPENSE",
                  "amount": 999999999999999.9999,
                  "note": null,
                  "transferId": "465a8e4a-53ab-420a-afc0-15ddfc9dc94f",
                  "occurredAt": "2026-03-29T04:15:00+02:00"
                }
              ],
              "page": 0,
              "size": 20,
              "totalElements": 21,
              "totalPages": 2
            }
            """.trimIndent(),
        )

        val posting = page.items.single()
        assertEquals(2, page.totalPages)
        assertEquals(TransactionType.EXPENSE, posting.type)
        assertEquals(BigDecimal("999999999999999.9999"), posting.amount)
        assertEquals(UUID.fromString("465a8e4a-53ab-420a-afc0-15ddfc9dc94f"), posting.transferId)
        assertNull(posting.note)
        assertNull(posting.categoryId)
    }

    @Test
    fun `transaction write keeps monetary precision and can clear an assigned category`() {
        val draft = TransactionDialog.Edit(
            accountId = UUID.fromString("465a8e4a-53ab-420a-afc0-15ddfc9dc94e"),
            occurredAt = OffsetDateTime.parse("2026-03-29T04:15:00+02:00"),
        )
        val body = transactionPayload(draft, BigDecimal("999999999999999.9999")).toString()
        assertTrue(body.contains("\"amount\":999999999999999.9999"))
        assertTrue(body.contains("\"categoryId\":null"))
    }

    @Test
    fun `monthly bounds respect timezone transitions and the inclusive API end`() {
        val params = TransactionFilter(month = YearMonth.of(2026, 3)).parameters(ZoneId.of("Europe/Berlin"))
        assertEquals("2026-03-01T00:00+01:00", params["from"])
        assertEquals("2026-03-31T23:59:59.999999+02:00", params["to"])
    }

    @Test
    fun `input follows the signed balance and positive posting contracts`() {
        assertEquals(BigDecimal("999999999999999.9999"), parseAmount("999999999999999,9999"))
        assertEquals(BigDecimal("-10.50"), parseAmount("-10,50", positive = false))
        assertNull(parseAmount("-10,50"))
        assertNull(parseAmount("0"))
        assertNull(parseAmount("0.00001"))
        assertNull(parseAmount("1e3"))
    }
}
