package ru.digitalhustle.certis.transaction

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.category.CategoryOption
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

@Composable
internal fun TransactionsScreen(
    model: TransactionsViewModel,
    preferredCurrency: String,
    onCategories: () -> Unit,
    onPlanned: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val accounts = state.accounts.associateBy { it.id }
    val transferTab = state.tab == TransactionsTab.Transfers
    val enabled = !state.busy
    val transfers = state.transfers.orEmpty()
    val reversed = transfers.mapNotNull(Transfer::reversalOf).toSet()

    LaunchedEffect(model) { model.refresh() }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.transactions),
                        style = MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onCategories, enabled = enabled) {
                            Text(stringResource(R.string.categories))
                        }
                        TextButton(onClick = onPlanned, enabled = enabled) {
                            Text(stringResource(R.string.planned_transactions))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !transferTab,
                            onClick = { model.selectTab(TransactionsTab.Transactions) },
                            label = { Text(stringResource(R.string.tx_activity)) },
                            enabled = enabled,
                        )
                        FilterChip(
                            selected = transferTab,
                            onClick = { model.selectTab(TransactionsTab.Transfers) },
                            label = { Text(stringResource(R.string.tx_transfers)) },
                            enabled = enabled,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (transferTab) {
                            Button(onClick = model::addTransfer, enabled = enabled && state.accounts.hasTransferPair()) {
                                Text(stringResource(R.string.tx_add_transfer))
                            }
                        } else {
                            Button(onClick = model::addTransaction, enabled = enabled && state.accounts.any { !it.closed }) {
                                Text(stringResource(R.string.tx_add))
                            }
                        }
                        OutlinedButton(onClick = { model.addAccount(preferredCurrency) }, enabled = enabled) {
                            Text(stringResource(R.string.tx_add_account))
                        }
                    }
                    if (!state.busy && state.error == null) {
                        if (state.accounts.none { !it.closed }) {
                            Text(stringResource(R.string.tx_no_accounts))
                        } else if (transferTab && !state.accounts.hasTransferPair()) {
                            Text(stringResource(R.string.tx_transfer_accounts))
                        }
                    }
                    TransactionFilters(state, locale, model::changeFilter)
                    TextButton(onClick = model::refresh, enabled = enabled) {
                        Text(stringResource(R.string.tx_refresh))
                    }
                }
            }

            if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (state.dialog == null) {
                state.notice?.let { notice ->
                    item { Text(stringResource(notice), color = MaterialTheme.colorScheme.primary) }
                }
                state.error?.let { error ->
                    item {
                        Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = model::refresh, enabled = enabled) {
                            Text(stringResource(R.string.account_retry))
                        }
                    }
                }
            }

            if (transferTab) {
                val visible = transfers.filter { state.filter.includes(it, zone) }
                if (state.transfers != null && visible.isEmpty() && enabled) {
                    item { Text(stringResource(R.string.tx_no_transfers)) }
                }
                items(visible, key = { "transfer-${it.id}" }) { transfer ->
                    TransferRow(
                        transfer = transfer,
                        source = accounts[transfer.sourceId],
                        destination = accounts[transfer.destinationId],
                        wasReversed = transfer.id in reversed,
                        locale = locale,
                        enabled = enabled,
                        onReverse = { model.reverse(transfer) },
                    )
                }
            } else {
                val page = state.page
                if (page?.items?.isEmpty() == true && enabled) {
                    item { Text(stringResource(R.string.tx_empty)) }
                }
                items(page?.items.orEmpty(), key = { it.id.toString() }) { transaction ->
                    TransactionRow(
                        transaction = transaction,
                        account = accounts[transaction.accountId],
                        category = state.categories[transaction.categoryId],
                        locale = locale,
                        enabled = enabled,
                        onEdit = { model.edit(transaction) },
                        onDelete = { model.delete(transaction) },
                    )
                }
                if (page != null && page.totalPages > 1) {
                    item {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = { model.changeFilter(state.filter.copy(page = state.filter.page - 1)) },
                                enabled = enabled && state.filter.page > 0,
                            ) { Text(stringResource(R.string.tx_previous)) }
                            Text(stringResource(R.string.category_page, state.filter.page + 1, page.totalPages))
                            TextButton(
                                onClick = { model.changeFilter(state.filter.copy(page = state.filter.page + 1)) },
                                enabled = enabled && state.filter.page + 1 < page.totalPages,
                            ) { Text(stringResource(R.string.tx_next)) }
                        }
                    }
                }
            }
        }
    }

    state.dialog?.let { TransactionEditor(it, state, model) }
}

