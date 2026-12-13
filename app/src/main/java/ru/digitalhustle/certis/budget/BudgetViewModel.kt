package ru.digitalhustle.certis.budget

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
import ru.digitalhustle.certis.category.CategoryMonth
import ru.digitalhustle.certis.category.CategoryQuery
import ru.digitalhustle.certis.category.CategoryType
import ru.digitalhustle.certis.network.HttpFailure
import ru.digitalhustle.certis.network.SessionExpired
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

internal data class BudgetState(
    val period: BudgetPeriod,
    val loaded: Boolean = false,
    val plan: BudgetPlan? = null,
    val step: BudgetStep = BudgetStep.FORECAST,
    val forecast: ForecastDraft? = null,
    val constraints: ConstraintsDraft? = null,
    val optimizationConstraints: BudgetConstraints? = null,
    val run: BudgetRun? = null,
    val target: String = "",
    val spending: Map<UUID, BigDecimal>? = null,
    val busy: Boolean = false,
    val error: Int? = null,
    val needsRefresh: Boolean = false,
    val viewingHistory: Boolean = false,
    val historyOpen: Boolean = false,
    val history: List<BudgetRevision>? = null,
    val categoryOptions: Map<CategoryType, List<BudgetCategory>> = emptyMap(),
) {
    val editable get() = !busy && !needsRefresh && !viewingHistory && plan?.status == BudgetPlanStatus.DRAFT

    fun canOpen(next: BudgetStep): Boolean {
        val current = plan ?: return false
        return when (next) {
            BudgetStep.FORECAST -> current.capabilities.forecast
            BudgetStep.CONSTRAINTS -> current.capabilities.constraints && current.forecastStatus == BudgetForecastStatus.CURRENT
            BudgetStep.OPTIMIZE -> current.capabilities.optimize && current.forecastStatus == BudgetForecastStatus.CURRENT
            BudgetStep.REVIEW -> current.optimizationId != null && current.capabilities.apply &&
                current.forecastStatus == BudgetForecastStatus.CURRENT
            BudgetStep.APPLIED -> current.status == BudgetPlanStatus.APPLIED || current.status == BudgetPlanStatus.SUPERSEDED
        }
    }

    fun canGenerate(): Boolean {
        val plan = plan ?: return false
        val constraints = optimizationConstraints ?: return false
        val target = parseBudgetAmount(target) ?: return false
        return editable && canOpen(BudgetStep.OPTIMIZE) &&
            constraints.confirmed && constraints.feasible && constraints.revision != null &&
            constraints.version == plan.version && constraints.forecastRevision == plan.forecastRevision &&
            constraints.revision == plan.constraintsRevision &&
            target >= constraints.floor && target <= constraints.maximumSavings
    }
}

