package ru.digitalhustle.certis.goal

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.category.StepControl
import ru.digitalhustle.certis.transaction.TransactionPicker
import ru.digitalhustle.certis.transaction.accountLabel
import ru.digitalhustle.certis.transaction.parseAmount
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

@Composable
internal fun GoalEditorDialog(editor: GoalEditor, state: GoalsState, locale: Locale, model: GoalsViewModel) {
    val draft = editor.draft
    val editing = draft.original != null
    val enabled = !state.busy
    val plan = draft.plan()
    val initial = draft.initialAmount()
    val excessiveInitial = !editing && plan != null && initial != null && initial >= plan.target
    val showAccounts = !editing && initial != null && initial.signum() > 0
    val validAccount = state.eligibleAccounts(draft.currency).any { it.id == draft.accountId }
    val canSave = draft.name.isNotBlank() && plan != null && initial != null && !excessiveInitial && (!showAccounts || validAccount)

    GoalDialog(
        title = if (editing) R.string.goal_edit else R.string.goal_new,
        state = state,
        onDismiss = model::dismissDialog,
        footer = {
            TextButton(onClick = model::dismissDialog, enabled = enabled) {
                Text(stringResource(R.string.account_cancel))
            }
            Button(onClick = model::save, enabled = enabled && canSave) {
                Text(stringResource(R.string.category_save))
            }
        },
    ) {
        OutlinedTextField(
            draft.name, { model.changeDraft(draft.copy(name = it.take(100))) },
            Modifier.fillMaxWidth(),
            enabled = enabled,
            label = { Text(stringResource(R.string.goal_name)) },
            singleLine = true,
        )
        if (!editing) {
            TransactionPicker(
                stringResource(R.string.goal_currency), draft.currency,
                GoalCurrencies.map { it to it }, enabled,
            ) { model.changeDraft(draft.copy(currency = it, accountId = null)) }
        }
        GoalAmountField(draft.target, R.string.goal_target_amount, draft.currency, enabled) {
            model.changeDraft(draft.copy(target = it))
        }
        GoalMonthField(draft.month, locale, enabled) { model.changeDraft(draft.copy(month = it)) }
        if (!editing) {
            GoalAmountField(
                draft.initial, R.string.goal_initial_amount, draft.currency, enabled,
                allowZero = true,
            ) { model.changeDraft(draft.copy(initial = it)) }
            if (excessiveInitial) GoalError(R.string.goal_initial_error)
            if (showAccounts) {
                GoalAccountField(
                    draft.currency, draft.accountId, state, locale, model::reloadAccounts,
                ) { model.changeDraft(draft.copy(accountId = it)) }
            }
        }
        TransactionPicker(
            stringResource(R.string.goal_plan), draft.useCustomPlan,
            listOf(
                false to stringResource(R.string.goal_plan_recommended),
                true to stringResource(R.string.goal_plan_custom),
            ),
            enabled,
        ) { model.changeDraft(draft.copy(useCustomPlan = it)) }
        if (draft.useCustomPlan) {
            GoalAmountField(draft.monthly, R.string.goal_monthly_field, draft.currency, enabled) {
                model.changeDraft(draft.copy(monthly = it))
            }
        }
        OutlinedButton(onClick = model::preview, enabled = enabled && draft.previewInput(plan) != null) {
            Text(stringResource(R.string.goal_preview))
        }
        editor.preview?.let { preview ->
            Text(stringResource(
                R.string.goal_recommended_amount,
                goalMoney(preview.recommended, draft.currency, locale),
            ))
            Text(stringResource(R.string.goal_monthly_amount, goalMoney(preview.monthly, draft.currency, locale)))
            preview.projected?.let { Text(stringResource(R.string.goal_projected, goalMonth(it, locale))) }
            Text(stringResource(preview.pace.label), style = MaterialTheme.typography.labelLarge)
        }
        TransactionPicker(
            stringResource(R.string.goal_icon), goalIcon(draft.icon),
            GoalIcon.entries.map { it to "${it.glyph} ${stringResource(it.label)}" },
            enabled,
        ) { model.changeDraft(draft.copy(icon = it.value)) }
        TransactionPicker(
            stringResource(R.string.goal_color), draft.color.uppercase(Locale.ROOT),
            GoalColor.entries.map { it.hex to stringResource(it.label) },
            enabled,
        ) { model.changeDraft(draft.copy(color = it)) }
    }
}

