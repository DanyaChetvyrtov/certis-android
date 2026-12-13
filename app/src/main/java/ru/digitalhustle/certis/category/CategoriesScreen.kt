package ru.digitalhustle.certis.category

import androidx.annotation.StringRes
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.ui.CertisCard
import ru.digitalhustle.certis.ui.CertisTitle
import androidx.core.graphics.toColorInt
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

@Composable
internal fun CategoriesScreen(model: CategoriesViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val query = state.query
    val currentPage = state.page
    val locale = LocalConfiguration.current.locales[0]

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CertisTitle(R.string.categories)
                    Button(
                        onClick = { model.edit() },
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(stringResource(R.string.category_add))
                    }
                    CategoryControls(query, locale, !state.busy, model::changeQuery)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CategoryAnalyticsPanels(state, locale, model)
                }
            }
            if (state.busy) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            if (state.draft == null && state.archiveTarget == null && state.review == null) {
                state.error?.let { error ->
                    item {
                        CategoryError(error)
                        TextButton(onClick = model::reload, enabled = !state.busy) {
                            Text(stringResource(R.string.account_retry))
                        }
                    }
                }
            }
            if (!state.busy && currentPage?.categories?.isEmpty() == true) {
                item { Text(stringResource(R.string.category_empty)) }
            }
            items(currentPage?.categories.orEmpty(), key = { it.id.toString() }) { category ->
                CategoryCard(
                    category = category,
                    currency = query.currency,
                    locale = locale,
                    enabled = !state.busy,
                    onEdit = { model.edit(category) },
                    onArchive = { model.confirmArchive(category) },
                )
            }
            if (currentPage != null && currentPage.totalPages > 1) {
                item {
                    StepControl(
                        label = stringResource(R.string.category_page, query.page + 1, currentPage.totalPages),
                        previousLabel = R.string.category_previous_page,
                        nextLabel = R.string.category_next_page,
                        previous = { model.changeQuery(query.copy(page = query.page - 1)) },
                        next = { model.changeQuery(query.copy(page = query.page + 1)) },
                        previousEnabled = !state.busy && query.page > 0,
                        nextEnabled = !state.busy && query.page + 1 < currentPage.totalPages,
                    )
                }
            }
        }
    }

    state.draft?.let { CategoryEditor(it, state.busy, state.error, model) }
    state.archiveTarget?.let { ArchiveDialog(it, state.busy, state.error, model) }
    state.review?.let { CategoryAssignmentDialog(it, state, locale, model) }
}

@Composable
private fun CategoryControls(
    query: CategoryQuery,
    locale: Locale,
    enabled: Boolean,
    onChange: (CategoryQuery) -> Unit,
) {
    StepControl(
        label = query.month.label(locale),
        previousLabel = R.string.category_previous_month,
        nextLabel = R.string.category_next_month,
        previous = { onChange(query.copy(month = query.month.plusMonths(-1), page = 0)) },
        next = { onChange(query.copy(month = query.month.plusMonths(1), page = 0)) },
        previousEnabled = enabled && query.month.year > 1,
        nextEnabled = enabled && query.month != CategoryMonth.current(),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CategoryMenu(
            label = stringResource(R.string.category_currency_filter, query.currency),
            options = listOf("RUB", "USD", "EUR").map { it to it },
            enabled = enabled,
        ) { currency -> onChange(query.copy(currency = currency, page = 0)) }
        CategoryMenu(
            label = stringResource(R.string.category_sort_filter, sortLabel(query.sort)),
            options = CategorySort.entries.map { it to sortLabel(it) },
            enabled = enabled,
        ) { sort -> onChange(query.copy(sort = sort, page = 0)) }
    }
}

@Composable
internal fun <T> CategoryMenu(
    label: String,
    options: List<Pair<T, String>>,
    enabled: Boolean,
    onChange: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) { Text(label) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = {
                    expanded = false
                    onChange(value)
                })
            }
        }
    }
}

@Composable
internal fun StepControl(
    label: String,
    @StringRes previousLabel: Int,
    @StringRes nextLabel: Int,
    previous: () -> Unit,
    next: () -> Unit,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = previous, enabled = previousEnabled) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(previousLabel))
        }
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
        IconButton(onClick = next, enabled = nextEnabled) {
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, stringResource(nextLabel))
        }
    }
}

