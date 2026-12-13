package ru.digitalhustle.certis.budget

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.category.CategoryType
import ru.digitalhustle.certis.transaction.TransactionPicker
import ru.digitalhustle.certis.ui.CertisCard
import java.math.BigDecimal
import java.util.Locale

internal fun LazyListScope.budgetConstraints(state: BudgetState, locale: Locale, model: BudgetViewModel) {
    val draft = state.constraints ?: return
    val enabled = state.editable
    val currency = state.period.currency
    val floor = parseBudgetAmount(draft.floor)
    val fits = floor != null && floor <= draft.maximumSavings
    item {
        CertisCard {
            Text(stringResource(R.string.budget_constraints), style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BudgetMetric(R.string.budget_expected_income, budgetMoney(draft.snapshot.income, currency, locale))
                BudgetMetric(R.string.budget_protected, budgetMoney(draft.required, currency, locale))
                BudgetMetric(R.string.budget_minimum_allocation, budgetMoney(draft.minimum, currency, locale))
                BudgetMetric(R.string.budget_maximum_savings, budgetMoney(draft.maximumSavings, currency, locale))
            }
            BudgetAmountField(draft.floor, R.string.budget_savings_floor, enabled, onChange = model::changeFloor)
            if (floor != null && !fits) {
                Text(
                    stringResource(R.string.budget_shortfall, budgetMoney(floor - draft.maximumSavings, currency, locale)),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    item {
        var add by rememberSaveable { mutableStateOf(false) }
        OutlinedButton(onClick = { add = true }, enabled = enabled) {
            Text(stringResource(R.string.budget_add_category))
        }
        if (add) AddBudgetCategory(state, draft, model) { add = false }
    }
    if (draft.categories.isEmpty()) item { CertisCard { Text(stringResource(R.string.budget_no_constraint_rows)) } }
    items(draft.categories, key = { it.category.id.toString() }) { category ->
        ConstraintCard(category, draft, currency, locale, enabled, model)
    }
}

@Composable
private fun ConstraintCard(
    category: BudgetConstraint,
    draft: ConstraintsDraft,
    currency: String,
    locale: Locale,
    enabled: Boolean,
    model: BudgetViewModel,
) {
    var edit by rememberSaveable { mutableStateOf(false) }
    var recurringOpen by rememberSaveable { mutableStateOf(false) }
    val recurring = draft.recurring(category.category.id)
    CertisCard {
        Text(category.category.name, style = MaterialTheme.typography.titleMedium)
        Text(
            if (category.allocation == BudgetAllocation.FIXED) {
                stringResource(R.string.budget_fixed)
            } else {
                stringResource(category.role.label)
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (category.role == BudgetRole.REQUIRED) {
                BudgetMetric(R.string.budget_protected, budgetMoney(category.required, currency, locale))
            }
            BudgetFunding.entries.forEach { level ->
                category.levels[level]?.let { BudgetMetric(level.label, budgetMoney(it, currency, locale)) }
            }
        }
        category.priority?.let {
            Text(
                stringResource(R.string.tx_labeled_value, stringResource(R.string.budget_priority), stringResource(it.label)),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { edit = true }, enabled = enabled) {
                Text(stringResource(R.string.budget_edit_constraint))
            }
            if (recurring.isNotEmpty()) {
                TextButton(onClick = { recurringOpen = true }, enabled = enabled) {
                    Text(stringResource(R.string.budget_recurring_operations))
                }
            }
            if (draft.removeAllowed(category)) {
                TextButton(onClick = { model.removeConstraint(category) }, enabled = enabled) {
                    Text(stringResource(R.string.budget_remove))
                }
            }
        }
    }
    if (edit) ConstraintEditor(category, draft.mandatory(category.category.id), enabled, model::updateConstraint) {
        edit = false
    }
    if (recurringOpen) RecurringBudgetDialog(category, draft, currency, locale, model) { recurringOpen = false }
}

@Composable
private fun AddBudgetCategory(state: BudgetState, draft: ConstraintsDraft, model: BudgetViewModel, close: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var edit by rememberSaveable { mutableStateOf(false) }
    val options = state.categoryOptions[CategoryType.EXPENSE]?.filter { option ->
        draft.categories.none { it.category.id == option.id }
    }
    val category = options?.find { it.id.toString() == selected }
    LaunchedEffect(Unit) { if (options == null) model.loadCategories(CategoryType.EXPENSE) }
    if (edit && category != null) {
        ConstraintEditor(BudgetConstraint.manual(category), BigDecimal.ZERO, state.editable, model::updateConstraint, close)
        return
    }
    BudgetEditorDialog(
        title = stringResource(R.string.budget_add_category),
        close = close,
        action = R.string.budget_continue,
        enabled = category != null,
        busy = state.busy,
        save = { edit = true },
    ) {
        when {
            options == null -> CategoryOptionsRetry(!state.busy) { model.loadCategories(CategoryType.EXPENSE) }
            options.isEmpty() -> Text(stringResource(R.string.budget_no_categories))
            else -> TransactionPicker(
                stringResource(R.string.tx_category), selected, options.map { it.id.toString() to it.name },
                !state.busy,
            ) { selected = it }
        }
    }
}

@Composable
private fun ConstraintEditor(
    category: BudgetConstraint,
    mandatory: BigDecimal,
    enabled: Boolean,
    onSave: (BudgetConstraint) -> Unit,
    close: () -> Unit,
) {
    val fixed = category.allocation == BudgetAllocation.FIXED
    var role by rememberSaveable { mutableStateOf(category.role) }
    var priority by rememberSaveable { mutableStateOf(category.priority ?: BudgetPriority.MEDIUM) }
    var required by rememberSaveable { mutableStateOf(category.required.input()) }
    var minimum by rememberSaveable { mutableStateOf(category.levelInput(BudgetFunding.MINIMUM)) }
    var balanced by rememberSaveable { mutableStateOf(category.levelInput(BudgetFunding.BALANCED)) }
    var comfortable by rememberSaveable { mutableStateOf(category.levelInput(BudgetFunding.COMFORTABLE)) }
    val requiredAmount = if (role == BudgetRole.REQUIRED) parseBudgetAmount(required) else BigDecimal.ZERO
    val values = listOf(minimum, balanced, comfortable).map(::parseBudgetAmount)
    val updated = requiredAmount?.let { amount ->
        val levels = if (fixed) emptyMap() else BudgetFunding.entries.zip(values).mapNotNull { (level, value) ->
            value?.let { level to it }
        }.toMap()
        category.copy(role = role, priority = priority.takeUnless { fixed }, required = amount, levels = levels)
            .takeIf { (fixed || values.all { it != null }) && it.isValid(mandatory) }
    }

    BudgetEditorDialog(
        title = category.category.name,
        close = close,
        enabled = enabled && updated != null,
        save = {
            updated?.let(onSave)
            close()
        },
    ) {
        if (!fixed) {
            TransactionPicker(
                stringResource(R.string.budget_role), role,
                BudgetRole.entries.filter { mandatory.signum() == 0 || it == BudgetRole.REQUIRED }
                    .map { it to stringResource(it.label) },
                enabled,
            ) { role = it }
            TransactionPicker(
                stringResource(R.string.budget_priority), priority,
                BudgetPriority.entries.map { it to stringResource(it.label) }, enabled,
            ) { priority = it }
        }
        if (role == BudgetRole.REQUIRED) {
            BudgetAmountField(required, R.string.budget_protected, enabled) { required = it }
        }
        if (!fixed) {
            BudgetAmountField(minimum, R.string.budget_minimum, enabled) { minimum = it }
            BudgetAmountField(balanced, R.string.budget_balanced, enabled) { balanced = it }
            BudgetAmountField(comfortable, R.string.budget_comfortable, enabled) { comfortable = it }
        }
        if (!fixed && updated == null) BudgetError(R.string.budget_invalid_levels)
        if (requiredAmount != null && requiredAmount < mandatory) BudgetError(R.string.budget_required_minimum)
    }
}

private fun BudgetConstraint.levelInput(level: BudgetFunding): String =
    (levels[level] ?: levels.entries.filter { it.key < level }.maxByOrNull { it.key }?.value ?: required).input()

@Composable
private fun RecurringBudgetDialog(
    category: BudgetConstraint,
    draft: ConstraintsDraft,
    currency: String,
    locale: Locale,
    model: BudgetViewModel,
    close: () -> Unit,
) {
    val recurring = draft.recurring(category.category.id)
    val total = recurring.fold(BigDecimal.ZERO) { amount, item -> amount + item.amount }
    val initial = draft.recurringSelection[category.category.id] ?: if (total.compareTo(category.required) == 0) {
        recurring.mapTo(mutableSetOf(), ForecastItem::key)
    } else {
        recurring.filter(ForecastItem::required).mapTo(mutableSetOf(), ForecastItem::key)
    }
    var selected by rememberSaveable(
        stateSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() }),
    ) { mutableStateOf(initial) }
    val canChange = category.allocation == BudgetAllocation.VARIABLE
    val protected = recurring.filter { it.required || it.key in selected }
        .fold(BigDecimal.ZERO) { amount, item -> amount + item.amount }
    BudgetEditorDialog(
        title = category.category.name,
        close = close,
        action = R.string.budget_use_recurring,
        save = if (canChange) {
            {
                model.useRecurringMinimum(category, selected + recurring.filter(ForecastItem::required).map(ForecastItem::key))
                close()
            }
        } else null,
    ) {
        Text(stringResource(R.string.budget_recurring_operations))
        recurring.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (canChange) {
                    Checkbox(
                        checked = item.required || item.key in selected,
                        enabled = !item.required,
                        onCheckedChange = { checked ->
                            selected = if (checked) selected + item.key else selected - item.key
                        },
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(item.title)
                    item.date?.let { Text(budgetDate(it, locale), style = MaterialTheme.typography.bodySmall) }
                }
                Text(budgetMoney(item.amount, currency, locale))
            }
        }
        BudgetMetric(
            R.string.budget_protected,
            budgetMoney(maxOf(protected, draft.mandatory(category.category.id)), currency, locale),
        )
    }
}
