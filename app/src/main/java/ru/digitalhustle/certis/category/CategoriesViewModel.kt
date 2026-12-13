package ru.digitalhustle.certis.category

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
import ru.digitalhustle.certis.transaction.MAX_CATEGORY_ASSIGNMENTS
import ru.digitalhustle.certis.transaction.TransactionApi
import ru.digitalhustle.certis.transaction.UncategorizedPage
import java.util.UUID

internal data class CategoriesState(
    val query: CategoryQuery,
    val page: CategoryPage? = null,
    val analyticsType: CategoryType = CategoryType.EXPENSE,
    val analytics: CategoryAnalytics? = null,
    val analyticsError: Boolean = false,
    val review: CategoryAssignmentState? = null,
    val assignedCount: Int? = null,
    val busy: Boolean = false,
    val draft: CategoryDraft? = null,
    val archiveTarget: Category? = null,
    val error: Int? = null,
)

internal data class CategoryAssignmentState(
    val pageIndex: Int = 0,
    val page: UncategorizedPage? = null,
    val options: List<CategoryOption>? = null,
    val pending: Map<UUID, UUID> = emptyMap(),
)

internal class CategoriesViewModel(
    private val api: CategoryApi,
    private val transactions: TransactionApi,
    currency: String,
    private val onSessionExpired: () -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(CategoriesState(query = CategoryQuery(currency = currency)))
    val state = mutableState.asStateFlow()

    init {
        reload()
    }

    fun changeQuery(query: CategoryQuery) = runRequest {
        val previous = mutableState.value.query
        mutableState.update { it.copy(query = query, page = null, assignedCount = null) }
        if (previous.month != query.month || previous.currency != query.currency) loadAnalytics()
        loadPage()
    }

    fun reload() = runRequest {
        loadAnalytics()
        loadPage()
    }

    fun reloadAnalytics() = runRequest { loadAnalytics() }

    fun selectAnalyticsType(type: CategoryType) {
        if (type == mutableState.value.analyticsType) return
        runRequest {
            mutableState.update { it.copy(analyticsType = type, assignedCount = null) }
            loadAnalytics()
        }
    }

    fun reviewUncategorized() = runRequest {
        mutableState.update { it.copy(review = CategoryAssignmentState(), assignedCount = null) }
        loadReview(reloadOptions = true)
    }

    fun dismissReview() {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(review = null, error = null) }
    }

    fun reloadReview() = runRequest { loadReview(reloadOptions = true) }

    fun changeReviewPage(page: Int) = runRequest {
        updateReview { it.copy(pageIndex = page, page = null) }
        loadReview(reloadOptions = false)
    }

    fun selectAssignment(transaction: UUID, category: UUID?) {
        val state = mutableState.value
        val review = state.review ?: return
        if (state.busy || review.page?.items.orEmpty().none { it.id == transaction }) return
        if (category != null && review.options.orEmpty().none { it.id == category }) return
        val pending = if (category == null) review.pending - transaction else review.pending + (transaction to category)
        if (pending.size > MAX_CATEGORY_ASSIGNMENTS) {
            mutableState.update { it.copy(error = R.string.category_assign_limit) }
            return
        }
        mutableState.update { it.copy(review = review.copy(pending = pending), error = null) }
    }

    fun clearAssignments() {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(review = it.review?.copy(pending = emptyMap()), error = null) }
    }

    fun assignCategories() {
        val pending = mutableState.value.review?.pending.orEmpty()
        if (pending.isEmpty()) return
        runRequest {
            withContext(Dispatchers.IO) { transactions.assignCategories(pending) }
            mutableState.update { it.copy(review = null, page = null, assignedCount = pending.size) }
            loadAnalytics()
            loadPage()
        }
    }

    fun edit(category: Category? = null) {
        if (mutableState.value.busy || category?.archived == true) return
        val draft = if (category == null) CategoryDraft() else CategoryDraft(
            category.id, category.name, category.type, category.icon, category.color,
        )
        mutableState.update { it.copy(draft = draft, error = null) }
    }

    fun updateDraft(draft: CategoryDraft) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(draft = draft, error = null) }
    }

    fun confirmArchive(category: Category) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(archiveTarget = category, error = null) }
    }

    fun dismissDialog() {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(draft = null, archiveTarget = null, error = null) }
    }

    fun save() {
        val draft = mutableState.value.draft ?: return
        val name = draft.name.trim()
        if (name.length !in 1..150) {
            mutableState.update { it.copy(error = R.string.category_name_invalid) }
            return
        }
        runRequest {
            withContext(Dispatchers.IO) { api.save(draft.copy(name = name)) }
            mutableState.update { it.copy(draft = null, page = null, query = it.query.copy(page = 0)) }
            loadAnalytics()
            loadPage()
        }
    }

    fun archiveOrRestore() {
        val category = mutableState.value.archiveTarget ?: return
        runRequest {
            withContext(Dispatchers.IO) { api.setArchived(category) }
            mutableState.update { it.copy(archiveTarget = null, page = null) }
            loadAnalytics()
            loadPage()
        }
    }

    private suspend fun loadAnalytics() {
        val state = mutableState.value
        mutableState.update { it.copy(analytics = null, analyticsError = false) }
        try {
            val result = withContext(Dispatchers.IO) { api.analytics(state.query, state.analyticsType) }
            mutableState.update { it.copy(analytics = result) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (expired: SessionExpired) {
            throw expired
        } catch (_: Exception) {
            mutableState.update { it.copy(analyticsError = true) }
        }
    }

    private suspend fun loadReview(reloadOptions: Boolean) {
        val state = mutableState.value
        val review = state.review ?: return
        if (reloadOptions || review.options == null) {
            val options = withContext(Dispatchers.IO) { api.options(state.analyticsType) }
            val valid = options.mapTo(mutableSetOf(), CategoryOption::id)
            updateReview { it.copy(options = options, pending = it.pending.filterValues(valid::contains)) }
        }

        suspend fun fetchPage(index: Int) = withContext(Dispatchers.IO) {
            transactions.uncategorized(state.query.month, state.query.currency, state.analyticsType, index)
        }

        val page = fetchPage(review.pageIndex)
        val index = review.pageIndex.coerceAtMost((page.totalPages - 1).coerceAtLeast(0))
        val current = if (index == review.pageIndex) page else fetchPage(index)
        updateReview { it.copy(page = current, pageIndex = index) }
    }

    private fun updateReview(update: (CategoryAssignmentState) -> CategoryAssignmentState) {
        mutableState.update { state -> state.copy(review = state.review?.let(update)) }
    }

    private suspend fun loadPage() {
        val query = mutableState.value.query
        val page = withContext(Dispatchers.IO) { api.list(query) }
        val lastPage = (page.totalPages - 1).coerceAtLeast(0)
        if (query.page > lastPage) {
            val correctedQuery = query.copy(page = lastPage)
            val correctedPage = withContext(Dispatchers.IO) { api.list(correctedQuery) }
            mutableState.update { it.copy(query = correctedQuery, page = correctedPage) }
        } else {
            mutableState.update { it.copy(page = page) }
        }
    }

    private fun runRequest(action: suspend () -> Unit) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null, assignedCount = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SessionExpired) {
                onSessionExpired()
            } catch (failure: HttpFailure) {
                val error = when (failure.status) {
                    400, 422 -> R.string.account_invalid_request
                    404 -> R.string.category_missing
                    409 -> when {
                        mutableState.value.review != null -> R.string.category_assign_conflict
                        mutableState.value.archiveTarget?.archived == false -> R.string.category_in_use
                        else -> R.string.category_conflict
                    }
                    429 -> R.string.account_rate_limit
                    else -> R.string.account_request_error
                }
                mutableState.update { it.copy(error = error) }
            } catch (_: Exception) {
                mutableState.update { it.copy(error = R.string.account_request_error) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }
}