@Composable
private fun CategoryCard(
    category: Category,
    currency: String,
    locale: Locale,
    enabled: Boolean,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
) {
    val icon = CategoryIcon.entries.firstOrNull { it.apiValue == category.icon }
    val money = NumberFormat.getCurrencyInstance(locale).apply { this.currency = Currency.getInstance(currency) }
    val percentage = NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 }
    CertisCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val color = categoryColor(category.color)
            Box(
                Modifier.size(40.dp).background(color.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(icon?.glyph ?: "●", color = color)
            }
            Column(Modifier.weight(1f)) {
                Text(category.name, style = MaterialTheme.typography.titleMedium)
                val type = typeLabel(category.type)
                Text(
                    if (category.archived) stringResource(R.string.category_archived_type, type) else type,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Text(money.format(category.amount), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(
                R.string.category_monthly_metrics,
                pluralStringResource(R.plurals.category_transaction_count, category.count, category.count),
                percentage.format(category.share.movePointLeft(2)),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        CategoryPercentageBar(category.share, categoryColor(category.color))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!category.archived) {
                TextButton(onClick = onEdit, enabled = enabled) {
                    Text(stringResource(R.string.category_edit))
                }
            }
            TextButton(onClick = onArchive, enabled = enabled) {
                Text(stringResource(if (category.archived) R.string.category_restore else R.string.category_archive))
            }
        }
    }
}

@Composable
private fun CategoryEditor(draft: CategoryDraft, busy: Boolean, error: Int?, model: CategoriesViewModel) {
    AlertDialog(
        onDismissRequest = model::dismissDialog,
        title = { Text(stringResource(if (draft.id == null) R.string.category_add else R.string.category_edit)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { model.updateDraft(draft.copy(name = it)) },
                    label = { Text(stringResource(R.string.category_name)) },
                    singleLine = true,
                    enabled = !busy,
                    isError = error == R.string.category_name_invalid,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (draft.id == null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CategoryType.entries.forEach { type ->
                            FilterChip(
                                selected = draft.type == type,
                                onClick = { model.updateDraft(draft.copy(type = type)) },
                                label = { Text(typeLabel(type)) },
                                enabled = !busy,
                            )
                        }
                    }
                } else {
                    Text(typeLabel(draft.type))
                }
                Text(stringResource(R.string.category_icon))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CategoryIcon.entries.forEach { icon ->
                        val label = stringResource(icon.label)
                        FilterChip(
                            selected = icon.apiValue == draft.icon,
                            onClick = { model.updateDraft(draft.copy(icon = icon.apiValue)) },
                            label = { Text(icon.glyph) },
                            enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = label },
                        )
                    }
                }
                Text(stringResource(R.string.category_color))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CategoryColor.entries.forEach { color ->
                        val label = stringResource(color.label)
                        FilterChip(
                            selected = color.hex.equals(draft.color, ignoreCase = true),
                            onClick = { model.updateDraft(draft.copy(color = color.hex)) },
                            label = { Box(Modifier.size(20.dp).background(categoryColor(color.hex), CircleShape)) },
                            enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = label },
                        )
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { CategoryError(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = model::save, enabled = !busy) {
                Text(stringResource(R.string.category_save))
            }
        },
        dismissButton = {
            TextButton(onClick = model::dismissDialog, enabled = !busy) {
                Text(stringResource(R.string.account_cancel))
            }
        },
    )
}

@Composable
private fun ArchiveDialog(category: Category, busy: Boolean, error: Int?, model: CategoriesViewModel) {
    val title = if (category.archived) R.string.category_restore_confirm else R.string.category_archive_confirm
    val action = if (category.archived) R.string.category_restore else R.string.category_archive
    AlertDialog(
        onDismissRequest = model::dismissDialog,
        title = { Text(stringResource(title, category.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!category.archived) Text(stringResource(R.string.category_archive_description))
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { CategoryError(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = model::archiveOrRestore, enabled = !busy) { Text(stringResource(action)) }
        },
        dismissButton = {
            TextButton(onClick = model::dismissDialog, enabled = !busy) {
                Text(stringResource(R.string.account_cancel))
            }
        },
    )
}

@Composable
private fun CategoryError(@StringRes error: Int) =
    Text(stringResource(error), color = MaterialTheme.colorScheme.error)

@Composable
private fun typeLabel(type: CategoryType) = stringResource(
    if (type == CategoryType.EXPENSE) R.string.category_expense else R.string.category_income,
)

@Composable
private fun sortLabel(sort: CategorySort) = stringResource(when (sort) {
    CategorySort.NAME -> R.string.category_sort_name
    CategorySort.AMOUNT_DESC -> R.string.category_sort_amount_desc
    CategorySort.AMOUNT_ASC -> R.string.category_sort_amount_asc
})

@Composable
internal fun categoryColor(value: String): Color =
    runCatching { Color(value.toColorInt()) }
        .getOrElse { MaterialTheme.colorScheme.primary }

private enum class CategoryIcon(val apiValue: String, val glyph: String, @param:StringRes val label: Int) {
    Gift("gift", "🎁", R.string.category_icon_gift),
    Food("utensils", "🍴", R.string.category_icon_food),
    Transport("transport", "🚌", R.string.category_icon_transport),
    Health("heart", "♥", R.string.category_icon_health),
    Home("home", "🏠", R.string.category_icon_home),
    Shopping("shopping-cart", "🛒", R.string.category_icon_shopping),
    Recurring("repeat", "🔁", R.string.category_icon_repeat),
    Work("briefcase", "💼", R.string.category_icon_work),
}

private enum class CategoryColor(val hex: String, @param:StringRes val label: Int) {
    Coral("#E6655A", R.string.category_color_coral),
    Orange("#E58E4E", R.string.category_color_orange),
    Gold("#BC9555", R.string.category_color_gold),
    Green("#10B981", R.string.category_color_green),
    Teal("#429792", R.string.category_color_teal),
    Blue("#5982B3", R.string.category_color_blue),
    Purple("#8969AD", R.string.category_color_purple),
    Navy("#0A2343", R.string.category_color_navy),
    Slate("#8C9AB8", R.string.category_color_slate),
}
