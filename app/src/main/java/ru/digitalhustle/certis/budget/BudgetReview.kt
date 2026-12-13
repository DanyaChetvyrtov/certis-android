package ru.digitalhustle.certis.budget

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.category.categoryColor
import ru.digitalhustle.certis.ui.CertisCard
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

@Composable
internal fun BudgetOptimize(state: BudgetState, locale: Locale, model: BudgetViewModel) {
    val constraints = state.optimizationConstraints ?: return
    val currency = state.period.currency
    val amount = parseBudgetAmount(state.target)
    val canGenerate = state.canGenerate()
    CertisCard {
        Text(stringResource(R.string.budget_optimize), style = MaterialTheme.typography.titleLarge)
        if (!constraints.feasible) {
            BudgetError(R.string.budget_infeasible)
            BudgetViolations(constraints.violations, currency, locale)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BudgetMetric(R.string.budget_savings_floor, budgetMoney(constraints.floor, currency, locale))
                BudgetMetric(R.string.budget_maximum_savings, budgetMoney(constraints.maximumSavings, currency, locale))
            }
            BudgetAmountField(state.target, R.string.budget_target_savings, state.editable, onChange = model::changeTarget)
            if (amount != null && (amount < constraints.floor || amount > constraints.maximumSavings)) {
                BudgetError(R.string.budget_target_out_of_range)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { model.changeTarget(constraints.floor.input()) }, enabled = state.editable) {
                    Text(stringResource(R.string.budget_at_floor))
                }
                TextButton(onClick = { model.changeTarget(constraints.maximumSavings.input()) }, enabled = state.editable) {
                    Text(stringResource(R.string.budget_at_maximum))
                }
            }
            Button(onClick = model::optimize, enabled = canGenerate) {
                Text(stringResource(R.string.budget_calculate))
            }
            val run = state.run
            if (run?.status == BudgetRunStatus.INFEASIBLE && amount?.compareTo(run.target) == 0) {
                BudgetError(R.string.budget_infeasible)
                BudgetViolations(run.violations, currency, locale)
            }
        }
        OutlinedButton(onClick = { model.openStep(BudgetStep.CONSTRAINTS) }, enabled = state.editable) {
            Text(stringResource(R.string.budget_constraints))
        }
    }
}

internal fun LazyListScope.budgetReview(state: BudgetState, locale: Locale) {
    val run = state.run
    val plan = state.plan ?: return
    val currency = state.period.currency
    val committed = state.step == BudgetStep.APPLIED
    if (run == null) {
        if (!state.busy) item { CertisCard { BudgetError(R.string.budget_no_result) } }
        return
    }
    item {
        CertisCard {
            Text(
                stringResource(if (committed) R.string.budget_applied_title else R.string.budget_review),
                style = MaterialTheme.typography.titleLarge,
            )
            run.result?.let { result ->
                BudgetMetric(R.string.budget_result_savings, budgetMoney(result.savings, currency, locale), true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BudgetMetric(R.string.budget_total_allocation, budgetMoney(result.allocated, currency, locale))
                    BudgetMetric(R.string.budget_target_savings, budgetMoney(run.target, currency, locale))
                    if (result.additionalSavings.signum() != 0) {
                        BudgetMetric(R.string.budget_additional_savings, budgetMoney(result.additionalSavings, currency, locale))
                    }
                }
            }
            BudgetViolations(run.violations, currency, locale)
            if (plan.status == BudgetPlanStatus.APPLIED && state.spending == null && !state.busy) {
                Text(stringResource(R.string.budget_spending_unavailable), style = MaterialTheme.typography.bodySmall)
            }
            if (!committed && !run.canApply(plan)) BudgetError(R.string.budget_result_stale)
        }
    }
    items(run.decisions, key = { it.category.id.toString() }) { decision ->
        BudgetDecisionCard(decision, currency, locale, committed, state.spending?.get(decision.category.id))
    }
}

@Composable
private fun BudgetDecisionCard(
    decision: BudgetDecision,
    currency: String,
    locale: Locale,
    committed: Boolean,
    spent: BigDecimal?,
) {
    CertisCard {
        Text(decision.category.name, style = MaterialTheme.typography.titleMedium)
        Text(
            listOfNotNull(stringResource(decision.role.label), decision.level?.let { stringResource(it.label) }).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!committed) BudgetMetric(R.string.budget_current_limit, budgetMoney(decision.current, currency, locale))
            BudgetMetric(
                if (committed) R.string.budget_limit else R.string.budget_proposed_limit,
                budgetMoney(decision.proposed, currency, locale),
            )
            if (spent != null) BudgetMetric(R.string.budget_spent, budgetMoney(spent, currency, locale))
        }
        if (spent != null) {
            val exceeded = spent > decision.proposed
            val progress = when {
                decision.proposed.signum() > 0 -> spent.divide(decision.proposed, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                exceeded -> 1f
                else -> 0f
            }
            val tint = when {
                exceeded -> MaterialTheme.colorScheme.error
                decision.category.color != null -> categoryColor(decision.category.color)
                else -> MaterialTheme.colorScheme.primary
            }
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = tint)
            if (exceeded) BudgetError(R.string.budget_overspent)
        }
    }
}

@Composable
internal fun BudgetReviewActions(state: BudgetState, canApply: Boolean, model: BudgetViewModel) {
    var applying by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { applying = true }, enabled = state.editable && canApply) {
            Text(stringResource(R.string.budget_apply))
        }
        OutlinedButton(onClick = { model.openStep(BudgetStep.OPTIMIZE) }, enabled = state.editable && state.canOpen(BudgetStep.OPTIMIZE)) {
            Text(stringResource(R.string.budget_change_target))
        }
        TextButton(onClick = model::dismissOptimization, enabled = state.editable && canApply) {
            Text(stringResource(R.string.budget_dismiss_run))
        }
    }
    if (applying) ConfirmBudgetAction(
        R.string.budget_apply, R.string.budget_apply_detail, { applying = false }, model::apply,
    )
}

@Composable
private fun BudgetViolations(violations: List<BudgetViolation>, currency: String, locale: Locale) {
    violations.forEach { violation ->
        val shortfall = violation.shortfall
        if (shortfall != null && shortfall.signum() > 0) {
            Text(
                stringResource(R.string.budget_shortfall, budgetMoney(shortfall, currency, locale)),
                modifier = Modifier.padding(vertical = 2.dp),
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            BudgetError(if (violation.code == "MINIMUM_ALLOCATION_EXCEEDS_CAPACITY") R.string.budget_target_out_of_range else R.string.budget_infeasible)
        }
    }
}
