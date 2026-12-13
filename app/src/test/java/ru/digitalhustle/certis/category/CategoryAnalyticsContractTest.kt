package ru.digitalhustle.certis.category

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.digitalhustle.certis.transaction.categoryAssignmentsPayload
import ru.digitalhustle.certis.transaction.parseUncategorizedPage
import java.math.BigDecimal
import java.util.UUID

class CategoryAnalyticsContractTest {
    @Test
    fun `coverage by amount is read from the server and is distinct from coverage by count`() {
        val analytics = parseCategoryAnalytics(
            Json.parseToJsonElement(
                """
                {
                  "totalTransactionCount": 5,
                  "uncategorizedTransactionCount": 2,
                  "coveragePercentage": 92.15,
                  "topExpenseCategories": [{"name":"Housing","color":"#8969AD","sharePercentage":51.70}]
                }
                """.trimIndent(),
            ).jsonObject,
        )

        assertEquals(5, analytics.totalCount)
        assertEquals(2, analytics.uncategorizedCount)
        assertEquals(BigDecimal("92.15"), analytics.coverage)
        assertEquals(RankedCategory("Housing", "#8969AD", BigDecimal("51.70")), analytics.top.single())
    }

    @Test
    fun `an empty month keeps unavailable coverage distinct from zero percent`() {
        val analytics = parseCategoryAnalytics(
            Json.parseToJsonElement(
                """{"totalTransactionCount":0,"uncategorizedTransactionCount":0,"coveragePercentage":null,"topExpenseCategories":[]}""",
            ).jsonObject,
        )

        assertNull(analytics.coverage)
        assertEquals(emptyList<RankedCategory>(), analytics.top)
    }

    @Test
    fun `uncategorized operations preserve the exact amount and batch assignments use transaction and category IDs`() {
        val transaction = "00000000-0000-0000-0000-000000000001"
        val category = "00000000-0000-0000-0000-000000000002"
        val page = parseUncategorizedPage(
            Json.parseToJsonElement(
                """
                {"totalPages":2,"items":[{"id":"$transaction","account":{"name":"Card"},
                "merchant":null,"amount":999999999999999.9999,"occurredAt":"2026-12-13T10:00:00+03:00"}]}
                """.trimIndent(),
            ).jsonObject,
        )

        assertEquals(2, page.totalPages)
        assertEquals(BigDecimal("999999999999999.9999"), page.items.single().amount)
        assertEquals("Card", page.items.single().account)
        assertEquals(
            """{"assignments":[{"transactionId":"$transaction","categoryId":"$category"}]}""",
            categoryAssignmentsPayload(mapOf(UUID.fromString(transaction) to UUID.fromString(category))).toString(),
        )
    }
}
