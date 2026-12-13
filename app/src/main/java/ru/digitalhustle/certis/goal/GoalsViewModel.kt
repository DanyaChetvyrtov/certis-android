package ru.digitalhustle.certis.goal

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
import ru.digitalhustle.certis.network.HttpFailure
import ru.digitalhustle.certis.network.SessionExpired
import ru.digitalhustle.certis.transaction.TransactionAccount
import ru.digitalhustle.certis.transaction.TransactionApi
import ru.digitalhustle.certis.transaction.parseAmount
import java.time.YearMonth
import java.util.UUID

internal data class GoalsState(
    val query: GoalsQuery,
    val page: GoalPage<Goal>? = null,
    val pageIndex: Int = 0,
    val overview: GoalOverview? = null,
    val overviewError: Boolean = false,
    val listError: Boolean = false,
    val accounts: List<TransactionAccount>? = null,
    val details: GoalDetails? = null,
    val editor: GoalEditor? = null,
    val payment: GoalPaymentDraft? = null,
    val confirmation: GoalConfirmation? = null,
    val busy: Boolean = false,
    val error: Int? = null,
) {
    fun eligibleAccounts(currency: String): List<TransactionAccount> =
        accounts.orEmpty().filter { it.currency == currency && !it.closed }
}

internal data class GoalEditor(val draft: GoalDraft, val preview: GoalPlanPreview? = null)

internal data class GoalDetails(
    val id: UUID,
    val goal: Goal? = null,
    val history: List<GoalContribution> = emptyList(),
    val historyPage: Int = -1,
    val historyTotalPages: Int = 0,
    val historyError: Boolean = false,
) {
    val refundedIds get() = history.mapNotNull(GoalContribution::reversalOf).toSet()
}

internal data class GoalPaymentDraft(
    val goal: Goal,
    val accountId: UUID? = null,
    val amount: String = "",
    val note: String = "",
    val attempt: GoalPaymentAttempt? = null,
)

internal data class GoalPaymentAttempt(val payment: GoalPayment, val key: UUID = UUID.randomUUID())

internal sealed interface GoalConfirmation {
    data class Cancel(val goal: Goal) : GoalConfirmation
    data class Refund(val goal: Goal, val contribution: GoalContribution) : GoalConfirmation
}

