package ru.digitalhustle.certis.budget

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ru.digitalhustle.certis.R
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

@Composable
internal fun BudgetAmountField(
    text: String,
    @StringRes label: Int,
    enabled: Boolean,
    positive: Boolean = false,
    onChange: (String) -> Unit,
) {
    val parsed = parseBudgetAmount(text)
    val invalid = text.isNotBlank() && (parsed == null || (positive && parsed.signum() == 0))
    OutlinedTextField(
        text, onChange, Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(stringResource(label)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        isError = invalid,
        supportingText = if (invalid) {
            { Text(stringResource(if (positive) R.string.tx_invalid_amount else R.string.budget_invalid_amount)) }
        } else null,
    )
}

@Composable
internal fun BudgetMetric(@StringRes label: Int, value: String, prominent: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = if (prominent) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
internal fun BudgetSaveActions(enabled: Boolean, canContinue: Boolean, save: (Boolean) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { save(false) }, enabled = enabled) {
            Text(stringResource(R.string.budget_save))
        }
        Button(onClick = { save(true) }, enabled = enabled && canContinue) {
            Text(stringResource(R.string.budget_continue))
        }
    }
}

@Composable
internal fun BudgetEditorDialog(
    title: String,
    close: () -> Unit,
    @StringRes action: Int = R.string.category_save,
    busy: Boolean = false,
    enabled: Boolean = true,
    save: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = close) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content,
                )
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = close) {
                        Text(stringResource(if (save == null) R.string.tx_close_details else R.string.account_cancel))
                    }
                    if (save != null) Button(onClick = save, enabled = enabled && !busy) {
                        Text(stringResource(action))
                    }
                }
            }
        }
    }
}

internal fun budgetMoney(amount: BigDecimal, currency: String, locale: Locale): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        this.currency = Currency.getInstance(currency)
        maximumFractionDigits = 4
    }.format(amount)

internal fun budgetDate(date: LocalDate, locale: Locale): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

internal val BudgetFunding.label get() = when (this) {
    BudgetFunding.MINIMUM -> R.string.budget_minimum
    BudgetFunding.BALANCED -> R.string.budget_balanced
    BudgetFunding.COMFORTABLE -> R.string.budget_comfortable
}

internal val BudgetRole.label get() = when (this) {
    BudgetRole.REQUIRED -> R.string.budget_required
    BudgetRole.FLEXIBLE -> R.string.budget_flexible
}

internal val BudgetPriority.label get() = when (this) {
    BudgetPriority.HIGH -> R.string.budget_high
    BudgetPriority.MEDIUM -> R.string.budget_medium
    BudgetPriority.LOW -> R.string.budget_low
}
