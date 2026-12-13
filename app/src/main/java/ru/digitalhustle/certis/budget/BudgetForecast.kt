package ru.digitalhustle.certis.budget

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.category.CategoryType
import ru.digitalhustle.certis.transaction.TransactionPicker
import ru.digitalhustle.certis.transaction.parseAmount
import ru.digitalhustle.certis.ui.CertisCard
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

internal fun LazyListScope.budgetForecast(
    state: BudgetState,
    locale: Locale,
    filter: CategoryType?,
    onFilter: (CategoryType?) -> Unit,
    model: BudgetViewModel,
) {
    val draft = state.forecast ?: return
    val enabled = state.editable
    val currency = state.period.currency
    val visible = draft.items.filter { filter == null || it.type == filter }
    item {
        CertisCard {
            BudgetMetric(R.string.budget_forecast_balance, budgetMoney(draft.income - draft.expenses, currency, locale), true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BudgetMetric(R.string.budget_expected_income, budgetMoney(draft.income, currency, locale))
                BudgetMetric(R.string.budget_expected_expenses, budgetMoney(draft.expenses, currency, locale))
                BudgetMetric(R.string.budget_recurring_expenses, budgetMoney(draft.recurring, currency, locale))
            }
            Text(
                stringResource(R.string.budget_forecast_history, draft.preview.historyMonths),
                style = MaterialTheme.typography.bodySmall,
            )
            if (draft.hasUncategorizedExpenses) BudgetError(R.string.budget_uncategorized)
        }
    }
    item {
        ForecastControls(state, locale, filter, onFilter, model)
    }
    if (visible.isEmpty()) item { CertisCard { Text(stringResource(R.string.budget_no_operations)) } }
    items(visible, key = { it.key }) { operation ->
        ForecastOperation(operation, currency, locale, enabled, model)
    }
}

@Composable
private fun ForecastControls(
    state: BudgetState,
    locale: Locale,
    filter: CategoryType?,
    onFilter: (CategoryType?) -> Unit,
    model: BudgetViewModel,
) {
    var add by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(null, CategoryType.INCOME, CategoryType.EXPENSE).forEach { type ->
            FilterChip(
                selected = type == filter,
                onClick = { onFilter(type) },
                label = { Text(stringResource(type?.label ?: R.string.budget_filter_all)) },
            )
        }
    }
    OutlinedButton(onClick = { add = true }, enabled = state.editable) {
        Text(stringResource(R.string.budget_add_operation))
    }
    if (add) ManualForecastDialog(state, locale, model) { add = false }
}

@Composable
private fun ForecastOperation(
    operation: ForecastItem,
    currency: String,
    locale: Locale,
    editable: Boolean,
    model: BudgetViewModel,
) {
    var edit by rememberSaveable { mutableStateOf(false) }
    val source = stringResource(operation.source.label)
    val type = stringResource(operation.type.label)
    CertisCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(operation.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(
                budgetMoney(operation.amount, currency, locale),
                style = MaterialTheme.typography.titleSmall,
                color = if (operation.included) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            listOfNotNull(type, source, operation.category?.name, operation.date?.let { budgetDate(it, locale) }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(if (operation.included) R.string.budget_included else R.string.budget_excluded))
                Switch(
                    checked = operation.included,
                    enabled = editable,
                    onCheckedChange = { model.updateItem(operation.copy(included = it)) },
                )
            }
            TextButton(onClick = { edit = true }, enabled = editable) {
                Text(stringResource(R.string.budget_edit_amount))
            }
            if (operation.manualId != null) {
                TextButton(onClick = { model.removeItem(operation) }, enabled = editable) {
                    Text(stringResource(R.string.budget_remove))
                }
            }
        }
    }
    if (edit) {
        var amountText by rememberSaveable { mutableStateOf(operation.amount.input()) }
        val amount = parseAmount(amountText)
        BudgetEditorDialog(
            title = operation.title,
            close = { edit = false },
            enabled = editable && amount != null,
            save = {
                amount?.let { model.updateItem(operation.copy(amount = it)) }
                edit = false
            },
        ) {
            BudgetAmountField(amountText, R.string.tx_amount, editable, positive = true) { amountText = it }
        }
    }
}

