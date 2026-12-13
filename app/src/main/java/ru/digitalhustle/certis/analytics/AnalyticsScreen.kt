package ru.digitalhustle.certis.analytics

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.ui.CertisCard
import ru.digitalhustle.certis.ui.CertisTitle
import ru.digitalhustle.certis.ui.CertisWordmark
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
    val axis = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }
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
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CertisWordmark()
                        IconButton(onClick = model::refresh, enabled = enabled) {
                            Icon(Icons.Outlined.Refresh, stringResource(R.string.tx_refresh))
                        }
                    }
                    CertisTitle(R.string.analytics)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MonthControl(filters, locale, enabled, model::changeFilters, Modifier.weight(1f))
                        AnalyticsMenu(
                            label = filters.currency,
                            options = listOf("RUB", "USD", "EUR").map { it to it },
                            enabled = enabled,
                        ) { model.changeFilters(filters.copy(currency = it)) }
                    }
                }
            }
            (state.cashFlow as? AnalyticsPanel.Data)?.let { panel ->
                item { CashFlowSummary(panel.value.totals, filters.range, money::format) }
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
    modifier: Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onChange(filters.copy(month = filters.month.minusMonths(1))) },
                enabled = enabled && filters.month.year > 1,
            ) { Icon(Icons.Outlined.KeyboardArrowLeft, stringResource(R.string.category_previous_month)) }
            Text(
                filters.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
                    .replaceFirstChar { it.titlecase(locale) },
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { onChange(filters.copy(month = filters.month.plusMonths(1))) },
                enabled = enabled && filters.month < YearMonth.now(),
            ) { Icon(Icons.Outlined.KeyboardArrowRight, stringResource(R.string.category_next_month)) }
        }
    }
}

@Composable
private fun CashFlowControls(
    filters: AnalyticsFilters,
    enabled: Boolean,
    onChange: (AnalyticsFilters) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.Center) {
        AnalyticsMenu(
            label = rangeLabel(filters.range),
            options = CashRange.entries.map { it to rangeLabel(it) },
            enabled = enabled,
            accented = true,
        ) { onChange(filters.copy(range = it)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = stringResource(R.string.analytics_compare)
            Text(label, style = MaterialTheme.typography.bodySmall)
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
private fun <T> AnalyticsMenu(
    label: String,
    options: List<Pair<T, String>>,
    enabled: Boolean,
    accented: Boolean = false,
    onSelect: (T) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val buttonContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        Text(label)
        Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).size(18.dp))
    }
    Box {
        if (accented) {
            FilledTonalButton(
                onClick = { expanded = true },
                enabled = enabled,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                content = buttonContent,
            )
        } else {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = enabled,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                content = buttonContent,
            )
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            options.forEach { (value, title) ->
                DropdownMenuItem(text = { Text(title) }, onClick = {
                    expanded = false
                    onSelect(value)
                })
            }
        }
    }
}

@Composable
private fun CashFlowSummary(totals: CashTotals, range: CashRange, money: (BigDecimal) -> String) {
    val ink = MaterialTheme.colorScheme.onTertiaryContainer
    val secondary = ink.copy(alpha = 0.78f)
    val net = money(totals.net).let { if (totals.net.signum() > 0) "+$it" else it }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = ink,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (range == CashRange.MONTH) stringResource(R.string.analytics_net)
                    else stringResource(R.string.analytics_summary_period, stringResource(R.string.analytics_net), rangeLabel(range)),
                    style = MaterialTheme.typography.titleMedium,
                    color = secondary,
                )
                Text(net, style = MaterialTheme.typography.displaySmall)
            }
            HorizontalDivider(color = ink.copy(alpha = 0.35f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CashSummary(stringResource(R.string.analytics_income), money(totals.income), secondary, Modifier.weight(1f))
                CashSummary(stringResource(R.string.analytics_expenses), money(totals.expenses), secondary, Modifier.weight(1f))
            }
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
private fun CashSummary(label: String, value: String, labelColor: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = labelColor)
        Text(value, style = MaterialTheme.typography.titleMedium)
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
    val legend: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            slices.forEachIndexed { index, slice ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val name = slice.name ?: stringResource(R.string.analytics_other)
                val label = stringResource(R.string.analytics_slice, name, percent.format(slice.share.movePointLeft(2)))
                Box(
                    Modifier.fillMaxWidth().selectable(selected == index, role = Role.Button) {
                        selected = if (selected == index) -1 else index
                    }.padding(vertical = 7.dp),
                ) {
                    ChartLegendRow(colors[index], label, money(slice.amount))
                }
            }
        }
    }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 310.dp && fontScale <= 1.15f) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SpendingRing(slices, colors, selected.takeIf { it >= 0 }, money(center), Modifier.size(130.dp))
                Box(Modifier.weight(1f)) { legend() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    SpendingRing(slices, colors, selected.takeIf { it >= 0 }, money(center), Modifier.size(156.dp))
                }
                legend()
            }
        }
    }
}

@Composable
private fun ChartPanel(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    CertisCard {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() })
        content()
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
