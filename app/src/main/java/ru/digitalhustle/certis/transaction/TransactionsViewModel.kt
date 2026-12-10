package ru.digitalhustle.certis.transaction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.category.CategoryApi
import ru.digitalhustle.certis.category.CategoryOption
import ru.digitalhustle.certis.category.CategoryType
import ru.digitalhustle.certis.network.HttpFailure
import ru.digitalhustle.certis.network.SessionExpired
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.UUID

internal data class TransactionsState(
    val tab: TransactionsTab = TransactionsTab.Transactions,
    val filter: TransactionFilter = TransactionFilter(),
    val accounts: List<TransactionAccount> = emptyList(),
    val categories: Map<UUID, CategoryOption> = emptyMap(),
    val page: TransactionPage? = null,
    val transfers: List<Transfer>? = null,
    val busy: Boolean = false,
    val dialog: TransactionDialog? = null,
    val error: Int? = null,
    val notice: Int? = null,
)

internal class TransactionsViewModel(
    private val api: TransactionApi,
    private val categoryApi: CategoryApi,
    private val onSessionExpired: () -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(TransactionsState())
    val state = mutableState.asStateFlow()

    fun refresh() = runRequest {
        loadDirectory()
        loadActivity()
    }

    fun selectTab(tab: TransactionsTab) {
        if (mutableState.value.tab == tab) return
        runRequest {
            mutableState.update { it.copy(tab = tab) }
            loadActivity()
        }
    }

    fun changeFilter(filter: TransactionFilter) = runRequest {
        mutableState.update { it.copy(filter = filter, page = null) }
        if (mutableState.value.tab == TransactionsTab.Transactions) loadActivity()
    }

    fun addTransaction() {
        val accounts = mutableState.value.accounts.filterNot(TransactionAccount::closed)
        if (accounts.isEmpty()) return
        val filter = mutableState.value.filter
        val accountId = accounts.firstOrNull { it.id == filter.accountId }?.id ?: accounts.first().id
        showDialog(TransactionDialog.Edit(accountId = accountId, type = filter.type ?: TransactionType.EXPENSE))
    }

    fun edit(transaction: Transaction) {
        if (transaction.transferId == null) showDialog(TransactionDialog.Edit(transaction))
    }

    fun delete(transaction: Transaction) {
        if (transaction.transferId == null) showDialog(TransactionDialog.Delete(transaction))
    }

    fun addAccount(currency: String) = showDialog(TransactionDialog.Account(currency))

    fun addTransfer() {
        val accounts = mutableState.value.accounts.filterNot(TransactionAccount::closed)
        val account = accounts.groupBy(TransactionAccount::currency).values.firstOrNull { it.size > 1 }
            ?.first() ?: return
        showDialog(TransactionDialog.Move(sourceId = account.id))
    }

    fun reverse(transfer: Transfer) {
        if (transfer.reversalOf == null && mutableState.value.transfers.orEmpty().none { it.reversalOf == transfer.id }) {
            showDialog(TransactionDialog.Reverse(transfer))
        }
    }

    fun updateDialog(dialog: TransactionDialog) {
        if (!mutableState.value.busy) mutableState.update { it.copy(dialog = dialog, error = null) }
    }

    fun dismissDialog() {
        if (!mutableState.value.busy) mutableState.update { it.copy(dialog = null, error = null) }
    }

    fun submit() {
        when (val dialog = mutableState.value.dialog) {
            is TransactionDialog.Edit -> saveTransaction(dialog)
            is TransactionDialog.Move -> saveTransfer(dialog)
            is TransactionDialog.Account -> saveAccount(dialog)
            is TransactionDialog.Delete -> mutate(R.string.tx_deleted) { api.delete(dialog.transaction.id) }
            is TransactionDialog.Reverse -> mutate(R.string.tx_reversed) {
                val now = OffsetDateTime.now()
                val original = dialog.transfer.occurredAt
                api.reverseTransfer(dialog.transfer.id, if (original.isAfter(now)) original else now)
            }
            null -> Unit
        }
    }

    private fun saveTransaction(draft: TransactionDialog.Edit) {
        val amount = parseAmount(draft.amount) ?: return setError(R.string.tx_invalid_amount)
        if (draft.accountId == null || draft.merchant.trim().length > 255) {
            return setError(R.string.account_invalid_request)
        }
        mutate(R.string.tx_saved) { api.save(draft, amount) }
    }

    private fun saveTransfer(draft: TransactionDialog.Move) {
        val amount = parseAmount(draft.amount) ?: return setError(R.string.tx_invalid_amount)
        val accounts = mutableState.value.accounts
        val source = accounts.firstOrNull { it.id == draft.sourceId && !it.closed }
        val destination = accounts.firstOrNull { it.id == draft.destinationId && !it.closed }
        if (source == null || destination == null || source.id == destination.id ||
            source.currency != destination.currency
        ) {
            return setError(R.string.tx_transfer_accounts)
        }
        mutate(R.string.tx_transfer_saved) { api.createTransfer(draft, amount) }
    }

    private fun saveAccount(draft: TransactionDialog.Account) {
        val balance = parseAmount(draft.balance, positive = false) ?: return setError(R.string.tx_invalid_balance)
        if (draft.name.trim().length !in 1..100) return setError(R.string.tx_invalid_account_name)
        runRequest {
            val account = withContext(Dispatchers.IO) { api.createAccount(draft, balance) }
            mutableState.update {
                it.copy(accounts = listOf(account) + it.accounts, dialog = null, notice = R.string.tx_account_saved)
            }
        }
    }

    private fun showDialog(dialog: TransactionDialog) {
        if (!mutableState.value.busy) mutableState.update {
            it.copy(dialog = dialog, error = null, notice = null)
        }
    }

    private fun mutate(notice: Int, action: () -> Unit) = runRequest {
        withContext(Dispatchers.IO) { action() }
        mutableState.update { it.copy(dialog = null, page = null, transfers = null, notice = notice) }
        loadActivity()
    }

    private suspend fun loadDirectory() {
        val (accounts, categories) = withContext(Dispatchers.IO) {
            api.accounts() to CategoryType.entries.flatMap(categoryApi::options).associateBy { it.id }
        }
        mutableState.update { it.copy(accounts = accounts, categories = categories) }
    }

    private suspend fun loadActivity() {
        val snapshot = mutableState.value
        if (snapshot.tab == TransactionsTab.Transfers) {
            val transfers = withContext(Dispatchers.IO) { api.transfers() }
            mutableState.update { it.copy(transfers = transfers) }
            return
        }
        val zone = ZoneId.systemDefault()
        val filter = snapshot.filter
        var page = withContext(Dispatchers.IO) { api.transactions(filter, zone) }
        val pageIndex = filter.page.coerceAtMost((page.totalPages - 1).coerceAtLeast(0))
        if (pageIndex != filter.page) {
            page = withContext(Dispatchers.IO) { api.transactions(filter.copy(page = pageIndex), zone) }
        }
        val known = snapshot.categories
        val archived = withContext(Dispatchers.IO) {
            page.items.mapNotNull { it.categoryId }.distinct()
                .filterNot(known::containsKey)
                .mapNotNull(categoryApi::option)
                .associateBy { it.id }
        }
        mutableState.update {
            it.copy(filter = filter.copy(page = pageIndex), page = page, categories = it.categories + archived)
        }
    }

    private fun runRequest(action: suspend () -> Unit) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SessionExpired) {
                onSessionExpired()
            } catch (failure: HttpFailure) {
                setError(when (failure.status) {
                    400, 422 -> R.string.account_invalid_request
                    404 -> R.string.tx_missing
                    409 -> R.string.tx_conflict
                    429 -> R.string.account_rate_limit
                    else -> R.string.account_request_error
                })
            } catch (_: Exception) {
                setError(R.string.account_request_error)
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private fun setError(error: Int) = mutableState.update { it.copy(error = error) }
}
