package ru.digitalhustle.certis.analytics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.digitalhustle.certis.network.SessionExpired
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal sealed interface AnalyticsPanel<out T> {
    data object Loading : AnalyticsPanel<Nothing>
    data object Failed : AnalyticsPanel<Nothing>
    data class Data<T>(val value: T) : AnalyticsPanel<T>
}

internal data class AnalyticsFilters(
    val currency: String,
    val month: YearMonth = YearMonth.now(),
    val range: CashRange = CashRange.MONTH,
    val compare: Boolean = false,
)

internal data class AnalyticsState(
    val filters: AnalyticsFilters,
    val cashFlow: AnalyticsPanel<CashFlow> = AnalyticsPanel.Loading,
    val previous: AnalyticsPanel<CashFlow>? = null,
    val trend: AnalyticsPanel<List<SpendingSeries>> = AnalyticsPanel.Loading,
    val spending: AnalyticsPanel<SpendingBreakdown> = AnalyticsPanel.Loading,
    val busy: Boolean = false,
)

internal class AnalyticsViewModel(
    private val api: AnalyticsApi,
    currency: String,
    private val onSessionExpired: () -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AnalyticsState(AnalyticsFilters(currency)))
    val state = mutableState.asStateFlow()

    fun refresh() = load(mutableState.value.filters, cash = true, categories = true)

    fun changeFilters(filters: AnalyticsFilters) {
        val old = mutableState.value.filters
        if (filters == old) return
        val categoryFiltersChanged = filters.currency != old.currency || filters.month != old.month
        load(
            filters,
            cash = categoryFiltersChanged || filters.range != old.range,
            categories = categoryFiltersChanged,
        )
    }

    private fun load(filters: AnalyticsFilters, cash: Boolean, categories: Boolean) {
        if (mutableState.value.busy) return
        val loadPrevious = filters.compare
        mutableState.update {
            it.copy(
                filters = filters,
                busy = true,
                cashFlow = if (cash) AnalyticsPanel.Loading else it.cashFlow,
                previous = if (loadPrevious) AnalyticsPanel.Loading else null,
                trend = if (categories) AnalyticsPanel.Loading else it.trend,
                spending = if (categories) AnalyticsPanel.Loading else it.spending,
            )
        }
        viewModelScope.launch {
            try {
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val anchor = if (filters.month == YearMonth.from(today)) today else filters.month.atEndOfMonth()
                if (cash) {
                    val result = fetch { api.cashFlow(filters.range, filters.currency, anchor, zone) }
                    mutableState.update { it.copy(cashFlow = result) }
                }
                if (loadPrevious) {
                    val previousAnchor = filters.range.previous(anchor)
                    val result = fetch { api.cashFlow(filters.range, filters.currency, previousAnchor, zone) }
                    mutableState.update { it.copy(previous = result) }
                }
                if (categories) {
                    val trend = fetch { api.trend(filters.month, filters.currency) }
                    mutableState.update { it.copy(trend = trend) }
                    val spending = fetch { api.spending(filters.month, filters.currency) }
                    mutableState.update { it.copy(spending = spending) }
                }
            } catch (_: SessionExpired) {
                onSessionExpired()
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun <T> fetch(action: () -> T): AnalyticsPanel<T> = try {
        AnalyticsPanel.Data(withContext(Dispatchers.IO) { action() })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (expired: SessionExpired) {
        throw expired
    } catch (_: Exception) {
        AnalyticsPanel.Failed
    }
}
