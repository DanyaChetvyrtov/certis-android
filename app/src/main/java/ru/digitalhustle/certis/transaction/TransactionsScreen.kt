package ru.digitalhustle.certis.transaction

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.category.CategoryOption
import ru.digitalhustle.certis.ui.CertisTitle
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CertisTitle(R.string.transactions, Modifier.weight(1f))
                        TransactionActions(
                            enabled,
                            onCategories,
                            onPlanned,
                            onAccount = { model.addAccount(preferredCurrency) },
                            onRefresh = model::refresh,
                        )
                    }
                    val hasAccount = state.accounts.any { !it.closed }
                    val action = when {
                        !hasAccount -> R.string.tx_add_account
                        transferTab -> R.string.tx_add_transfer
                        else -> R.string.tx_add
                    }
                    Button(
                        onClick = {
                            when {
                                !hasAccount -> model.addAccount(preferredCurrency)
                                transferTab -> model.addTransfer()
                                else -> model.addTransaction()
                            }
                        },
                        enabled = enabled && (!hasAccount || !transferTab || state.accounts.hasTransferPair()),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Add, null, Modifier.padding(end = 4.dp).size(20.dp))
                        Text(stringResource(action))
                    }
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        TransactionsTab.entries.forEachIndexed { index, tab ->
                            SegmentedButton(
                                selected = state.tab == tab,
                                onClick = { model.selectTab(tab) },
                                enabled = enabled,
                                shape = SegmentedButtonDefaults.itemShape(
                                    index, TransactionsTab.entries.size, MaterialTheme.shapes.medium,
                                ),
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    activeBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                ),
                                icon = {},
                                label = { Text(stringResource(if (tab == TransactionsTab.Transactions) R.string.tx_activity else R.string.tx_transfers)) },
                            )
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
                activityGroups(visible, Transfer::occurredAt, zone, locale, { "transfer-${it.id}" }) { transfer ->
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
                activityGroups(page?.items.orEmpty(), Transaction::occurredAt, zone, locale, { it.id.toString() }) { transaction ->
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
private fun TransactionActions(
    enabled: Boolean,
    onCategories: () -> Unit,
    onPlanned: () -> Unit,
    onAccount: () -> Unit,
    onRefresh: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, enabled = enabled) {
            Icon(Icons.Outlined.MoreVert, stringResource(R.string.tx_actions))
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            listOf(
                R.string.categories to onCategories,
                R.string.planned_transactions to onPlanned,
                R.string.tx_add_account to onAccount,
                R.string.tx_refresh to onRefresh,
            ).forEach { (label, action) ->
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                    expanded = false
                    action()
                })
            }
        }
    }
}

