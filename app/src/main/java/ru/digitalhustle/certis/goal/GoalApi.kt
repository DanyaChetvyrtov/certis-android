package ru.digitalhustle.certis.goal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Response
import ru.digitalhustle.certis.network.CertisClient
import ru.digitalhustle.certis.network.toJsonBody
import java.io.IOException
import java.time.OffsetDateTime
import java.time.YearMonth
import java.util.UUID

internal class GoalApi(private val client: CertisClient) {
    fun goals(query: GoalsQuery, page: Int): GoalPage<Goal> =
        client.execute("GET", GOALS, query = query.parameters(page)) {
            it.goalJson().page(::parseGoal)
        }

    fun overview(currency: String, month: YearMonth): GoalOverview =
        client.execute("GET", "$GOALS/overview", query = mapOf("currency" to currency, "month" to month.toString())) {
            val root = it.goalJson()
            val summary = root.getValue("summary").jsonObject
            val nearest = root["nearestTarget"] as? JsonObject
            GoalOverview(
                saved = summary.decimal("totalSavedAmount"),
                contributed = summary.decimal("contributedThisMonthAmount"),
                planned = summary.decimal("plannedMonthlyAmount"),
                progress = summary.decimal("monthlyPlanCompletionPercentage"),
                nextGoal = nearest?.text("goalName"),
                nextDeadline = nearest?.month("targetMonth"),
            )
        }

    fun goal(id: UUID): Goal = client.execute("GET", "$GOALS/$id") { parseGoal(it.goalJson()) }

    fun preview(input: GoalPreviewInput): GoalPlanPreview =
        client.execute("POST", "$GOALS/plan-preview", previewPayload(input).toString().toJsonBody()) {
            val root = it.goalJson()
            GoalPlanPreview(
                recommended = root.decimal("recommendedMonthlyAmount"),
                monthly = root.decimal("selectedMonthlyAmount"),
                projected = root.month("projectedCompletionMonth"),
                pace = GoalPace.valueOf(root.text("paceStatus")),
            )
        }

    fun save(draft: GoalDraft, plan: GoalPlan, initial: GoalPayment?): Goal {
        val body = goalPayload(draft, plan, initial).toString().toJsonBody()
        val id = draft.original?.id
        return if (id == null) {
            client.execute("POST", GOALS, body) { parseGoal(it.goalJson()) }
        } else {
            client.execute("PATCH", "$GOALS/$id", body) { parseGoal(it.goalJson()) }
        }
    }

    fun setStatus(id: UUID, status: GoalStatus): Goal =
        client.execute("PATCH", "$GOALS/$id", buildJsonObject { put("status", status.name) }.toString().toJsonBody()) {
            parseGoal(it.goalJson())
        }

    fun contributions(id: UUID, page: Int): GoalPage<GoalContribution> =
        client.execute(
            "GET", "$GOALS/$id/contributions",
            query = mapOf("page" to page.toString(), "sort" to "CONTRIBUTED_AT_DESC"),
        ) { it.goalJson().page(::parseContribution) }

    fun contribute(id: UUID, payment: GoalPayment, key: UUID) {
        client.execute(
            "POST", "$GOALS/$id/contributions",
            paymentPayload(payment).toString().toJsonBody(),
            headers = mapOf("Idempotency-Key" to key.toString()),
        ) { }
    }

    fun refund(id: UUID, contributionId: UUID) =
        client.execute("DELETE", "$GOALS/$id/contributions/$contributionId")

    fun cancel(id: UUID) = client.execute("DELETE", "$GOALS/$id")

    private companion object {
        const val GOALS = "/api/v1/goals"
    }
}

internal fun goalPayload(draft: GoalDraft, plan: GoalPlan, initial: GoalPayment?): JsonObject = buildJsonObject {
    put("name", draft.name.trim())
    put("targetAmount", plan.target)
    if (draft.original == null || plan.month != draft.original.deadline) put("targetMonth", plan.month.toString())
    put("contributionPlan", planPayload(plan))
    put("icon", draft.icon)
    put("color", draft.color)
    if (draft.original == null) {
        put("currency", plan.currency)
        initial?.let { put("initialContribution", paymentPayload(it)) }
    }
}

private fun previewPayload(input: GoalPreviewInput) = buildJsonObject {
    put("targetAmount", input.plan.target)
    put("initialAmount", input.saved)
    put("currency", input.plan.currency)
    put("targetMonth", input.plan.month.toString())
    put("contributionPlan", planPayload(input.plan))
}

private fun planPayload(plan: GoalPlan) = buildJsonObject {
    val amount = plan.customMonthly
    put("type", if (amount == null) "RECOMMENDED" else "CUSTOM")
    amount?.let { put("monthlyAmount", it) }
}

internal fun paymentPayload(payment: GoalPayment) = buildJsonObject {
    put("accountId", payment.accountId.toString())
    put("amount", payment.amount)
    payment.note.trim().takeIf(String::isNotEmpty)?.let { put("note", it) }
}

internal fun parseGoal(root: JsonObject): Goal {
    val plan = root.getValue("contributionPlan").jsonObject
    return Goal(
        id = root.id("id"),
        name = root.text("name"),
        currency = root.text("currency"),
        target = root.decimal("targetAmount"),
        saved = root.decimal("savedAmount"),
        remaining = root.decimal("remainingAmount"),
        progress = root.decimal("progressPercentage"),
        deadline = root.month("targetMonth"),
        monthly = plan.decimal("monthlyAmount"),
        recommended = plan.decimal("recommendedMonthlyAmount"),
        customPlan = plan.text("type") == "CUSTOM",
        status = GoalStatus.valueOf(root.text("status")),
        pace = GoalPace.valueOf(root.text("paceStatus")),
        projected = root.month("projectedCompletionMonth"),
        icon = root.text("icon"),
        color = root.text("color"),
    )
}

internal fun parseContribution(root: JsonObject) = GoalContribution(
    id = root.id("id"),
    accountId = root.id("accountId"),
    reversalOf = root.optional("reversalOfContributionId")?.let(UUID::fromString),
    type = GoalContributionType.valueOf(root.text("type")),
    amount = root.decimal("amount"),
    note = root.optional("note"),
    date = OffsetDateTime.parse(root.text("contributedAt")),
)

private fun Response.goalJson() =
    Json.parseToJsonElement(body?.string() ?: throw IOException("Empty goals response")).jsonObject

private fun <T> JsonObject.page(parse: (JsonObject) -> T) = GoalPage(
    items = getValue("items").jsonArray.map { parse(it.jsonObject) },
    totalPages = getValue("totalPages").jsonPrimitive.int,
)

private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
private fun JsonObject.optional(name: String) = this[name]?.jsonPrimitive?.contentOrNull
private fun JsonObject.decimal(name: String) = text(name).toBigDecimal()
private fun JsonObject.id(name: String) = UUID.fromString(text(name))
private fun JsonObject.month(name: String) = optional(name)?.let(YearMonth::parse)
