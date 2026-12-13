package ru.digitalhustle.certis.analytics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

class AnalyticsContractTest {
    @Test
    fun `spending breakdown keeps exact amounts and represents the remaining share`() {
        val breakdown = parseSpendingBreakdown(
            Json.parseToJsonElement(
                """
                {
                  "totalSum": 999999999999999.99,
                  "topExpenseCategories": [
                    {"name":"Food","color":"#10B981","amount":999999999999998.98,"sharePercentage":100.00}
                  ]
                }
                """.trimIndent(),
            ).jsonObject,
        )

        val (food, other) = breakdown.slices()
        assertEquals(BigDecimal("999999999999998.98"), food.amount)
        assertEquals(BigDecimal("1.01"), other.amount)
        assertNull(other.name)
    }

    @Test
    fun `monthly comparison anchors resolve across short calendar months`() {
        val anchor = LocalDate.of(2026, 3, 31)
        assertEquals(LocalDate.of(2026, 2, 1), CashRange.MONTH.previous(anchor))
        assertEquals(LocalDate.of(2025, 9, 1), CashRange.SIX_MONTHS.previous(anchor))
        assertEquals(LocalDate.of(2026, 3, 24), CashRange.WEEK.previous(anchor))
    }

    @Test
    fun `hourly cash flow comparison leaves a gap for a nonexistent previous hour`() {
        val totals = CashTotals(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE)
        fun flow(vararg times: String) = CashFlow(
            CashBucket.HOUR, totals, times.map { CashPoint(OffsetDateTime.parse(it), totals) },
        )
        val current = flow("2026-03-30T01:00+02:00", "2026-03-30T02:00+02:00", "2026-03-30T03:00+02:00")
        val previous = flow("2026-03-29T01:00+01:00", "2026-03-29T03:00+02:00")

        assertEquals(
            listOf(previous.points[0], null, previous.points[1]),
            alignedPrevious(current, previous, ZoneId.of("Europe/Berlin")),
        )
    }
}
