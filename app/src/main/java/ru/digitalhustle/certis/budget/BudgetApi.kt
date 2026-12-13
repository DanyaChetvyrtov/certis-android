package ru.digitalhustle.certis.budget

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.Response
import ru.digitalhustle.certis.network.CertisClient
import ru.digitalhustle.certis.network.HttpFailure
import ru.digitalhustle.certis.network.toJsonBody
import java.io.IOException
import java.math.BigDecimal
import java.util.UUID

internal class BudgetApi(private val client: CertisClient) {
    fun current(period: BudgetPeriod): BudgetPlan? = missingAsNull {
        client.execute("GET", "$PLANS/current", query = period.parameters()) { parseBudgetPlan(it.json()) }
    }

    fun plan(id: UUID): BudgetPlan = get(path(id), ::parseBudgetPlan)

    fun history(period: BudgetPeriod): List<BudgetRevision> =
        client.execute("GET", PLANS, query = period.parameters()) { parseBudgetRevisions(it.json()) }

    fun create(period: BudgetPeriod, key: UUID): BudgetPlan = write(
        "POST", PLANS, buildJsonObject {
            put("month", period.month.toString())
            put("currency", period.currency)
        }, key, ::parseBudgetPlan,
    )

    fun cancel(plan: BudgetPlan): BudgetPlan = write(
        "PUT", "${path(plan.id)}/cancellation", versionBody(plan.version),
        parse = ::parseBudgetPlan,
    )

    fun preview(id: UUID): ForecastPreview = get("${path(id)}/forecast/preview", ::parseForecastPreview)

    fun forecastItems(id: UUID): List<ForecastItem> =
        get("${path(id)}/forecast", ::parseForecastItems)

    fun confirmForecast(id: UUID, draft: ForecastDraft) {
        write("PUT", "${path(id)}/forecast", forecastPayload(draft)) { }
    }

    fun constraints(id: UUID): BudgetConstraints = get("${path(id)}/constraints", ::parseConstraints)

    fun saveConstraints(id: UUID, draft: ConstraintsDraft, floor: BigDecimal): BudgetConstraints =
        write("PUT", "${path(id)}/constraints", constraintsPayload(draft, floor), parse = ::parseConstraints)

    fun optimization(id: UUID, runId: UUID): BudgetRun =
        get("${path(id)}/optimizations/$runId", ::parseBudgetRun)

    fun generate(plan: BudgetPlan, constraints: BudgetConstraints, target: BigDecimal, key: UUID): BudgetRun =
        write(
            "POST", "${path(plan.id)}/optimizations",
            optimizationPayload(plan, constraints, target), key, ::parseBudgetRun,
        )

    fun dismiss(plan: BudgetPlan, run: BudgetRun) {
        write("PUT", "${path(plan.id)}/optimizations/${run.id}/dismissal", versionBody(plan.version)) { }
    }

    fun apply(plan: BudgetPlan, run: BudgetRun, key: UUID) {
        write("PUT", "${path(plan.id)}/optimizations/${run.id}/budget-application", versionBody(plan.version), key) { }
    }

    private fun <T> get(path: String, parse: (JsonObject) -> T): T =
        client.execute("GET", path) { parse(it.json()) }

    private fun <T> write(
        method: String,
        path: String,
        body: JsonObject,
        key: UUID? = null,
        parse: (JsonObject) -> T,
    ): T = client.execute(
        method, path, body.toString().toJsonBody(),
        headers = key?.let { mapOf("Idempotency-Key" to it.toString()) }.orEmpty(),
    ) { parse(it.json()) }

    private fun <T> missingAsNull(get: () -> T): T? = try {
        get()
    } catch (failure: HttpFailure) {
        if (failure.status != 404) throw failure
        null
    }

    private fun path(id: UUID) = "$PLANS/$id"

    private companion object {
        const val PLANS = "/api/v1/budget-plans"
    }
}

internal fun versionBody(version: Long) = buildJsonObject { put("expectedVersion", version) }

private fun Response.json() =
    Json.parseToJsonElement(body?.string() ?: throw IOException("Empty budget response")).jsonObject
