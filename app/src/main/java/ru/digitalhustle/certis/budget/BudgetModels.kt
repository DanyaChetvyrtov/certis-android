package ru.digitalhustle.certis.budget

import ru.digitalhustle.certis.category.CategoryType
import ru.digitalhustle.certis.transaction.parseAmount
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.util.UUID

internal enum class BudgetStep { FORECAST, CONSTRAINTS, OPTIMIZE, REVIEW, APPLIED }
internal enum class BudgetPlanStatus { DRAFT, APPLIED, SUPERSEDED, CANCELLED }
internal enum class BudgetForecastStatus { MISSING, CURRENT, STALE }
internal enum class BudgetSource { RECURRING, HISTORICAL_CATEGORY, CURRENT_LIMIT, MANUAL, ACTUAL }
internal enum class BudgetFunding { MINIMUM, BALANCED, COMFORTABLE }
internal enum class BudgetPriority { HIGH, MEDIUM, LOW }
internal enum class BudgetAllocation { FIXED, VARIABLE }
internal enum class BudgetRole { REQUIRED, FLEXIBLE }
internal enum class BudgetRunStatus { GENERATED, INFEASIBLE, APPLIED, DISMISSED, STALE }

internal data class BudgetPeriod(val month: YearMonth, val currency: String) {
    fun parameters() = mapOf("month" to month.toString(), "currency" to currency)
}

internal data class BudgetCapabilities(
    val forecast: Boolean,
    val constraints: Boolean,
    val optimize: Boolean,
    val apply: Boolean,
    val cancel: Boolean,
)

internal data class BudgetPlan(
    val id: UUID,
    val revision: Int,
    val status: BudgetPlanStatus,
    val step: BudgetStep,
    val version: Long,
    val forecastStatus: BudgetForecastStatus,
    val forecastRevision: Int?,
    val constraintsRevision: Int?,
    val optimizationId: UUID?,
    val capabilities: BudgetCapabilities,
) {
    val resumeStep get() =
        if (status == BudgetPlanStatus.DRAFT && forecastStatus == BudgetForecastStatus.STALE) {
            BudgetStep.FORECAST
        } else step
}

internal data class BudgetRevision(
    val id: UUID,
    val revision: Int,
    val status: BudgetPlanStatus,
    val created: OffsetDateTime,
)

internal data class BudgetCategory(val id: UUID, val name: String, val color: String? = null)

internal data class ForecastItem(
    val key: String,
    val title: String,
    val type: CategoryType,
    val source: BudgetSource,
    val category: BudgetCategory?,
    val date: LocalDate?,
    val amount: BigDecimal,
    val included: Boolean,
    val required: Boolean = false,
    val manualId: UUID? = null,
)

internal data class ForecastPreview(
    val version: Long,
    val fingerprint: String,
    val historyMonths: Int,
    val items: List<ForecastItem>,
)

internal data class ForecastDraft(val preview: ForecastPreview, val items: List<ForecastItem> = preview.items) {
    val income get() = total { it.type == CategoryType.INCOME }
    val expenses get() = total { it.type == CategoryType.EXPENSE }
    val recurring get() = total { it.type == CategoryType.EXPENSE && it.source == BudgetSource.RECURRING }
    val hasUncategorizedExpenses get() =
        items.any { it.included && it.type == CategoryType.EXPENSE && it.category == null }

    private fun total(filter: (ForecastItem) -> Boolean) =
        items.filter { it.included && filter(it) }.fold(BigDecimal.ZERO) { sum, item -> sum + item.amount }
}

