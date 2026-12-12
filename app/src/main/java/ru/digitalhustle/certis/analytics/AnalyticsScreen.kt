package ru.digitalhustle.certis.analytics

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.digitalhustle.certis.R
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

@Composable
internal fun AnalyticsScreen(model: AnalyticsViewModel, onCategories: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val filters = state.filters
    val locale = LocalConfiguration.current.locales[0]
    val money = NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance(filters.currency)
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }
    val axis = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    val enabled = !state.busy
    LaunchedEffect(model) { model.refresh() }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 730.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.analytics),
                        style = MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    MonthControl(filters, locale, enabled, model::changeFilters)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("RUB", "USD", "EUR").forEach { currency ->
                            FilterChip(
                                selected = filters.currency == currency,
                                onClick = { model.changeFilters(filters.copy(currency = currency)) },
                                label = { Text(currency) },
                                enabled = enabled,
                            )
                        }
                        TextButton(onClick = model::refresh, enabled = enabled) {
                            Text(stringResource(R.string.tx_refresh))
                        }
                    }
                }
            }
            item {
                ChartPanel(R.string.analytics_cash_flow) {
                    CashFlowControls(filters, enabled, model::changeFilters)
                    PanelContent(state.cashFlow, enabled, model::refresh) { flow ->
                        CashFlowBody(flow, state.previous, filters.range, locale, money::format, axis::format)
                    }
                    state.previous?.let { previous ->
                        if (previous is AnalyticsPanel.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (previous is AnalyticsPanel.Failed) {
                            Text(stringResource(R.string.analytics_compare_failed),
                                color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = model::refresh, enabled = enabled) {
                                Text(stringResource(R.string.account_retry))
                            }
                        }
                    }
                }
            }
            item {
                ChartPanel(R.string.analytics_category_trend) {
                    PanelContent(state.trend, enabled, model::refresh) { series ->
                        TrendBody(series, filters.month, locale, money::format, axis::format)
                    }
                }
            }
            item {
                ChartPanel(R.string.analytics_category_spending) {
                    PanelContent(state.spending, enabled, model::refresh) { spending ->
                        SpendingBody(spending, money::format, locale)
                    }
                    TextButton(onClick = onCategories) { Text(stringResource(R.string.categories)) }
                }
            }
        }
    }
}

@Composable
private fun MonthControl(
    filters: AnalyticsFilters,
    locale: Locale,
    enabled: Boolean,
    onChange: (AnalyticsFilters) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        IconButton(
            onClick = { onChange(filters.copy(month = filters.month.minusMonths(1))) },
            enabled = enabled && filters.month.year > 1,
        ) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.category_previous_month)) }
        Text(filters.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
            style = MaterialTheme.typography.titleMedium)
        IconButton(
            onClick = { onChange(filters.copy(month = filters.month.plusMonths(1))) },
            enabled = enabled && filters.month < YearMonth.now(),
        ) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, stringResource(R.string.category_next_month)) }
    }
}