internal class GoalsViewModel(
    private val api: GoalApi,
    private val transactions: TransactionApi,
    currency: String,
    private val onSessionExpired: () -> Unit,
) : ViewModel() {
    private val mutable = MutableStateFlow(GoalsState(GoalsQuery(currency)))
    val state = mutable.asStateFlow()

    init {
        reload()
    }

    fun reload() = request {
        loadPage(mutable.value.pageIndex)
        loadOverview()
    }

    fun changeQuery(query: GoalsQuery) {
        if (query == mutable.value.query) return
        request {
            val changedCurrency = query.currency != mutable.value.query.currency
            mutable.update {
                it.copy(
                    query = query,
                    page = null,
                    pageIndex = 0,
                    overview = if (changedCurrency) null else it.overview,
                    overviewError = if (changedCurrency) false else it.overviewError,
                )
            }
            loadPage(0)
            if (changedCurrency) loadOverview()
        }
    }

    fun changePage(page: Int) = request { loadPage(page) }

    fun open(goal: Goal) = request {
        mutable.update { it.copy(details = GoalDetails(goal.id, goal)) }
        loadDetails()
        if (mutable.value.accounts == null) loadAccounts()
    }

    fun reloadDetails() = request {
        loadDetails()
        if (mutable.value.accounts == null) loadAccounts()
    }

    fun loadMoreHistory() = request { loadHistory() }

    fun edit(goal: Goal? = null) {
        if (mutable.value.busy || goal?.canEdit == false) return
        val draft = GoalDraft(goal?.currency ?: mutable.value.query.currency, goal)
        mutable.update { it.copy(editor = GoalEditor(draft), error = null) }
        if (goal == null) reloadAccounts()
    }

    fun changeDraft(draft: GoalDraft) {
        if (mutable.value.busy) return
        val editor = mutable.value.editor ?: return
        val preview = editor.preview?.takeIf { editor.draft.previewInput() == draft.previewInput() }
        mutable.update { it.copy(editor = GoalEditor(draft, preview), error = null) }
    }

    fun preview() {
        val input = mutable.value.editor?.draft?.previewInput() ?: return
        request {
            val preview = api.preview(input)
            mutable.update { it.copy(editor = it.editor?.copy(preview = preview)) }
        }
    }

    fun reloadAccounts() = request { loadAccounts() }

    fun save() {
        val draft = mutable.value.editor?.draft ?: return
        val plan = draft.plan() ?: return
        val initial = draft.initialAmount() ?: return
        if (draft.name.isBlank() || draft.name.length > 100 ||
            (draft.original == null && initial >= plan.target)
        ) return
        val payment = if (initial.signum() > 0) {
            val account = mutable.value.eligibleAccounts(draft.currency).find { it.id == draft.accountId } ?: return
            GoalPayment(account.id, initial)
        } else null
        request(R.string.goal_save_error) {
            val saved = api.save(draft, plan, payment)
            mutable.update { it.copy(editor = null) }
            if (draft.original == null) {
                mutable.update { it.copy(query = it.query.copy(currency = saved.currency, status = saved.status)) }
            }
            refreshAfterChange(saved)
        }
    }

    fun startPayment(goal: Goal) {
        if (mutable.value.busy || !goal.canContribute) return
        mutable.update { it.copy(payment = GoalPaymentDraft(goal), error = null) }
        reloadAccounts()
    }

    fun changePayment(draft: GoalPaymentDraft) {
        if (mutable.value.busy) return
        mutable.update { it.copy(payment = draft, error = null) }
    }

    fun contribute() {
        val draft = mutable.value.payment ?: return
        val amount = parseAmount(draft.amount)?.stripTrailingZeros() ?: return
        if (amount > draft.goal.remaining) return
        val account = mutable.value.eligibleAccounts(draft.goal.currency).find { it.id == draft.accountId } ?: return
        val payment = GoalPayment(account.id, amount, draft.note.trim())
        val attempt = draft.attempt?.takeIf { it.payment == payment } ?: GoalPaymentAttempt(payment)
        request(R.string.goal_payment_error) {
            mutable.update { it.copy(payment = draft.copy(attempt = attempt)) }
            api.contribute(draft.goal.id, payment, attempt.key)
            mutable.update { it.copy(payment = null) }
            refreshAfterChange()
        }
    }

    fun toggleStatus(goal: Goal) {
        if (!goal.canEdit) return
        request {
            val status = if (goal.status == GoalStatus.PAUSED) GoalStatus.ACTIVE else GoalStatus.PAUSED
            refreshAfterChange(api.setStatus(goal.id, status))
        }
    }

    fun confirm(confirmation: GoalConfirmation) {
        if (mutable.value.busy) return
        mutable.update { it.copy(confirmation = confirmation, error = null) }
    }

    fun applyConfirmation() {
        val confirmation = mutable.value.confirmation ?: return
        request {
            when (confirmation) {
                is GoalConfirmation.Cancel -> {
                    api.cancel(confirmation.goal.id)
                    mutable.update { it.copy(details = null) }
                }
                is GoalConfirmation.Refund -> api.refund(confirmation.goal.id, confirmation.contribution.id)
            }
            mutable.update { it.copy(confirmation = null) }
            refreshAfterChange()
        }
    }

    fun dismissDialog() {
        if (mutable.value.busy) return
        mutable.update {
            when {
                it.confirmation != null -> it.copy(confirmation = null, error = null)
                it.payment != null -> it.copy(payment = null, error = null)
                it.editor != null -> it.copy(editor = null, error = null)
                else -> it.copy(details = null, error = null)
            }
        }
    }

    private fun loadPage(index: Int) {
        val page = read { api.goals(mutable.value.query, index) }
        if (page != null && index > 0 && index >= page.totalPages) {
            loadPage(0)
            return
        }
        mutable.update {
            if (page == null) it.copy(listError = true)
            else it.copy(page = page, pageIndex = index, listError = false)
        }
    }

    private fun loadOverview() {
        val overview = read { api.overview(mutable.value.query.currency, YearMonth.now()) }
        mutable.update { it.copy(overview = overview, overviewError = overview == null) }
    }

    private fun loadDetails(updated: Goal? = null) {
        val details = mutable.value.details ?: return
        val goal = updated ?: read { api.goal(details.id) }
        mutable.update { it.copy(details = GoalDetails(details.id, goal)) }
        loadHistory()
    }

    private fun loadHistory() {
        val details = mutable.value.details ?: return
        val index = details.historyPage + 1
        val page = read { api.contributions(details.id, index) }
        mutable.update {
            it.copy(details = if (page == null) details.copy(historyError = true) else details.copy(
                history = (details.history + page.items).distinctBy(GoalContribution::id),
                historyPage = index,
                historyTotalPages = page.totalPages,
                historyError = false,
            ))
        }
    }

    private fun loadAccounts() {
        val accounts = read { transactions.accounts() }
        mutable.update { it.copy(accounts = accounts) }
    }

    private fun refreshAfterChange(goal: Goal? = null) {
        mutable.update { it.copy(page = null, pageIndex = 0, overview = null) }
        loadDetails(goal)
        loadPage(0)
        loadOverview()
    }

    private fun <T> read(action: () -> T): T? = try {
        action()
    } catch (failure: SessionExpired) {
        throw failure
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        null
    }

    private fun request(error: Int = R.string.goal_action_error, action: () -> Unit) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: SessionExpired) {
                onSessionExpired()
            } catch (failure: HttpFailure) {
                val message = if (failure.status in setOf(400, 409, 422)) R.string.goal_rejected else error
                mutable.update { it.copy(error = message) }
            } catch (_: Exception) {
                mutable.update { it.copy(error = error) }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }
}
