package ru.digitalhustle.certis.budget

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.digitalhustle.certis.category.CategoryType
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

class BudgetContractTest {
    private val category = BudgetCategory(UUID.fromString("6e2651ef-90c7-4e51-9b82-d7c607d98c2f"), "Rent")

    @Test
    fun `forecast sends only changed items and included manual adjustments without rounding`() {
        val edited = ForecastItem(
            "RECURRING:rent", "Rent", CategoryType.EXPENSE, BudgetSource.RECURRING, category,
            LocalDate.of(2026, 12, 1), BigDecimal("20000.1234"), true,
        )
        val unchanged = edited.copy(key = "ACTUAL:rent")
        val itemId = UUID.fromString("defe74e4-6afd-4d18-9811-b7b79cc68540")
        val manual = edited.copy(key = "MANUAL:$itemId", source = BudgetSource.MANUAL, manualId = itemId)
        val preview = ForecastPreview(9, "sha256:" + "0".repeat(64), 3, listOf(edited, unchanged))
        val draft = ForecastDraft(
            preview,
            listOf(
                edited.copy(included = false),
                unchanged.copy(amount = BigDecimal("20000.12340")),
                manual.copy(amount = BigDecimal("999999999999999.9999")),
                manual.copy(key = "MANUAL:excluded", manualId = UUID.randomUUID(), included = false),
            ),
        )

        assertEquals(
            Json.parseToJsonElement(
                """
                {
                  "expectedVersion": 9,
                  "sourceFingerprint": "${preview.fingerprint}",
                  "overrides": [{"sourceKey": "RECURRING:rent", "included": false, "amount": 20000.1234}],
                  "manualAdjustments": [{
                    "clientId": "$itemId",
                    "operationType": "EXPENSE",
                    "title": "Rent",
                    "categoryId": "${category.id}",
                    "expectedDate": "2026-12-01",
                    "amount": 999999999999999.9999
                  }]
                }
                """.trimIndent(),
            ),
            forecastPayload(draft),
        )
    }

    @Test
    fun `required variable constraint preserves mandatory payments and increasing funding levels`() {
        val mandatory = BigDecimal("1000.0001")
        val original = BudgetConstraint.manual(category)
        val selected = original.useRecurringMinimum(mandatory)
        assertTrue(selected.isValid(mandatory))
        assertFalse(original.isValid(mandatory))
        assertFalse(selected.copy(levels = selected.levels + (BudgetFunding.BALANCED to BigDecimal.ZERO)).isValid(mandatory))
        val snapshot = BudgetConstraints(
            14, 3, null, false, BigDecimal.ZERO, BigDecimal("5000"), BigDecimal("3999.9999"),
            true, emptyList(), listOf(selected),
        )
        val params = constraintsPayload(ConstraintsDraft(snapshot, emptyList()), BigDecimal("1250.50"))
        assertEquals(
            Json.parseToJsonElement(
                """
                {
                  "expectedVersion": 14,
                  "forecastRevision": 3,
                  "savingsFloorAmount": 1250.50,
                  "categories": [{
                    "categoryId": "${category.id}",
                    "allocationType": "VARIABLE",
                    "constraintRole": "REQUIRED",
                    "requiredAmount": 1000.0001,
                    "priority": "MEDIUM",
                    "fundingLevels": [
                      {"level": "MINIMUM", "amount": 1000.0001},
                      {"level": "BALANCED", "amount": 1000.0001},
                      {"level": "COMFORTABLE", "amount": 1000.0001}
                    ]
                  }]
                }
                """.trimIndent(),
            ),
            params,
        )
    }

    @Test
    fun `only the current feasible run can be applied to the matching plan revision`() {
        val planId = UUID.fromString("38597967-d3ec-459d-a0d5-3ad456ed54b1")
        val runId = UUID.fromString("6db6210b-7afa-4ab9-8ee8-ab389d8da96b")
        val plan = parseBudgetPlan(Json.parseToJsonElement(
            """
            {
              "id": "$planId", "revision": 2, "status": "DRAFT", "currentStep": "REVIEW", "version": 5,
              "forecast": {"revision": 1, "status": "CURRENT"},
              "constraints": {"revision": 2, "status": "CONFIRMED"},
              "currentOptimization": {"id": "$runId"},
              "capabilities": {
                "canEditForecast": true, "canEditConstraints": true, "canRunOptimization": true,
                "canApply": true, "canCancel": true
              }
            }
            """.trimIndent(),
        ).jsonObject)
        val run = parseBudgetRun(Json.parseToJsonElement(
            """
            {
              "id": "$runId", "planVersion": 5, "status": "GENERATED",
              "input": {"forecastRevision": 1, "constraintsRevision": 2, "targetSavingsAmount": 1250.50},
              "result": {"totalAllocation": 3000.12, "actualSavings": 1999.88, "additionalSavingsComparedWithCurrent": 250.50},
              "decisions": [],
              "constraintChecks": [{"satisfied": true}],
              "violations": []
            }
            """.trimIndent(),
        ).jsonObject)
        assertTrue(run.canApply(plan))
        assertFalse(run.canApply(plan.copy(version = 6)))
        assertFalse(run.canApply(plan.copy(optimizationId = null)))
        assertFalse(run.canApply(plan.copy(forecastStatus = BudgetForecastStatus.STALE)))
        assertFalse(run.copy(checksPassed = false).canApply(plan))
        assertEquals(BigDecimal("1999.88"), run.result?.savings)
    }
}