@Composable
private fun CashFlowControls(
    filters: AnalyticsFilters,
    enabled: Boolean,
    onChange: (AnalyticsFilters) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box {
            OutlinedButton(onClick = { expanded = true }, enabled = enabled) {
                Text(stringResource(R.string.analytics_period, rangeLabel(filters.range)))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                CashRange.entries.forEach { range ->
                    DropdownMenuItem(text = { Text(rangeLabel(range)) }, onClick = {
                        expanded = false
                        onChange(filters.copy(range = range))
                    })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = stringResource(R.string.analytics_compare)
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = filters.compare,
                onCheckedChange = { onChange(filters.copy(compare = it)) },
                enabled = enabled,
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

@Composable
private fun CashFlowBody(
    flow: CashFlow,
    comparison: AnalyticsPanel<CashFlow>?,
    range: CashRange,
    locale: Locale,
    money: (BigDecimal) -> String,
    axis: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val incomeLabel = stringResource(R.string.analytics_income)
    val expenseLabel = stringResource(R.string.analytics_expenses)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CashSummary(incomeLabel, money(flow.totals.income), colors.primary, Modifier.weight(1f))
        CashSummary(expenseLabel, money(flow.totals.expenses), colors.error, Modifier.weight(1f))
    }
    CashSummary(stringResource(R.string.analytics_net), money(flow.totals.net), colors.onSurface, Modifier.fillMaxWidth())

    val previous = (comparison as? AnalyticsPanel.Data)?.value
    val previousPoints = alignedPrevious(flow, previous, ZoneId.systemDefault())
    val labels = cashPointLabels(flow, range, locale)
    val series = buildList {
        add(ChartSeries(incomeLabel, colors.primary, flow.points.map { it.totals.income }))
        add(ChartSeries(expenseLabel, colors.error, flow.points.map { it.totals.expenses }))
        if (previous != null) {
            add(ChartSeries(stringResource(R.string.analytics_prior_series, incomeLabel),
                colors.primary, previousPoints.map { it?.totals?.income }, dashed = true))
            add(ChartSeries(stringResource(R.string.analytics_prior_series, expenseLabel),
                colors.error, previousPoints.map { it?.totals?.expenses }, dashed = true))
        }
    }
    if (series.none { line -> line.values.any { it?.signum() == 1 } }) {
        EmptyChart()
    } else {
        FinancialPlot(labels, series, stacked = false, formatMoney = money, formatAxis = axis)
    }
}

@Composable
private fun CashSummary(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
private fun TrendBody(
    series: List<SpendingSeries>,
    month: YearMonth,
    locale: Locale,
    money: (BigDecimal) -> String,
    axis: (BigDecimal) -> String,
) {
    val months = (5L downTo 0).map(month::minusMonths)
    val formatter = DateTimeFormatter.ofPattern("MMM", locale)
    val other = stringResource(R.string.analytics_other)
    val lines = series.mapIndexed { index, category ->
        val amounts = category.points.associate { it.month to it.amount }
        ChartSeries(
            label = if (category.categoryId == null) other else category.name,
            color = spendingColor(category.color, index),
            values = months.map { amounts[it] ?: BigDecimal.ZERO },
        )
    }

    if (lines.none { line -> line.values.any { it.signumOrZero() > 0 } }) {
        EmptyChart()
    } else {
        FinancialPlot(months.map { it.format(formatter) }, lines, stacked = true, formatMoney = money, formatAxis = axis)
    }
}

@Composable
private fun SpendingBody(spending: SpendingBreakdown, money: (BigDecimal) -> String, locale: Locale) {
    val slices = spending.slices()
    if (slices.isEmpty()) {
        EmptyChart()
        return
    }

    var selected by rememberSaveable(slices) { mutableIntStateOf(-1) }
    val center = slices.getOrNull(selected)?.amount ?: spending.total
    val percent = NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 }
    val colors = slices.mapIndexed { index, slice -> spendingColor(slice.color, index) }
    SpendingRing(slices, colors, selected.takeIf { it >= 0 }, money(center))
    slices.forEachIndexed { index, slice ->
        val name = slice.name ?: stringResource(R.string.analytics_other)
        val label = stringResource(R.string.analytics_slice, name, percent.format(slice.share.movePointLeft(2)))
        Box(
            Modifier.fillMaxWidth().clickable(role = Role.Button) {
                selected = if (selected == index) -1 else index
            }.padding(vertical = 5.dp),
        ) {
            ChartLegendRow(colors[index], label, money(slice.amount))
        }
    }
}

@Composable
private fun ChartPanel(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun <T> PanelContent(panel: AnalyticsPanel<T>, enabled: Boolean, retry: () -> Unit, content: @Composable (T) -> Unit) {
    when (panel) {
        AnalyticsPanel.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        AnalyticsPanel.Failed -> {
            Text(stringResource(R.string.analytics_load_failed), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = retry, enabled = enabled) { Text(stringResource(R.string.account_retry)) }
        }
        is AnalyticsPanel.Data -> content(panel.value)
    }
}

@Composable
private fun EmptyChart() = Text(
    stringResource(R.string.analytics_empty), color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun rangeLabel(range: CashRange): String = stringResource(when (range) {
    CashRange.DAY -> R.string.analytics_day
    CashRange.WEEK -> R.string.analytics_week
    CashRange.MONTH -> R.string.analytics_month
    CashRange.SIX_MONTHS -> R.string.analytics_six_months
    CashRange.YEAR -> R.string.analytics_year
})

@Composable
private fun spendingColor(hex: String?, index: Int): Color {
    val palette = listOf(Color(0xFF388A77), Color(0xFFBC6956), Color(0xFF7F72BC), Color(0xFF9C7947), Color(0xFF7796AC))
    val color = hex?.let { runCatching { Color(it.toColorInt()) }.getOrNull() }
    val surface = MaterialTheme.colorScheme.surface
    return color?.takeIf {
        val levels = listOf(it.luminance(), surface.luminance())
        (levels.max() + 0.05f) / (levels.min() + 0.05f) >= 2.5f
    } ?: palette[index % palette.size]
}

private fun BigDecimal?.signumOrZero() = this?.signum() ?: 0

private fun cashPointLabels(flow: CashFlow, range: CashRange, locale: Locale): List<String> {
    val pattern = when (flow.bucket) {
        CashBucket.HOUR -> "HH:mm"
        CashBucket.DAY -> if (range == CashRange.WEEK) "EEE d" else "d MMM"
        CashBucket.MONTH -> "MMM yy"
    }
    val formatter = DateTimeFormatter.ofPattern(pattern, locale)
    return flow.points.map { it.start.format(formatter) }
}

internal fun alignedPrevious(current: CashFlow, previous: CashFlow?, zone: ZoneId): List<CashPoint?> {
    if (previous == null || current.bucket != previous.bucket) return emptyList()
    if (current.bucket != CashBucket.HOUR) {
        return current.points.indices.map(previous.points::getOrNull)
    }

    // Hour buckets follow local wall time, so a daylight-saving transition can omit or repeat an hour.
    fun byHour(points: List<CashPoint>) = points.groupBy { it.start.atZoneSameInstant(zone).hour }
    val previousHours = byHour(previous.points)
    val occurrence = mutableMapOf<Int, Int>()
    return current.points.map { point ->
        val hour = point.start.atZoneSameInstant(zone).hour
        val index = occurrence[hour] ?: 0
        occurrence[hour] = index + 1
        previousHours[hour]?.getOrNull(index)
    }
}
