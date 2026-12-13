package ru.digitalhustle.certis.goal

import ru.digitalhustle.certis.transaction.parseAmount
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.YearMonth
import java.util.UUID

internal enum class GoalStatus { ACTIVE, PAUSED, ACHIEVED, CANCELLED }
internal enum class GoalPace { ON_TRACK, AHEAD, ADJUST_PLAN }
internal enum class GoalContributionType { CONTRIBUTION, REFUND }
internal enum class GoalSort { TARGET_MONTH_ASC, PROGRESS_DESC, CREATED_AT_DESC }

internal val GoalCurrencies = listOf("RUB", "USD", "EUR")

internal data class Goal(
    val id: UUID,
    val name: String,
    val currency: String,
    val target: BigDecimal,
    val saved: BigDecimal,
    val remaining: BigDecimal,
    val progress: BigDecimal,
    val deadline: YearMonth?,
    val monthly: BigDecimal,
    val recommended: BigDecimal,
    val customPlan: Boolean,
    val status: GoalStatus,
    val pace: GoalPace,
    val projected: YearMonth?,
    val icon: String,
    val color: String,
) {
    val canEdit get() = status == GoalStatus.ACTIVE || status == GoalStatus.PAUSED
    val canContribute get() = status == GoalStatus.ACTIVE && remaining.signum() > 0
}

internal data class GoalOverview(
    val saved: BigDecimal,
    val contributed: BigDecimal,
    val planned: BigDecimal,
    val progress: BigDecimal,
    val nextGoal: String?,
    val nextDeadline: YearMonth?,
)

internal data class GoalPage<T>(val items: List<T>, val totalPages: Int)

internal data class GoalsQuery(
    val currency: String,
    val status: GoalStatus = GoalStatus.ACTIVE,
    val sort: GoalSort = GoalSort.TARGET_MONTH_ASC,
) {
    fun parameters(page: Int) = mapOf(
        "currency" to currency,
        "status" to status.name,
        "sort" to sort.name,
        "page" to page.toString(),
    )
}

internal data class GoalContribution(
    val id: UUID,
    val accountId: UUID,
    val reversalOf: UUID?,
    val type: GoalContributionType,
    val amount: BigDecimal,
    val note: String?,
    val date: OffsetDateTime,
)

internal data class GoalPayment(
    val accountId: UUID,
    val amount: BigDecimal,
    val note: String = "",
)

internal data class GoalPlan(
    val currency: String,
    val target: BigDecimal,
    val month: YearMonth,
    val customMonthly: BigDecimal?,
)

internal data class GoalPlanPreview(
    val recommended: BigDecimal,
    val monthly: BigDecimal,
    val projected: YearMonth?,
    val pace: GoalPace,
)

internal data class GoalDraft(
    val currency: String,
    val original: Goal? = null,
    val name: String = original?.name.orEmpty(),
    val target: String = original?.target?.toInput().orEmpty(),
    val month: YearMonth = original?.deadline ?: YearMonth.now().plusMonths(6),
    val useCustomPlan: Boolean = original?.customPlan ?: false,
    val monthly: String = original?.monthly?.toInput().orEmpty(),
    val icon: String = original?.icon ?: "target",
    val color: String = original?.color ?: "#10B981",
    val initial: String = "",
    val accountId: UUID? = null,
) {
    fun plan(now: YearMonth = YearMonth.now()): GoalPlan? {
        val targetAmount = parseAmount(target) ?: return null
        if (month < now && month != original?.deadline) return null
        val customMonthly = if (useCustomPlan) parseAmount(monthly) ?: return null else null
        return GoalPlan(currency, targetAmount, month, customMonthly)
    }

    fun initialAmount(): BigDecimal? =
        if (original != null || initial.isBlank()) BigDecimal.ZERO else parseInitialAmount(initial)

    fun previewInput(plan: GoalPlan? = plan()): GoalPreviewInput? {
        val validPlan = plan ?: return null
        val saved = original?.saved ?: initialAmount() ?: return null
        if (saved >= validPlan.target || month < YearMonth.now()) return null
        return GoalPreviewInput(validPlan, saved)
    }
}

internal data class GoalPreviewInput(val plan: GoalPlan, val saved: BigDecimal)

internal fun parseInitialAmount(input: String): BigDecimal? =
    parseAmount(input, positive = false)?.takeIf { it.signum() >= 0 }

private fun BigDecimal.toInput(): String = stripTrailingZeros().toPlainString()
