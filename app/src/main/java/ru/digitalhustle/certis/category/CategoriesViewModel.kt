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

internal data class CategoriesState(
    val query: CategoryQuery,
    val page: CategoryPage? = null,
    val busy: Boolean = false,
    val draft: CategoryDraft? = null,
    val archiveTarget: Category? = null,
    val error: Int? = null,
)

internal class CategoriesViewModel(
    private val api: CategoryApi,
    currency: String,
    private val onSessionExpired: () -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(CategoriesState(query = CategoryQuery(currency = currency)))
    val state = mutableState.asStateFlow()

    init {
        reload()
    }

    fun changeQuery(query: CategoryQuery) = runRequest {
        mutableState.update { it.copy(query = query, page = null) }
        loadPage()
    }

    fun reload() = runRequest { loadPage() }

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
            loadPage()
        }
    }

    fun archiveOrRestore() {
        val category = mutableState.value.archiveTarget ?: return
        runRequest {
            withContext(Dispatchers.IO) { api.setArchived(category) }
            mutableState.update { it.copy(archiveTarget = null, page = null) }
            loadPage()
        }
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
        mutableState.update { it.copy(busy = true, error = null) }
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
                    409 -> if (mutableState.value.archiveTarget?.archived == false) {
                        R.string.category_in_use
                    } else {
                        R.string.category_conflict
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