internal class BudgetViewModel(
    private val api: BudgetApi,
    private val categoryApi: CategoryApi,
    currency: String,
    private val onSessionExpired: () -> Unit,
) : ViewModel() {
    private val mutable = MutableStateFlow(BudgetState(BudgetPeriod(YearMonth.now().plusMonths(1), currency)))
    val state = mutable.asStateFlow()

    // Keep the key for an identical command when the network fails after the server commits it.
    private val commandKeys = mutableMapOf<String, UUID>()

    init {
        reload()
    }

    fun changeMonth(month: YearMonth) {
        if (month == mutable.value.period.month) return
        request(R.string.budget_load_error) {
            mutable.update { BudgetState(it.period.copy(month = month), busy = true) }
            loadCurrent()
        }
    }

    fun reload() = request(R.string.budget_load_error) { loadCurrent() }

    fun openStep(step: BudgetStep) {
        val snapshot = mutable.value
        if (step == snapshot.step || snapshot.needsRefresh || !snapshot.canOpen(step)) return
        request(R.string.budget_load_error) {
            mutable.update { it.copy(step = step) }
            loadStep()
        }
    }

    fun create() {
        val current = mutable.value
        if (!current.loaded || current.needsRefresh || current.viewingHistory || current.plan?.status == BudgetPlanStatus.DRAFT) return
        request {
            val command = "create:${current.period}:${current.plan?.id}"
            val plan = api.create(current.period, key(command))
            commandKeys.remove(command)
            install(plan)
        }
    }

    fun cancel() {
        val current = mutable.value
        val plan = current.plan?.takeIf { it.capabilities.cancel && current.editable } ?: return
        request {
            api.cancel(plan)
            mutable.update { it.copy(needsRefresh = true) }
            loadCurrent()
        }
    }

    fun history() = request(R.string.budget_history_error) {
        mutable.update { it.copy(historyOpen = true, history = null) }
        val revisions = api.history(mutable.value.period)
        mutable.update { it.copy(history = revisions) }
    }

    fun openRevision(revision: BudgetRevision) {
        if (revision.status !in listOf(BudgetPlanStatus.APPLIED, BudgetPlanStatus.SUPERSEDED)) return
        request(R.string.budget_history_error) { install(api.plan(revision.id), viewingHistory = true) }
    }

    fun closeHistory() {
        if (mutable.value.busy) return
        mutable.update { it.copy(historyOpen = false, error = null) }
    }

    fun loadCategories(type: CategoryType) {
        request(R.string.budget_categories_error) {
            val categories = categoryApi.options(type).map { BudgetCategory(it.id, it.name) }
            mutable.update { it.copy(categoryOptions = it.categoryOptions + (type to categories)) }
        }
    }

    fun updateItem(item: ForecastItem) = editForecast { items ->
        items.map { if (it.key == item.key) item else it }
    }

    fun addItem(title: String, type: CategoryType, category: BudgetCategory?, date: LocalDate?, amount: BigDecimal) =
        editForecast { items ->
            val id = UUID.randomUUID()
            items + ForecastItem("MANUAL:$id", title.trim(), type, BudgetSource.MANUAL, category, date, amount, true, manualId = id)
        }

    fun removeItem(item: ForecastItem) = editForecast { items -> items.filterNot { it.key == item.key && it.manualId != null } }

    fun saveForecast(advance: Boolean) {
        val current = mutable.value
        val draft = current.forecast ?: return
        val plan = current.plan?.takeIf { it.capabilities.forecast && current.editable } ?: return
        if (advance && draft.hasUncategorizedExpenses) return
        request {
            api.confirmForecast(plan.id, draft)
            recoverAfterWrite(plan.id, if (advance) BudgetStep.CONSTRAINTS else BudgetStep.FORECAST)
        }
    }

    fun changeFloor(value: String) = editConstraints { it.copy(floor = value) }

    fun updateConstraint(value: BudgetConstraint) = editConstraints { draft ->
        if (!value.isValid(draft.mandatory(value.category.id))) return@editConstraints draft
        val categories = draft.categories.filterNot { it.category.id == value.category.id } + value
        draft.copy(categories = categories.sortedBy { it.category.name.lowercase() })
    }

    fun removeConstraint(category: BudgetConstraint) = editConstraints { draft ->
        if (draft.removeAllowed(category)) draft.copy(categories = draft.categories - category) else draft
    }

    fun useRecurringMinimum(category: BudgetConstraint, selection: Set<String>) = editConstraints { draft ->
        if (category.allocation != BudgetAllocation.VARIABLE) return@editConstraints draft
        val amount = draft.recurring(category.category.id)
            .filter { it.key in selection }
            .fold(BigDecimal.ZERO) { sum, item -> sum + item.amount }
        val updated = category.useRecurringMinimum(maxOf(amount, draft.mandatory(category.category.id)))
        if (!updated.isValid(draft.mandatory(category.category.id))) return@editConstraints draft
        draft.copy(
            categories = draft.categories.map { if (it.category.id == updated.category.id) updated else it },
            recurringSelection = draft.recurringSelection + (category.category.id to selection),
        )
    }

    fun saveConstraints(advance: Boolean) {
        val current = mutable.value
        val draft = current.constraints ?: return
        val plan = current.plan?.takeIf { it.capabilities.constraints && current.editable } ?: return
        val floor = parseBudgetAmount(draft.floor) ?: return
        if (draft.categories.any { !it.isValid(draft.mandatory(it.category.id)) }) return
        request {
            val saved = api.saveConstraints(plan.id, draft, floor)
            val step = if (advance && saved.feasible) BudgetStep.OPTIMIZE else BudgetStep.CONSTRAINTS
            recoverAfterWrite(plan.id, step)
        }
    }

    fun changeTarget(value: String) {
        if (mutable.value.editable) mutable.update { it.copy(target = value, error = null) }
    }

    fun optimize() {
        val current = mutable.value
        if (!current.canGenerate()) return
        val plan = checkNotNull(current.plan)
        val constraints = checkNotNull(current.optimizationConstraints)
        val amount = checkNotNull(parseBudgetAmount(current.target))
        request {
            val command = "optimize:${plan.id}:${plan.version}:${amount.input()}"
            val run = api.generate(plan, constraints, amount, key(command))
            commandKeys.remove(command)
            recoverAfterWrite(plan.id, run = run)
        }
    }

    fun apply() {
        val current = mutable.value
        val plan = current.plan ?: return
        val run = current.run?.takeIf { it.canApply(plan) && current.editable } ?: return
        request {
            val command = "apply:${plan.id}:${plan.version}:${run.id}"
            api.apply(plan, run, key(command))
            commandKeys.remove(command)
            recoverAfterWrite(plan.id)
        }
    }

    fun dismissOptimization() {
        val current = mutable.value
        val plan = current.plan ?: return
        val run = current.run?.takeIf { it.canApply(plan) && current.editable } ?: return
        request {
            api.dismiss(plan, run)
            recoverAfterWrite(plan.id, BudgetStep.OPTIMIZE)
        }
    }

    private fun editForecast(change: (List<ForecastItem>) -> List<ForecastItem>) {
        if (!mutable.value.editable) return
        mutable.update { snapshot ->
            snapshot.copy(forecast = snapshot.forecast?.let { it.copy(items = change(it.items)) }, error = null)
        }
    }

    private fun editConstraints(change: (ConstraintsDraft) -> ConstraintsDraft) {
        if (!mutable.value.editable) return
        mutable.update { it.copy(constraints = it.constraints?.let(change), error = null) }
    }

    private fun loadCurrent() {
        install(api.current(mutable.value.period))
    }

    private fun recoverAfterWrite(id: UUID, step: BudgetStep? = null, run: BudgetRun? = null) {
        // A successful write remains committed even if reading the next step fails.
        mutable.update { it.copy(needsRefresh = true) }
        install(api.plan(id), step, run)
    }

    private fun install(
        plan: BudgetPlan?,
        preferred: BudgetStep? = null,
        run: BudgetRun? = null,
        viewingHistory: Boolean = false,
    ) {
        mutable.update { previous ->
            val next = BudgetState(
                period = previous.period,
                loaded = true,
                plan = plan,
                step = plan?.resumeStep ?: BudgetStep.FORECAST,
                run = run?.takeIf { plan != null && it.id == plan.optimizationId && it.version == plan.version },
                busy = true,
                categoryOptions = previous.categoryOptions,
                viewingHistory = viewingHistory,
            )
            if (preferred != null && next.canOpen(preferred)) next.copy(step = preferred) else next
        }
        loadStep()
    }

    private fun loadStep() {
        val current = mutable.value
        val plan = current.plan ?: return
        if (plan.status == BudgetPlanStatus.CANCELLED ||
            (current.viewingHistory && plan.status !in listOf(BudgetPlanStatus.APPLIED, BudgetPlanStatus.SUPERSEDED))
        ) return
        when (current.step) {
            BudgetStep.FORECAST -> if (current.forecast == null) {
                val forecast = ForecastDraft(api.preview(plan.id))
                mutable.update { it.copy(forecast = forecast) }
            }
            BudgetStep.CONSTRAINTS -> if (current.constraints == null) {
                val constraints = api.constraints(plan.id)
                val items = api.forecastItems(plan.id)
                mutable.update { it.copy(constraints = ConstraintsDraft(constraints, items)) }
            }
            BudgetStep.OPTIMIZE -> {
                val constraints = current.optimizationConstraints ?: api.constraints(plan.id)
                val run = loadRun(plan, current.run)
                val target = current.target.ifEmpty { (run?.target ?: constraints.floor).input() }
                mutable.update { it.copy(optimizationConstraints = constraints, run = run, target = target) }
            }
            BudgetStep.REVIEW -> {
                val run = loadRun(plan, current.run)
                mutable.update { it.copy(run = run) }
            }
            BudgetStep.APPLIED -> {
                val run = loadRun(plan, current.run)
                mutable.update { it.copy(run = run) }
                if (plan.status == BudgetPlanStatus.APPLIED && run != null) {
                    val spending = loadSpending(current.period, run.decisions)
                    mutable.update { it.copy(spending = spending) }
                }
            }
        }
    }

    private fun loadSpending(period: BudgetPeriod, decisions: List<BudgetDecision>): Map<UUID, BigDecimal> {
        val categoryIds = decisions.mapTo(mutableSetOf()) { it.category.id }
        val spending = mutableMapOf<UUID, BigDecimal>()
        val month = CategoryMonth(period.month.year, period.month.monthValue)
        var pageIndex = 0
        while (categoryIds.isNotEmpty()) {
            val page = categoryApi.list(CategoryQuery(month, period.currency, page = pageIndex), size = 100)
            page.categories.forEach { category ->
                if (category.type == CategoryType.EXPENSE && categoryIds.remove(category.id)) {
                    spending[category.id] = category.amount
                }
            }
            pageIndex++
            if (pageIndex >= page.totalPages) break
        }
        return spending
    }

    private fun loadRun(plan: BudgetPlan, cached: BudgetRun?): BudgetRun? =
        plan.optimizationId?.let { id ->
            cached?.takeIf { it.id == id } ?: api.optimization(plan.id, id)
        }

    private fun key(command: String): UUID = commandKeys.getOrPut(command, UUID::randomUUID)

    private fun request(defaultError: Int = R.string.budget_action_error, action: () -> Unit) {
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
                val message = when (failure.status) {
                    409 -> R.string.budget_conflict
                    400, 422 -> R.string.budget_invalid
                    else -> defaultError
                }
                mutable.update { it.copy(error = message) }
            } catch (_: Exception) {
                mutable.update { it.copy(error = defaultError) }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }
}