internal data class BudgetConstraint(
    val category: BudgetCategory,
    val allocation: BudgetAllocation,
    val role: BudgetRole,
    val required: BigDecimal,
    val priority: BudgetPriority?,
    val levels: Map<BudgetFunding, BigDecimal>,
    val sourceKeys: List<String>,
) {
    fun useRecurringMinimum(amount: BigDecimal): BudgetConstraint = copy(
        role = if (amount.signum() > 0) BudgetRole.REQUIRED else BudgetRole.FLEXIBLE,
        required = amount,
        levels = levels.mapValues { (level, current) ->
            if (level == BudgetFunding.MINIMUM) amount else maxOf(current, amount)
        },
    )

    fun isValid(mandatory: BigDecimal): Boolean {
        if (required < mandatory) return false
        if (allocation == BudgetAllocation.FIXED) {
            return role == BudgetRole.REQUIRED && priority == null && levels.isEmpty()
        }
        val ordered = BudgetFunding.entries.mapNotNull(levels::get)
        return priority != null && ordered.isNotEmpty() &&
            (role == BudgetRole.REQUIRED || required.signum() == 0) &&
            ordered.all { it >= required } && ordered.zipWithNext().all { (left, right) -> left <= right }
    }

    companion object {
        fun manual(category: BudgetCategory) = BudgetConstraint(
            category, BudgetAllocation.VARIABLE, BudgetRole.FLEXIBLE, BigDecimal.ZERO,
            BudgetPriority.MEDIUM, BudgetFunding.entries.associateWith { BigDecimal.ZERO }, emptyList(),
        )
    }
}

internal data class BudgetViolation(val code: String, val shortfall: BigDecimal?)

internal data class BudgetConstraints(
    val version: Long,
    val forecastRevision: Int,
    val revision: Int?,
    val confirmed: Boolean,
    val floor: BigDecimal,
    val income: BigDecimal,
    val maximumSavings: BigDecimal,
    val feasible: Boolean,
    val violations: List<BudgetViolation>,
    val categories: List<BudgetConstraint>,
)

internal data class ConstraintsDraft(
    val snapshot: BudgetConstraints,
    val forecast: List<ForecastItem>,
    val floor: String = snapshot.floor.input(),
    val categories: List<BudgetConstraint> = snapshot.categories,
    val recurringSelection: Map<UUID, Set<String>> = emptyMap(),
) {
    val required get() = categories.fold(BigDecimal.ZERO) { total, category -> total + category.required }
    val minimum get() = categories.fold(BigDecimal.ZERO) { total, category ->
        total + (category.levels.values.minOrNull() ?: category.required)
    }
    val maximumSavings get() = snapshot.income - minimum

    fun mandatory(categoryId: UUID): BigDecimal =
        forecast.filter { it.included && it.required && it.type == CategoryType.EXPENSE && it.category?.id == categoryId }
            .fold(BigDecimal.ZERO) { total, item -> total + item.amount }

    fun recurring(categoryId: UUID) =
        forecast.filter { it.included && it.type == CategoryType.EXPENSE &&
            it.source == BudgetSource.RECURRING && it.category?.id == categoryId }
            .sortedBy(ForecastItem::date)

    fun removeAllowed(category: BudgetConstraint) =
        category.sourceKeys.isEmpty() && forecast.none {
            it.included && it.type == CategoryType.EXPENSE && it.category?.id == category.category.id
        }
}

internal data class BudgetRun(
    val id: UUID,
    val version: Long,
    val status: BudgetRunStatus,
    val forecastRevision: Int,
    val constraintsRevision: Int,
    val target: BigDecimal,
    val result: BudgetResult?,
    val decisions: List<BudgetDecision>,
    val violations: List<BudgetViolation>,
    val checksPassed: Boolean,
) {
    fun canApply(plan: BudgetPlan): Boolean =
        status == BudgetRunStatus.GENERATED && result != null &&
            checksPassed && violations.isEmpty() && plan.status == BudgetPlanStatus.DRAFT &&
            plan.capabilities.apply && plan.optimizationId == id && plan.version == version &&
            plan.forecastStatus == BudgetForecastStatus.CURRENT &&
            plan.forecastRevision == forecastRevision && plan.constraintsRevision == constraintsRevision
}

internal data class BudgetResult(val allocated: BigDecimal, val savings: BigDecimal, val additionalSavings: BigDecimal)

internal data class BudgetDecision(
    val category: BudgetCategory,
    val role: BudgetRole,
    val level: BudgetFunding?,
    val current: BigDecimal,
    val proposed: BigDecimal,
)

internal fun parseBudgetAmount(value: String): BigDecimal? =
    parseAmount(value, positive = false)?.takeIf { it.signum() >= 0 }

internal fun BigDecimal.input(): String = stripTrailingZeros().toPlainString()
