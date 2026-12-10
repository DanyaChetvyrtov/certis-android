package ru.digitalhustle.certis.category

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class CategoryPageTest {
    @Test
    fun `category page preserves archive status and decimal amounts`() {
        val page = CategoryPage.fromJson(
            """
            {
              "categories": [
                {
                  "id": "465a8e4a-53ab-420a-afc0-15ddfc9dc94d",
                  "name": "Food",
                  "type": "EXPENSE",
                  "icon": "utensils",
                  "color": "#E6655A",
                  "archivedAt": null,
                  "monthlyTransactionCount": 2,
                  "monthlyAmount": 99999999999999999.91,
                  "monthlySharePercentage": 87.12
                },
                {
                  "id": "465a8e4a-53ab-420a-afc0-15ddfc9dc94e",
                  "name": "Bonus",
                  "type": "INCOME",
                  "icon": "briefcase",
                  "color": "#10B981",
                  "archivedAt": "2026-12-01T10:15:00Z",
                  "monthlyTransactionCount": 0,
                  "monthlyAmount": 0.00,
                  "monthlySharePercentage": 0.00
                }
              ],
              "page": 0,
              "size": 20,
              "totalElements": 22,
              "totalPages": 2
            }
            """.trimIndent(),
        )

        val (food, bonus) = page.categories
        assertEquals(2, page.totalPages)
        assertFalse(food.archived)
        assertEquals(2, food.count)
        assertEquals(BigDecimal("99999999999999999.91"), food.amount)
        assertEquals(BigDecimal("87.12"), food.share)
        assertTrue(bonus.archived)
        assertEquals(CategoryType.INCOME, bonus.type)
    }

    @Test
    fun `month navigation crosses the year boundary using the API format`() {
        val january = CategoryMonth(year = 2026, month = 1)
        assertEquals("2025-12", january.plusMonths(-1).apiValue())
        assertEquals(january, january.plusMonths(-1).plusMonths(1))
    }
}
