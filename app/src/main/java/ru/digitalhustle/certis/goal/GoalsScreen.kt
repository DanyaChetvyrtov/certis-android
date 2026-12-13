package ru.digitalhustle.certis.goal

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.category.StepControl
import ru.digitalhustle.certis.category.categoryColor
import ru.digitalhustle.certis.transaction.TransactionPicker
import ru.digitalhustle.certis.ui.CertisCard
import ru.digitalhustle.certis.ui.CertisTitle
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

@Composable
internal fun GoalsScreen(model: GoalsViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val query = state.query
    val enabled = !state.busy
    val page = state.page

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CertisTitle(R.string.goals, Modifier.weight(1f))
                    Button(onClick = { model.edit() }, enabled = enabled) {
                        Text(stringResource(R.string.goal_new))
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransactionPicker(
                        stringResource(R.string.goal_currency), query.currency,
                        GoalCurrencies.map { it to it }, enabled,
                    ) { model.changeQuery(query.copy(currency = it)) }
                    OutlinedButton(onClick = model::reload, enabled = enabled) {
                        Text(stringResource(R.string.tx_refresh))
                    }
                }
            }
            if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.overview?.let { overview ->
                item { GoalOverviewCard(overview, query.currency, locale) }
            }
            if (state.overviewError) {
                item { GoalRetry(R.string.goal_overview_error, enabled, model::reload) }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoalStatus.entries.forEach { status ->
                        FilterChip(
                            selected = query.status == status,
                            onClick = { model.changeQuery(query.copy(status = status)) },
                            enabled = enabled,
                            label = { Text(stringResource(status.label)) },
                        )
                    }
                }
                TransactionPicker(
                    stringResource(R.string.goal_sort), query.sort,
                    GoalSort.entries.map { it to stringResource(it.label) }, enabled,
                ) { model.changeQuery(query.copy(sort = it)) }
            }
            if (state.listError) {
                item { GoalRetry(R.string.goal_list_error, enabled, model::reload) }
            } else if (page?.items?.isEmpty() == true && enabled) {
                item { CertisCard { Text(stringResource(R.string.goal_empty)) } }
            }
            items(page?.items.orEmpty(), key = { it.id.toString() }) { goal ->
                CertisCard {
                    GoalSummary(goal, locale)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { model.open(goal) }, enabled = enabled) {
                            Text(stringResource(R.string.goal_details))
                        }
                        if (goal.canContribute) {
                            TextButton(onClick = { model.startPayment(goal) }, enabled = enabled) {
                                Text(stringResource(R.string.goal_contribute))
                            }
                        }
                    }
                }
            }
            if (page != null && page.totalPages > 1) {
                item {
                    StepControl(
                        label = stringResource(R.string.category_page, state.pageIndex + 1, page.totalPages),
                        previousLabel = R.string.category_previous_page,
                        nextLabel = R.string.category_next_page,
                        previous = { model.changePage(state.pageIndex - 1) },
                        next = { model.changePage(state.pageIndex + 1) },
                        previousEnabled = enabled && state.pageIndex > 0,
                        nextEnabled = enabled && state.pageIndex + 1 < page.totalPages,
                    )
                }
            }
        }
    }
    GoalDialogs(state, locale, model)
}

@Composable
private fun GoalOverviewCard(overview: GoalOverview, currency: String, locale: Locale) {
    CertisCard {
        Text(stringResource(R.string.goal_total_saved, currency), style = MaterialTheme.typography.labelLarge)
        Text(goalMoney(overview.saved, currency, locale), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(
                R.string.goal_monthly_summary,
                goalMoney(overview.contributed, currency, locale),
                goalMoney(overview.planned, currency, locale),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        GoalProgress(overview.progress, MaterialTheme.colorScheme.primary)
        val deadline = overview.nextDeadline
        if (overview.nextGoal != null && deadline != null) {
            Text(
                stringResource(R.string.goal_next, overview.nextGoal, goalMonth(deadline, locale)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun GoalSummary(goal: Goal, locale: Locale) {
    val tint = categoryColor(goal.color)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.size(44.dp),
            shape = MaterialTheme.shapes.medium,
            color = tint.copy(alpha = 0.18f),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(goalIcon(goal.icon).glyph, style = MaterialTheme.typography.titleLarge)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(goal.name, style = MaterialTheme.typography.titleLarge)
            Text(
                goal.deadline?.let { goalMonth(it, locale) } ?: stringResource(R.string.goal_no_deadline),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            stringResource(
                R.string.goal_of_target,
                goalMoney(goal.saved, goal.currency, locale),
                goalMoney(goal.target, goal.currency, locale),
            ),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            NumberFormat.getPercentInstance(locale).format(goal.progress.movePointLeft(2)),
            style = MaterialTheme.typography.labelLarge,
        )
    }
    GoalProgress(goal.progress, tint)
    Text(
        stringResource(if (goal.status == GoalStatus.ACTIVE) goal.pace.label else goal.status.label),
        color = if (goal.status == GoalStatus.ACTIVE && goal.pace == GoalPace.ADJUST_PLAN) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun GoalProgress(progress: BigDecimal, tint: Color) {
    LinearProgressIndicator(
        progress = { progress.movePointLeft(2).toFloat().coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
        color = tint,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}

@Composable
internal fun GoalRetry(@StringRes message: Int, enabled: Boolean, onRetry: () -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        GoalError(message)
        TextButton(onClick = onRetry, enabled = enabled) {
            Text(stringResource(R.string.account_retry))
        }
    }
}

@Composable
internal fun GoalError(@StringRes message: Int) {
    Text(stringResource(message), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

internal fun goalMoney(amount: BigDecimal, code: String, locale: Locale): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance(code)
        maximumFractionDigits = 4
    }.format(amount)

internal fun goalMonth(month: YearMonth, locale: Locale): String =
    month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))

private val GoalStatus.label: Int get() = when (this) {
    GoalStatus.ACTIVE -> R.string.goal_active
    GoalStatus.PAUSED -> R.string.goal_paused
    GoalStatus.ACHIEVED -> R.string.goal_achieved
    GoalStatus.CANCELLED -> R.string.goal_cancelled
}

internal val GoalPace.label: Int get() = when (this) {
    GoalPace.ON_TRACK -> R.string.goal_on_track
    GoalPace.AHEAD -> R.string.goal_ahead
    GoalPace.ADJUST_PLAN -> R.string.goal_adjust_plan
}

private val GoalSort.label: Int get() = when (this) {
    GoalSort.TARGET_MONTH_ASC -> R.string.goal_sort_deadline
    GoalSort.PROGRESS_DESC -> R.string.goal_sort_progress
    GoalSort.CREATED_AT_DESC -> R.string.goal_sort_recent
}
