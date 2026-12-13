package ru.digitalhustle.certis.goal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.YearMonth
import java.util.UUID

class GoalContractTest {
    private val accountId = UUID.fromString("465a8e4a-53ab-420a-afc0-15ddfc9dc94e")

    @Test
    fun `create keeps exact amounts for the target plan and initial account contribution`() {
        val draft = GoalDraft(
            currency = "EUR",
            name = "  Trip  ",
            target = "999999999999999,9999",
            month = YearMonth.of(2030, 3),
            useCustomPlan = true,
            monthly = "20,2505",
            initial = "100,5001",
        )
        val body = goalPayload(
            draft,
            checkNotNull(draft.plan(YearMonth.of(2030, 1))),
            GoalPayment(accountId, checkNotNull(draft.initialAmount())),
        )
        assertEquals(
            Json.parseToJsonElement(
                """
                {
                  "name": "Trip",
                  "currency": "EUR",
                  "targetAmount": 999999999999999.9999,
                  "targetMonth": "2030-03",
                  "contributionPlan": {"type": "CUSTOM", "monthlyAmount": 20.2505},
                  "initialContribution": {"accountId": "$accountId", "amount": 100.5001},
                  "icon": "target",
                  "color": "#10B981"
                }
                """.trimIndent(),
            ),
            body,
        )
    }

    @Test
    fun `editing an overdue goal can keep its deadline and saves without creation fields`() {
        val goal = parseGoal(Json.parseToJsonElement(
            """
            {
              "id": "465a8e4a-53ab-420a-afc0-15ddfc9dc94d",
              "name": "Trip",
              "currency": "EUR",
              "targetAmount": 150.25,
              "savedAmount": 50.1234,
              "remainingAmount": 100.1266,
              "progressPercentage": 33.36,
              "targetMonth": "2025-08",
              "contributionPlan": {"type": "RECOMMENDED", "monthlyAmount": 100.1266, "recommendedMonthlyAmount": 100.1266},
              "status": "PAUSED",
              "paceStatus": "ADJUST_PLAN",
              "icon": "home",
              "color": "#10B981"
            }
            """.trimIndent(),
        ).jsonObject)
        val draft = GoalDraft(currency = goal.currency, original = goal, name = "Summer trip")
        val plan = checkNotNull(draft.plan(YearMonth.of(2026, 1)))
        val body = goalPayload(draft, plan, null)

        assertEquals(BigDecimal("50.1234"), goal.saved)
        assertTrue(goal.canEdit)
        assertFalse(goal.canContribute)
        assertNull(goal.projected)
        assertFalse("targetMonth" in body)
        assertFalse("currency" in body)
        assertFalse("initialContribution" in body)
        assertEquals(Json.parseToJsonElement("""{"type":"RECOMMENDED"}"""), body["contributionPlan"])
    }

    @Test
    fun `refund entries reference the original contribution and allow omitted notes`() {
        val originalId = UUID.fromString("465a8e4a-53ab-420a-afc0-15ddfc9dc94d")
        val refund = parseContribution(Json.parseToJsonElement(
            """
            {
              "id": "465a8e4a-53ab-420a-afc0-15ddfc9dc94f",
              "accountId": "$accountId",
              "type": "REFUND",
              "amount": 50.1234,
              "reversalOfContributionId": "$originalId",
              "contributedAt": "2026-03-29T04:15:00+02:00"
            }
            """.trimIndent(),
        ).jsonObject)

        assertEquals(GoalContributionType.REFUND, refund.type)
        assertEquals(originalId, refund.reversalOf)
        assertEquals(BigDecimal("50.1234"), refund.amount)
        assertNull(refund.note)
    }
}
