package ru.digitalhustle.certis.category

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.ui.CertisCard
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun CategoryAnalyticsPanels(state: CategoriesState, locale: Locale, model: CategoriesViewModel) {
    val analytics = state.analytics
    val isExpense = state.analyticsType == CategoryType.EXPENSE
    val percentage = NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 }
    CertisCard {
        Text(
            stringResource(R.string.category_analytics_month),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryType.entries.forEach { type ->
                FilterChip(
                    selected = state.analyticsType == type,
                    onClick = { model.selectAnalyticsType(type) },
                    label = {
                        Text(stringResource(if (type == CategoryType.EXPENSE) R.string.analytics_expenses else R.string.analytics_income))
                    },
                    enabled = !state.busy,
                )
            }
        }
        Text(
            stringResource(R.string.category_coverage_label, state.query.currency),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            analytics != null -> {
                val coverage = analytics.coverage
                if (coverage == null) {
                    Text(stringResource(R.string.category_coverage_no_activity), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(
                        percentage.format(coverage.movePointLeft(2)),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    CategoryPercentageBar(coverage, MaterialTheme.colorScheme.primary)
                }
                if (analytics.totalCount > 0) {
                    CategoryCoverageNotice(analytics.uncategorizedCount, !state.busy, model::reviewUncategorized)
                }
            }
            state.analyticsError -> {
                Text(stringResource(R.string.analytics_load_failed), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = model::reloadAnalytics, enabled = !state.busy) {
                    Text(stringResource(R.string.account_retry))
                }
            }
            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        state.assignedCount?.let { count ->
            Text(
                pluralStringResource(R.plurals.category_assignment_complete, count, count),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    if (analytics != null) {
        CertisCard {
            Text(
                stringResource(if (isExpense) R.string.category_top_expense else R.string.category_top_income),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (analytics.top.isEmpty()) {
                Text(stringResource(R.string.category_top_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    stringResource(if (isExpense) R.string.category_top_expense_share else R.string.category_top_income_share),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                analytics.top.forEach { category ->
                    val color = categoryColor(category.color)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(8.dp).background(color, CircleShape))
                            Text(category.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(percentage.format(category.share.movePointLeft(2)), style = MaterialTheme.typography.labelLarge)
                        }
                        CategoryPercentageBar(category.share, color)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryCoverageNotice(count: Int, enabled: Boolean, onReview: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (count > 0) {
        Surface(
            onClick = onReview,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = colors.errorContainer,
            contentColor = colors.onErrorContainer,
        ) {
            Row(
                Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Warning, null, Modifier.size(18.dp))
                Text(
                    pluralStringResource(R.plurals.category_needs_category, count, count),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                )
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp))
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = colors.primary)
            Text(stringResource(R.string.category_all_categorized), color = colors.primary)
        }
    }
}

@Composable
internal fun CategoryPercentageBar(percentage: BigDecimal, tint: Color) {
    LinearProgressIndicator(
        progress = { percentage.movePointLeft(2).toFloat().coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(6.dp),
        color = tint,
        trackColor = MaterialTheme.colorScheme.outlineVariant,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}
