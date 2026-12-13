package ru.digitalhustle.certis.budget

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.category.CategoryType
import ru.digitalhustle.certis.category.StepControl
import ru.digitalhustle.certis.ui.CertisCard
import ru.digitalhustle.certis.ui.CertisTitle
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun BudgetScreen(model: BudgetViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val period = state.period
    val plan = state.plan
    var filter by rememberSaveable(period.month.toString()) { mutableStateOf<CategoryType?>(null) }
    var cancelPlan by rememberSaveable(plan?.id?.toString()) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        key(period, state.step) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    CertisTitle(R.string.budget)
                    StepControl(
                        label = period.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
                        previousLabel = R.string.category_previous_month,
                        nextLabel = R.string.category_next_month,
                        previous = { model.changeMonth(period.month.minusMonths(1)) },
                        next = { model.changeMonth(period.month.plusMonths(1)) },
                        previousEnabled = !state.busy && period.month > YearMonth.of(1, 1),
                        nextEnabled = !state.busy && period.month < YearMonth.of(9999, 12),
                    )
                    Text(stringResource(R.string.budget_currency, period.currency), style = MaterialTheme.typography.labelLarge)
                }
                if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (!state.historyOpen) state.error?.let { error ->
                    item {
                        CertisCard {
                            BudgetError(error)
                            TextButton(onClick = model::reload, enabled = !state.busy) {
                                Text(stringResource(R.string.tx_refresh))
                            }
                        }
                    }
                }
                if (state.loaded) {
                    item {
                        CertisCard {
                            if (plan != null) {
                                Text(
                                    stringResource(R.string.budget_revision_status, plan.revision, stringResource(plan.status.label)),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            } else {
                                Text(stringResource(R.string.budget_empty))
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.viewingHistory) {
                                Button(onClick = model::reload, enabled = !state.busy) {
                                    Text(stringResource(R.string.budget_back_to_current))
                                }
                            } else if (plan?.status != BudgetPlanStatus.DRAFT) {
                                    Button(onClick = model::create, enabled = !state.busy && !state.needsRefresh) {
                                        Text(stringResource(if (plan == null) R.string.budget_create else R.string.budget_new_revision))
                                    }
                                }
                                OutlinedButton(onClick = model::history, enabled = !state.busy) {
                                    Text(stringResource(R.string.budget_history))
                                }
                                if (plan?.capabilities?.cancel == true) {
                                    TextButton(onClick = { cancelPlan = true }, enabled = state.editable) {
                                        Text(stringResource(R.string.budget_cancel))
                                    }
                                }
                            }
                        }
                    }
                }
                if (plan?.status == BudgetPlanStatus.DRAFT && !state.viewingHistory) {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BudgetStep.entries.filterNot { it == BudgetStep.APPLIED }.forEach { step ->
                                FilterChip(
                                    selected = step == state.step,
                                    enabled = !state.busy && !state.needsRefresh && state.canOpen(step),
                                    onClick = { model.openStep(step) },
                                    label = { Text(stringResource(step.label)) },
                                )
                            }
                        }
                    }
                }
                if (plan != null && plan.status != BudgetPlanStatus.CANCELLED) {
                    when (state.step) {
                        BudgetStep.FORECAST -> budgetForecast(state, locale, filter, { filter = it }, model)
                        BudgetStep.CONSTRAINTS -> budgetConstraints(state, locale, model)
                        BudgetStep.OPTIMIZE -> item { BudgetOptimize(state, locale, model) }
                        BudgetStep.REVIEW, BudgetStep.APPLIED -> budgetReview(state, locale)
                    }
                }
            }
        }
        BudgetStepActions(state, model)
    }
    if (cancelPlan) {
        ConfirmBudgetAction(
            R.string.budget_cancel, R.string.budget_cancel_detail, { cancelPlan = false },
        ) { model.cancel() }
    }
    if (state.historyOpen) BudgetHistory(state, locale, model)
}

@Composable
private fun BudgetHistory(state: BudgetState, locale: Locale, model: BudgetViewModel) {
    AlertDialog(
        onDismissRequest = model::closeHistory,
        title = { Text(stringResource(R.string.budget_history)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.error?.let { error ->
                    item {
                        BudgetError(error)
                        TextButton(onClick = model::history, enabled = !state.busy) {
                            Text(stringResource(R.string.account_retry))
                        }
                    }
                }
                val revisions = state.history.orEmpty()
                if (state.history?.isEmpty() == true) item { Text(stringResource(R.string.budget_history_empty)) }
                revisions.forEach { revision ->
                    item {
                        Text(
                            stringResource(R.string.budget_revision_status, revision.revision, stringResource(revision.status.label)),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            revision.created.atZoneSameInstant(ZoneId.systemDefault()).format(
                                DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (revision.status == BudgetPlanStatus.APPLIED || revision.status == BudgetPlanStatus.SUPERSEDED) {
                            TextButton(onClick = { model.openRevision(revision) }, enabled = !state.busy) {
                                Text(stringResource(R.string.budget_view_revision))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = model::closeHistory, enabled = !state.busy) {
                Text(stringResource(R.string.tx_close_details))
            }
        },
    )
}

@Composable
internal fun ConfirmBudgetAction(@StringRes title: Int, @StringRes message: Int, close: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(message)) },
        confirmButton = {
            TextButton(onClick = {
                close()
                confirm()
            }) { Text(stringResource(title)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.navigate_back)) } },
    )
}

@Composable
internal fun BudgetError(@StringRes message: Int) {
    Text(stringResource(message), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

internal val BudgetStep.label: Int get() = when (this) {
    BudgetStep.FORECAST -> R.string.budget_forecast
    BudgetStep.CONSTRAINTS -> R.string.budget_constraints
    BudgetStep.OPTIMIZE -> R.string.budget_optimize
    BudgetStep.REVIEW -> R.string.budget_review
    BudgetStep.APPLIED -> R.string.budget_applied
}

private val BudgetPlanStatus.label: Int get() = when (this) {
    BudgetPlanStatus.DRAFT -> R.string.budget_draft
    BudgetPlanStatus.APPLIED -> R.string.budget_applied
    BudgetPlanStatus.SUPERSEDED -> R.string.budget_superseded
    BudgetPlanStatus.CANCELLED -> R.string.budget_cancelled
}

@Composable
private fun BudgetStepActions(state: BudgetState, model: BudgetViewModel) {
    val plan = state.plan?.takeIf { it.status == BudgetPlanStatus.DRAFT } ?: return
    val enabled = state.editable
    val forecast = state.forecast
    val constraints = state.constraints
    val floor = constraints?.floor?.let(::parseBudgetAmount)
    val run = state.run
    val actions: (@Composable () -> Unit) = when {
        state.step == BudgetStep.FORECAST && forecast != null -> {
            { BudgetSaveActions(enabled, !forecast.hasUncategorizedExpenses, model::saveForecast) }
        }
        state.step == BudgetStep.CONSTRAINTS && constraints != null -> {
            {
                BudgetSaveActions(
                    enabled && floor != null, floor != null && floor <= constraints.maximumSavings, model::saveConstraints,
                )
            }
        }
        state.step == BudgetStep.REVIEW && run != null -> {
            { BudgetReviewActions(state, run.canApply(plan), model) }
        }
        else -> return
    }
    Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { actions() }
    }
}