private fun <T> LazyListScope.activityGroups(
    activity: List<T>,
    timestamp: (T) -> OffsetDateTime,
    zone: ZoneId,
    locale: Locale,
    key: (T) -> String,
    row: @Composable (T) -> Unit,
) {
    val dateFormatter = DateTimeFormatter.ofPattern("d MMMM", locale)
    activity.groupBy { timestamp(it).atZoneSameInstant(zone).toLocalDate() }.forEach { (date, entries) ->
        item(key = "day-$date") {
            val label = if (date.year == LocalDate.now(zone).year) date.format(dateFormatter)
                else date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp).semantics { heading() },
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        itemsIndexed(entries, key = { _, entry -> key(entry) }) { index, entry ->
            val top = if (index == 0) 20.dp else 0.dp
            val bottom = if (index == entries.lastIndex) 20.dp else 0.dp
            Surface(
                shape = RoundedCornerShape(
                    topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom,
                ),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    if (index > 0) HorizontalDivider(
                        Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    row(entry)
                }
            }
        }
    }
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
            compact = true,
        ) { onChange(filter.copy(month = it, page = 0)) }
        TransactionPicker(
            title = stringResource(R.string.tx_account),
            selected = filter.accountId,
            options = listOf(null to stringResource(R.string.tx_all_accounts)) +
                state.accounts.map { it.id to accountLabel(it) },
            enabled = enabled,
            compact = true,
        ) { onChange(filter.copy(accountId = it, page = 0)) }
        if (state.tab == TransactionsTab.Transactions) {
            TransactionPicker(
                title = stringResource(R.string.tx_type),
                selected = filter.type,
                options = listOf(null to stringResource(R.string.tx_all_types)) +
                    TransactionType.entries.map { it to transactionTypeLabel(it) },
                enabled = enabled,
                compact = true,
            ) { onChange(filter.copy(type = it, categoryId = null, page = 0)) }
            TransactionPicker(
                title = stringResource(R.string.tx_category),
                selected = filter.categoryId,
                options = listOf(null to stringResource(R.string.tx_all_categories)) +
                    state.categories.values.filter { filter.type == null || it.type.name == filter.type.name }
                        .sortedBy { it.name.lowercase(locale) }.map { it.id to categoryLabel(it) },
                enabled = enabled,
                compact = true,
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
    val categoryName = category?.let { categoryLabel(it) } ?: stringResource(
        if (transaction.categoryId == null) R.string.tx_uncategorized else R.string.tx_unknown_category,
    )
    val accountName = account?.name ?: stringResource(R.string.tx_unknown_account)
    val title = if (transferPosting) stringResource(R.string.tx_transfer) else transaction.merchant ?: category?.name ?: type
    val amount = transactionMoney(if (incoming) transaction.amount else transaction.amount.negate(), account?.currency, locale)
        .let { if (incoming) "+$it" else it }
    val icon = if (transferPosting) painterResource(R.drawable.nav_transfers) else categoryPainter(category?.icon)
    val colors = MaterialTheme.colorScheme
    val badge = when {
        transferPosting -> colors.secondaryContainer to colors.onSecondaryContainer
        incoming || category?.icon in listOf("utensils", "shopping-cart", "home") ->
            colors.primaryContainer to colors.onPrimaryContainer
        else -> colors.errorContainer to colors.onErrorContainer
    }
    var details by rememberSaveable { mutableStateOf(false) }
    ActivityRow(
        title = title,
        subtitle = if (!transferPosting && categoryName == title) accountName else
            stringResource(R.string.tx_labeled_value, accountName, if (transferPosting) type else categoryName),
        amount = amount,
        amountColor = if (incoming) colors.primary else colors.error,
        icon = icon,
        badge = badge,
        enabled = enabled,
        onClick = { details = true },
    )
    if (details) {
        AlertDialog(
            onDismissRequest = { details = false },
            title = { Text(title) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(amount, style = MaterialTheme.typography.titleLarge)
                    Text(type)
                    Text(account?.let { accountLabel(it) } ?: accountName)
                    if (!transferPosting) Text(categoryName)
                    Text(transactionDateTime(transaction.occurredAt, locale))
                    transaction.note?.let { Text(it) }
                }
            },
            confirmButton = {
                if (transferPosting) {
                    TextButton(onClick = { details = false }) { Text(stringResource(R.string.tx_close_details)) }
                } else {
                    TextButton(onClick = { details = false; onEdit() }, enabled = enabled) {
                        Text(stringResource(R.string.category_edit))
                    }
                }
            },
            dismissButton = if (transferPosting) null else ({
                TextButton(onClick = { details = false; onDelete() }, enabled = enabled) {
                    Text(stringResource(R.string.account_delete), color = MaterialTheme.colorScheme.error)
                }
            }),
        )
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
    val title = stringResource(
        R.string.tx_transfer_route,
        source?.name ?: stringResource(R.string.tx_unknown_account),
        destination?.name ?: stringResource(R.string.tx_unknown_account),
    )
    val subtitle = stringResource(when {
        transfer.reversalOf != null -> R.string.tx_reversal
        wasReversed -> R.string.tx_reversed
        else -> R.string.tx_transfer
    })
    val amount = transactionMoney(transfer.amount, transfer.currency, locale)
    val colors = MaterialTheme.colorScheme
    var details by rememberSaveable { mutableStateOf(false) }
    ActivityRow(
        title, subtitle, amount, colors.onSurface, painterResource(R.drawable.nav_transfers),
        colors.secondaryContainer to colors.onSecondaryContainer, enabled,
    ) { details = true }
    if (details) {
        AlertDialog(
            onDismissRequest = { details = false },
            title = { Text(title) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(amount, style = MaterialTheme.typography.titleLarge)
                    Text(subtitle)
                    Text(transactionDateTime(transfer.occurredAt, locale))
                    transfer.note?.let { Text(it) }
                }
            },
            confirmButton = {
                TextButton(onClick = { details = false }) { Text(stringResource(R.string.tx_close_details)) }
            },
            dismissButton = if (transfer.reversalOf != null || wasReversed) null else ({
                TextButton(onClick = { details = false; onReverse() }, enabled = enabled) {
                    Text(stringResource(R.string.tx_reverse))
                }
            }),
        )
    }
}

@Composable
private fun ActivityRow(
    title: String,
    subtitle: String,
    amount: String,
    amountColor: Color,
    icon: Painter,
    badge: Pair<Color, Color>,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, enabled = enabled, color = Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(shape = CircleShape, color = badge.first, contentColor = badge.second) {
                Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(21.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(amount, color = amountColor, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(0.65f, fill = false),
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

@Composable
private fun categoryPainter(icon: String?): Painter = rememberVectorPainter(when (icon) {
    "utensils", "shopping-cart" -> Icons.Outlined.ShoppingCart
    "transport" -> Icons.Outlined.LocationOn
    "home" -> Icons.Outlined.Home
    "heart" -> Icons.Outlined.FavoriteBorder
    "briefcase" -> Icons.Outlined.AccountBox
    "gift" -> Icons.Outlined.Star
    "repeat" -> Icons.Outlined.Refresh
    else -> Icons.AutoMirrored.Outlined.List
})

@Composable
internal fun <T> TransactionPicker(
    title: String,
    selected: T,
    options: List<Pair<T, String>>,
    enabled: Boolean,
    compact: Boolean = false,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled && options.isNotEmpty(),
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            contentPadding = if (compact) PaddingValues(horizontal = 11.dp) else PaddingValues(horizontal = 16.dp),
        ) {
            val value = options.firstOrNull { it.first == selected }?.second
            val label = when {
                value == null -> title
                compact -> value
                else -> stringResource(R.string.tx_labeled_value, title, value)
            }
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(16.dp))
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