@Composable
private fun TransactionFilters(
    state: TransactionsState,
    locale: Locale,
    onChange: (TransactionFilter) -> Unit,
) {
    val filter = state.filter
    val enabled = !state.busy
    val current = YearMonth.now()
    val monthOptions = remember(current) { (0L..11L).map(current::minusMonths) }
    val months = monthOptions.map { it to monthLabel(it, locale) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TransactionPicker(
            title = stringResource(R.string.tx_period),
            selected = filter.month,
            options = listOf(null to stringResource(R.string.tx_all_time)) + months,
            enabled = enabled,
        ) { onChange(filter.copy(month = it, page = 0)) }
        TransactionPicker(
            title = stringResource(R.string.tx_account),
            selected = filter.accountId,
            options = listOf(null to stringResource(R.string.tx_all_accounts)) +
                state.accounts.map { it.id to accountLabel(it) },
            enabled = enabled,
        ) { onChange(filter.copy(accountId = it, page = 0)) }
        if (state.tab == TransactionsTab.Transactions) {
            TransactionPicker(
                title = stringResource(R.string.tx_type),
                selected = filter.type,
                options = listOf(null to stringResource(R.string.tx_all_types)) +
                    TransactionType.entries.map { it to transactionTypeLabel(it) },
                enabled = enabled,
            ) { onChange(filter.copy(type = it, categoryId = null, page = 0)) }
            TransactionPicker(
                title = stringResource(R.string.tx_category),
                selected = filter.categoryId,
                options = listOf(null to stringResource(R.string.tx_all_categories)) +
                    state.categories.values.filter { filter.type == null || it.type.name == filter.type.name }
                        .sortedBy { it.name.lowercase(locale) }.map { it.id to categoryLabel(it) },
                enabled = enabled,
            ) { onChange(filter.copy(categoryId = it, page = 0)) }
        }
    }
}

@Composable
private fun TransactionRow(
    transaction: Transaction,
    account: TransactionAccount?,
    category: CategoryOption?,
    locale: Locale,
    enabled: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val incoming = transaction.type == TransactionType.INCOME
    val transferPosting = transaction.transferId != null
    val type = if (transferPosting) {
        stringResource(if (incoming) R.string.tx_transfer_in else R.string.tx_transfer_out)
    } else {
        transactionTypeLabel(transaction.type)
    }
    val amount = if (incoming) transaction.amount else transaction.amount.negate()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(type, style = MaterialTheme.typography.labelLarge)
            Text(transactionMoney(amount, account?.currency, locale), style = MaterialTheme.typography.titleLarge)
            Text(account?.let { accountLabel(it) } ?: stringResource(R.string.tx_unknown_account))
            if (!transferPosting) {
                Text(category?.let { categoryLabel(it) } ?: stringResource(
                    if (transaction.categoryId == null) R.string.tx_uncategorized else R.string.tx_unknown_category,
                ))
            }
            Text(transactionDateTime(transaction.occurredAt, locale), style = MaterialTheme.typography.bodySmall)
            transaction.merchant?.let { Text(it) }
            transaction.note?.let { Text(it) }
            if (!transferPosting) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onEdit, enabled = enabled) { Text(stringResource(R.string.category_edit)) }
                    TextButton(onClick = onDelete, enabled = enabled) { Text(stringResource(R.string.account_delete)) }
                }
            }
        }
    }
}

@Composable
private fun TransferRow(
    transfer: Transfer,
    source: TransactionAccount?,
    destination: TransactionAccount?,
    wasReversed: Boolean,
    locale: Locale,
    enabled: Boolean,
    onReverse: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(
                    R.string.tx_transfer_route,
                    source?.name ?: stringResource(R.string.tx_unknown_account),
                    destination?.name ?: stringResource(R.string.tx_unknown_account),
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(transactionMoney(transfer.amount, transfer.currency, locale), style = MaterialTheme.typography.titleLarge)
            Text(transactionDateTime(transfer.occurredAt, locale), style = MaterialTheme.typography.bodySmall)
            transfer.note?.let { Text(it) }
            when {
                transfer.reversalOf != null -> Text(stringResource(R.string.tx_reversal))
                wasReversed -> Text(stringResource(R.string.tx_reversed))
                else -> TextButton(onClick = onReverse, enabled = enabled) { Text(stringResource(R.string.tx_reverse)) }
            }
        }
    }
}

@Composable
internal fun <T> TransactionPicker(
    title: String,
    selected: T,
    options: List<Pair<T, String>>,
    enabled: Boolean,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled && options.isNotEmpty()) {
            val value = options.firstOrNull { it.first == selected }?.second
            Text(if (value == null) title else stringResource(R.string.tx_labeled_value, title, value))
        }
        DropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            options.forEach { (value, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    expanded = false
                    onSelect(value)
                })
            }
        }
    }
}

@Composable
internal fun accountLabel(account: TransactionAccount): String =
    stringResource(
        if (account.closed) R.string.tx_closed_account else R.string.tx_named_account,
        account.name,
        account.currency,
    )

@Composable
internal fun categoryLabel(category: CategoryOption): String =
    if (category.archived) stringResource(R.string.category_archived_type, category.name) else category.name

@Composable
internal fun transactionTypeLabel(type: TransactionType): String =
    stringResource(if (type == TransactionType.INCOME) R.string.category_income else R.string.category_expense)

private fun monthLabel(month: YearMonth, locale: Locale): String =
    month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))

private fun transactionDateTime(value: OffsetDateTime, locale: Locale): String =
    value.atZoneSameInstant(ZoneId.systemDefault()).format(
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale),
    )

private fun transactionMoney(amount: BigDecimal, currency: String?, locale: Locale): String =
    (if (currency == null) NumberFormat.getNumberInstance(locale) else
        NumberFormat.getCurrencyInstance(locale).apply { this.currency = Currency.getInstance(currency) })
        .apply { maximumFractionDigits = 4 }
        .format(amount)

private fun List<TransactionAccount>.hasTransferPair(): Boolean =
    filterNot(TransactionAccount::closed).groupingBy(TransactionAccount::currency).eachCount().values.any { it > 1 }
