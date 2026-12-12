package ru.digitalhustle.certis.transaction

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun TransactionEditor(
    dialog: TransactionDialog,
    state: TransactionsState,
    model: TransactionsViewModel,
) {
    val title = when (dialog) {
        is TransactionDialog.Edit -> if (dialog.transaction == null) R.string.tx_add else R.string.tx_edit
        is TransactionDialog.Move -> R.string.tx_add_transfer
        is TransactionDialog.Account -> R.string.tx_add_account
        is TransactionDialog.Delete -> R.string.tx_confirm_delete
        is TransactionDialog.Reverse -> R.string.tx_confirm_reverse
    }
    val confirm = when (dialog) {
        is TransactionDialog.Delete -> R.string.account_delete
        is TransactionDialog.Reverse -> R.string.tx_reverse
        else -> R.string.profile_save
    }
    val enabled = !state.busy
    AlertDialog(
        onDismissRequest = model::dismissDialog,
        title = { Text(stringResource(title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (dialog) {
                    is TransactionDialog.Edit -> EditTransactionFields(dialog, state, model)
                    is TransactionDialog.Move -> TransferFields(dialog, state, model)
                    is TransactionDialog.Account -> AccountFields(dialog, enabled, model)
                    is TransactionDialog.Delete -> Text(stringResource(R.string.tx_delete_description))
                    is TransactionDialog.Reverse -> Text(stringResource(R.string.tx_reverse_description))
                }
                if (!enabled) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = model::submit, enabled = enabled) { Text(stringResource(confirm)) }
        },
        dismissButton = {
            TextButton(onClick = model::dismissDialog, enabled = enabled) {
                Text(stringResource(R.string.account_cancel))
            }
        },
    )
}

@Composable
private fun EditTransactionFields(
    draft: TransactionDialog.Edit,
    state: TransactionsState,
    model: TransactionsViewModel,
) {
    val enabled = !state.busy
    val current = draft.transaction
    val accounts = state.accounts.filter { !it.closed || it.id == current?.accountId }
    val categories = state.categories.values.filter {
        it.type.name == draft.type.name && (!it.archived || it.id == current?.categoryId)
    }
    TransactionPicker(
        title = stringResource(R.string.tx_type), selected = draft.type, enabled = enabled,
        options = TransactionType.entries.map { it to transactionTypeLabel(it) },
    ) { type ->
        if (type != draft.type) model.updateDialog(draft.copy(type = type, categoryId = null))
    }
    TransactionPicker(
        title = stringResource(R.string.tx_account), selected = draft.accountId, enabled = enabled,
        options = accounts.map { it.id to accountLabel(it) },
    ) { model.updateDialog(draft.copy(accountId = it)) }
    TransactionPicker(
        title = stringResource(R.string.tx_category), selected = draft.categoryId, enabled = enabled,
        options = listOf(null to stringResource(R.string.tx_uncategorized)) +
            categories.map { it.id to categoryLabel(it) },
    ) { model.updateDialog(draft.copy(categoryId = it)) }
    AmountField(draft.amount, stringResource(R.string.tx_amount), enabled, state.error == R.string.tx_invalid_amount) {
        model.updateDialog(draft.copy(amount = it))
    }
    OccurredAtFields(draft.occurredAt, enabled) { model.updateDialog(draft.copy(occurredAt = it)) }
    OutlinedTextField(
        value = draft.merchant,
        onValueChange = { model.updateDialog(draft.copy(merchant = it)) },
        label = { Text(stringResource(R.string.tx_merchant)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = enabled,
    )
    NoteField(draft.note, enabled) { model.updateDialog(draft.copy(note = it)) }
}

@Composable
private fun TransferFields(
    draft: TransactionDialog.Move,
    state: TransactionsState,
    model: TransactionsViewModel,
) {
    val enabled = !state.busy
    val accounts = state.accounts.filterNot(TransactionAccount::closed)
    val source = accounts.firstOrNull { it.id == draft.sourceId }
    val destinations = accounts.filter { it.id != source?.id && it.currency == source?.currency }
    TransactionPicker(
        title = stringResource(R.string.tx_from_account), selected = draft.sourceId, enabled = enabled,
        options = accounts.map { it.id to accountLabel(it) },
    ) { id ->
        if (id != draft.sourceId) model.updateDialog(draft.copy(sourceId = id, destinationId = null))
    }
    TransactionPicker(
        title = stringResource(R.string.tx_to_account), selected = draft.destinationId, enabled = enabled,
        options = destinations.map { it.id to accountLabel(it) },
    ) { model.updateDialog(draft.copy(destinationId = it)) }
    if (source != null && destinations.isEmpty()) Text(stringResource(R.string.tx_transfer_accounts))
    AmountField(draft.amount, stringResource(R.string.tx_amount), enabled, state.error == R.string.tx_invalid_amount) {
        model.updateDialog(draft.copy(amount = it))
    }
    OccurredAtFields(draft.occurredAt, enabled) { model.updateDialog(draft.copy(occurredAt = it)) }
    NoteField(draft.note, enabled) { model.updateDialog(draft.copy(note = it)) }
}

@Composable
private fun AccountFields(draft: TransactionDialog.Account, enabled: Boolean, model: TransactionsViewModel) {
    OutlinedTextField(
        value = draft.name,
        onValueChange = { model.updateDialog(draft.copy(name = it)) },
        label = { Text(stringResource(R.string.tx_account_name)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = enabled,
    )
    TransactionPicker(
        title = stringResource(R.string.tx_type), selected = draft.type, enabled = enabled,
        options = TransactionAccountType.entries.map { type ->
            type to stringResource(when (type) {
                TransactionAccountType.CASH -> R.string.tx_account_cash
                TransactionAccountType.BANK -> R.string.tx_account_bank
                TransactionAccountType.CARD -> R.string.tx_account_card
                TransactionAccountType.INVESTMENT -> R.string.tx_account_investment
            })
        },
    ) { model.updateDialog(draft.copy(type = it)) }
    TransactionPicker(
        title = stringResource(R.string.profile_currency), selected = draft.currency, enabled = enabled,
        options = listOf("RUB", "USD", "EUR").map { it to it },
    ) { model.updateDialog(draft.copy(currency = it)) }
    AmountField(draft.balance, stringResource(R.string.tx_opening_balance), enabled) {
        model.updateDialog(draft.copy(balance = it))
    }
}

@Composable
private fun AmountField(
    value: String,
    label: String,
    enabled: Boolean,
    error: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        enabled = enabled,
        isError = error,
    )
}

@Composable
private fun NoteField(note: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = note, onValueChange = onChange,
        label = { Text(stringResource(R.string.tx_note)) },
        modifier = Modifier.fillMaxWidth(), maxLines = 4, enabled = enabled,
    )
}

@Composable
private fun OccurredAtFields(value: OffsetDateTime, enabled: Boolean, onChange: (OffsetDateTime) -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val local = value.atZoneSameInstant(zone)
    val date = local.toLocalDate()
    val time = local.toLocalTime()

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            enabled = enabled,
            onClick = {
                DatePickerDialog(context, { _, year, month, day ->
                    val dateTime = LocalDate.of(year, month + 1, day).atTime(time)
                    onChange(ZonedDateTime.ofLocal(dateTime, zone, local.offset).toOffsetDateTime())
                }, date.year, date.monthValue - 1, date.dayOfMonth).show()
            },
        ) {
            val label = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
            Text(stringResource(R.string.tx_date, label))
        }
        OutlinedButton(
            enabled = enabled,
            onClick = {
                TimePickerDialog(context, { _, hour, minute ->
                    val dateTime = date.atTime(LocalTime.of(hour, minute))
                    onChange(ZonedDateTime.ofLocal(dateTime, zone, local.offset).toOffsetDateTime())
                }, time.hour, time.minute, DateFormat.is24HourFormat(context)).show()
            },
        ) {
            val label = time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
            Text(stringResource(R.string.tx_time, label))
        }
    }
}