@Composable
private fun ManualForecastDialog(state: BudgetState, locale: Locale, model: BudgetViewModel, close: () -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(CategoryType.EXPENSE) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    val options = state.categoryOptions[type]
    val category = options?.find { it.id.toString() == selected }
    val amount = parseAmount(amountText)
    val enabled = state.editable
    LaunchedEffect(type) { if (options == null) model.loadCategories(type) }
    BudgetEditorDialog(
        title = stringResource(R.string.budget_add_operation),
        close = close,
        action = R.string.budget_add,
        busy = state.busy,
        enabled = enabled && title.isNotBlank() && amount != null && (type == CategoryType.INCOME || category != null),
        save = {
            if (amount != null) model.addItem(title, type, category, day?.let(LocalDate::parse), amount)
            close()
        },
    ) {
        TransactionPicker(
            stringResource(R.string.budget_operation_type), type,
            CategoryType.entries.map { it to stringResource(it.label) },
            enabled,
        ) {
            type = it
            selected = null
        }
        OutlinedTextField(
            title, { title = it.take(255) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.budget_operation_name)) },
            singleLine = true,
            enabled = enabled,
        )
        BudgetAmountField(amountText, R.string.tx_amount, enabled, positive = true) { amountText = it }
        if (options == null) {
            CategoryOptionsRetry(enabled) { model.loadCategories(type) }
        } else if (options.isNotEmpty()) {
            val entries = options.map { it.id.toString() to it.name }
            val choices = if (type == CategoryType.INCOME) listOf(null to stringResource(R.string.tx_uncategorized)) + entries else entries
            TransactionPicker(stringResource(R.string.tx_category), selected, choices, enabled) { selected = it }
        } else if (type == CategoryType.EXPENSE) {
            Text(stringResource(R.string.budget_no_categories))
        }
        BudgetDateField(state.period.month, day?.let(LocalDate::parse), locale, enabled) { day = it?.toString() }
    }
}

@Composable
internal fun CategoryOptionsRetry(enabled: Boolean, retry: () -> Unit) {
    if (enabled) {
        BudgetError(R.string.budget_categories_error)
        TextButton(onClick = retry) { Text(stringResource(R.string.account_retry)) }
    }
}

@Composable
private fun BudgetDateField(
    month: YearMonth,
    date: LocalDate?,
    locale: Locale,
    enabled: Boolean,
    onSelect: (LocalDate?) -> Unit,
) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            enabled = enabled,
            onClick = {
                val current = date ?: month.atDay(1)
                val zone = ZoneId.systemDefault()
                DatePickerDialog(
                    context,
                    { _, year, monthIndex, day -> onSelect(LocalDate.of(year, monthIndex + 1, day)) },
                    current.year, current.monthValue - 1, current.dayOfMonth,
                ).apply {
                    datePicker.minDate = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    datePicker.maxDate = month.atEndOfMonth().atStartOfDay(zone).toInstant().toEpochMilli()
                    show()
                }
            },
        ) {
            Text(if (date == null) stringResource(R.string.budget_optional_date) else budgetDate(date, locale))
        }
        if (date != null) {
            TextButton(onClick = { onSelect(null) }, enabled = enabled) {
                Text(stringResource(R.string.budget_clear_date))
            }
        }
    }
}

private val CategoryType.label get() = when (this) {
    CategoryType.INCOME -> R.string.category_income
    CategoryType.EXPENSE -> R.string.category_expense
}

private val BudgetSource.label get() = when (this) {
    BudgetSource.RECURRING -> R.string.budget_source_recurring
    BudgetSource.HISTORICAL_CATEGORY -> R.string.budget_source_history
    BudgetSource.CURRENT_LIMIT -> R.string.budget_source_limit
    BudgetSource.MANUAL -> R.string.budget_source_manual
    BudgetSource.ACTUAL -> R.string.budget_source_actual
}