@Composable
internal fun GoalPaymentDialog(draft: GoalPaymentDraft, state: GoalsState, locale: Locale, model: GoalsViewModel) {
    val goal = draft.goal
    val enabled = !state.busy
    val hasAccount = state.eligibleAccounts(goal.currency).any { it.id == draft.accountId }
    val amount = parseAmount(draft.amount)
    val fitsGoal = amount != null && amount <= goal.remaining
    GoalDialog(
        title = R.string.goal_contribute,
        state = state,
        onDismiss = model::dismissDialog,
        footer = {
            TextButton(onClick = model::dismissDialog, enabled = enabled) {
                Text(stringResource(R.string.account_cancel))
            }
            Button(onClick = model::contribute, enabled = enabled && hasAccount && fitsGoal) {
                Text(stringResource(R.string.goal_contribute))
            }
        },
    ) {
        Text(goal.name, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.goal_remaining, goalMoney(goal.remaining, goal.currency, locale)))
        GoalAccountField(goal.currency, draft.accountId, state, locale, model::reloadAccounts) {
            model.changePayment(draft.copy(accountId = it))
        }
        GoalAmountField(draft.amount, R.string.goal_payment_amount, goal.currency, enabled) {
            model.changePayment(draft.copy(amount = it))
        }
        if (amount != null && !fitsGoal) GoalError(R.string.goal_contribution_limit)
        OutlinedTextField(
            draft.note, { model.changePayment(draft.copy(note = it.take(500))) },
            Modifier.fillMaxWidth(),
            enabled = enabled,
            label = { Text(stringResource(R.string.tx_note)) },
            maxLines = 3,
        )
    }
}

@Composable
private fun GoalAmountField(
    value: String,
    @StringRes label: Int,
    currency: String,
    enabled: Boolean,
    allowZero: Boolean = false,
    onChange: (String) -> Unit,
) {
    val amount = if (allowZero) parseInitialAmount(value) else parseAmount(value)
    val invalid = value.isNotBlank() && amount == null
    OutlinedTextField(
        value, onChange,
        Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(stringResource(R.string.tx_labeled_value, stringResource(label), currency)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = invalid,
        supportingText = if (invalid) {
            { Text(stringResource(if (allowZero) R.string.goal_initial_amount_error else R.string.goal_amount_error)) }
        } else null,
    )
}

@Composable
private fun GoalAccountField(
    currency: String,
    selected: UUID?,
    state: GoalsState,
    locale: Locale,
    onReload: () -> Unit,
    onSelect: (UUID?) -> Unit,
) {
    val accounts = state.eligibleAccounts(currency)
    when {
        state.accounts == null -> {
            if (!state.busy) GoalRetry(R.string.goal_accounts_error, true, onReload)
        }
        accounts.isEmpty() -> Text(stringResource(R.string.goal_no_accounts, currency))
        else -> TransactionPicker(
            stringResource(R.string.goal_source_account), selected,
            accounts.map { account ->
                val label = account.balance?.let {
                    stringResource(R.string.tx_labeled_value, account.name, goalMoney(it, currency, locale))
                } ?: accountLabel(account)
                account.id to label
            },
            !state.busy,
            onSelect = onSelect,
        )
    }
}

@Composable
private fun GoalMonthField(month: YearMonth, locale: Locale, enabled: Boolean, onSelect: (YearMonth) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = enabled) {
        Text(stringResource(R.string.tx_labeled_value, stringResource(R.string.goal_deadline), goalMonth(month, locale)))
    }
    if (open) {
        val today = YearMonth.now()
        var year by rememberSaveable { mutableIntStateOf(maxOf(month.year, today.year)) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.goal_deadline)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StepControl(
                        label = year.toString(),
                        previousLabel = R.string.goal_previous_year,
                        nextLabel = R.string.goal_next_year,
                        previous = { year-- },
                        next = { year++ },
                        previousEnabled = year > today.year,
                        nextEnabled = year < 9999,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = 4) {
                        Month.entries.forEach { candidate ->
                            val value = YearMonth.of(year, candidate)
                            FilterChip(
                                selected = value == month,
                                enabled = value >= today,
                                label = { Text(candidate.getDisplayName(TextStyle.SHORT_STANDALONE, locale)) },
                                onClick = {
                                    onSelect(value)
                                    open = false
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.account_cancel)) }
            },
        )
    }
}

internal enum class GoalIcon(val value: String, val glyph: String, @param:StringRes val label: Int) {
    Target("target", "🎯", R.string.goal_icon_target),
    Home("home", "🏠", R.string.goal_icon_home),
    Work("briefcase", "💼", R.string.goal_icon_work),
    Savings("piggy-bank", "🪙", R.string.goal_icon_savings),
    Gift("gift", "🎁", R.string.goal_icon_gift),
}

internal fun goalIcon(value: String): GoalIcon =
    GoalIcon.entries.find { it.value == value } ?: GoalIcon.Target

private enum class GoalColor(val hex: String, @param:StringRes val label: Int) {
    Emerald("#10B981", R.string.goal_color_emerald),
    Gold("#B78B4B", R.string.goal_color_gold),
    Blue("#5982B3", R.string.goal_color_blue),
    Purple("#9165B8", R.string.goal_color_purple),
    Coral("#E6655A", R.string.goal_color_coral),
}
