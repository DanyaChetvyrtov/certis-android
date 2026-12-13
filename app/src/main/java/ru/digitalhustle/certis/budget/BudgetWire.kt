package ru.digitalhustle.certis.budget

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import ru.digitalhustle.certis.category.CategoryType
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

internal fun parseBudgetPlan(root: JsonObject): BudgetPlan {
    val forecast = root.obj("forecast")
    val capabilities = root.obj("capabilities")
    return BudgetPlan(
        id = root.id("id"),
        revision = root.int("revision"),
        status = root.enum("status"),
        step = root.enum("currentStep"),
        version = root.long("version"),
        forecastStatus = forecast.enum("status"),
        forecastRevision = forecast.optional("revision")?.toInt(),
        constraintsRevision = root.obj("constraints").optional("revision")?.toInt(),
        optimizationId = (root["currentOptimization"] as? JsonObject)?.id("id"),
        capabilities = BudgetCapabilities(
            forecast = capabilities.bool("canEditForecast"),
            constraints = capabilities.bool("canEditConstraints"),
            optimize = capabilities.bool("canRunOptimization"),
            apply = capabilities.bool("canApply"),
            cancel = capabilities.bool("canCancel"),
        ),
    )
}

internal fun parseBudgetRevisions(root: JsonObject) = root.objects("items").map {
    BudgetRevision(it.id("id"), it.int("revision"), it.enum("status"), OffsetDateTime.parse(it.text("createdAt")))
}

internal fun parseForecastPreview(root: JsonObject) = ForecastPreview(
    version = root.long("basedOnPlanVersion"),
    fingerprint = root.text("sourceFingerprint"),
    historyMonths = root.obj("historyWindow").int("monthsUsed"),
    items = parseForecastItems(root),
)

internal fun parseForecastItems(root: JsonObject) = root.objects("items").map {
    ForecastItem(
        key = it.text("sourceKey"),
        title = it.text("title"),
        type = it.enum<CategoryType>("operationType"),
        source = it.enum("sourceType"),
        category = (it["category"] as? JsonObject)?.category(),
        date = it.optional("expectedDate")?.let(LocalDate::parse),
        amount = it.money("effectiveAmount"),
        included = it.bool("included"),
        required = it.optional("defaultConstraintRole") == "REQUIRED",
    )
}

internal fun forecastPayload(draft: ForecastDraft): JsonObject = buildJsonObject {
    val original = draft.preview.items.associateBy(ForecastItem::key)
    put("expectedVersion", draft.preview.version)
    put("sourceFingerprint", draft.preview.fingerprint)
    putJsonArray("overrides") {
        draft.items.forEach { item ->
            val base = original[item.key]
            if (base != null && (base.included != item.included || base.amount.compareTo(item.amount) != 0)) {
                add(buildJsonObject {
                    put("sourceKey", item.key)
                    put("included", item.included)
                    put("amount", item.amount.takeIf { it.signum() > 0 })
                })
            }
        }
    }
    putJsonArray("manualAdjustments") {
        draft.items.filter { it.manualId != null && it.included }.forEach { item ->
            add(buildJsonObject {
                put("clientId", item.manualId.toString())
                put("operationType", item.type.name)
                put("title", item.title)
                put("categoryId", item.category?.id?.toString())
                put("expectedDate", item.date?.toString())
                put("amount", item.amount)
            })
        }
    }
}

internal fun parseConstraints(root: JsonObject): BudgetConstraints {
    val feasibility = root.obj("feasibility")
    return BudgetConstraints(
        version = root.long("planVersion"),
        forecastRevision = root.int("basedOnForecastRevision"),
        revision = root.optional("revision")?.toInt(),
        confirmed = root.text("status") == "CONFIRMED",
        floor = root.money("savingsFloorAmount"),
        income = feasibility.money("forecastIncome"),
        maximumSavings = feasibility.money("maximumSavingsAmount"),
        feasible = feasibility.text("status") == "FEASIBLE",
        violations = feasibility.violations(),
        categories = root.objects("categories").map { item ->
            BudgetConstraint(
                category = item.obj("category").category(),
                allocation = item.enum("allocationType"),
                role = item.enum("constraintRole"),
                required = item.money("requiredAmount"),
                priority = item.optional("priority")?.let(BudgetPriority::valueOf),
                levels = item.objects("fundingLevels").associate { it.enum<BudgetFunding>("level") to it.money("amount") },
                sourceKeys = item.getValue("sourceKeys").jsonArray.map { it.jsonPrimitive.content },
            )
        },
    )
}

internal fun constraintsPayload(draft: ConstraintsDraft, floor: BigDecimal): JsonObject = buildJsonObject {
    put("expectedVersion", draft.snapshot.version)
    put("forecastRevision", draft.snapshot.forecastRevision)
    put("savingsFloorAmount", floor)
    putJsonArray("categories") {
        draft.categories.forEach { category ->
            add(buildJsonObject {
                put("categoryId", category.category.id.toString())
                put("allocationType", category.allocation.name)
                put("constraintRole", category.role.name)
                put("requiredAmount", category.required)
                put("priority", category.priority?.name)
                putJsonArray("fundingLevels") {
                    BudgetFunding.entries.forEach { level ->
                        category.levels[level]?.let { amount ->
                            add(buildJsonObject {
                                put("level", level.name)
                                put("amount", amount)
                            })
                        }
                    }
                }
            })
        }
    }
}

internal fun optimizationPayload(plan: BudgetPlan, constraints: BudgetConstraints, target: BigDecimal) = buildJsonObject {
    put("expectedVersion", plan.version)
    put("forecastRevision", constraints.forecastRevision)
    put("constraintsRevision", requireNotNull(constraints.revision))
    put("targetSavingsAmount", target)
}

internal fun parseBudgetRun(root: JsonObject): BudgetRun {
    val input = root.obj("input")
    val checks = root.objects("constraintChecks")
    return BudgetRun(
        id = root.id("id"),
        version = root.long("planVersion"),
        status = root.enum("status"),
        forecastRevision = input.int("forecastRevision"),
        constraintsRevision = input.int("constraintsRevision"),
        target = input.money("targetSavingsAmount"),
        result = (root["result"] as? JsonObject)?.let {
            BudgetResult(it.money("totalAllocation"), it.money("actualSavings"), it.money("additionalSavingsComparedWithCurrent"))
        },
        decisions = root.objects("decisions").map {
            BudgetDecision(
                category = it.obj("category").category(),
                role = it.enum("constraintRole"),
                level = it.optional("selectedLevel")?.let(BudgetFunding::valueOf),
                current = it.money("currentLimit"),
                proposed = it.money("recommendedLimit"),
            )
        },
        violations = root.violations(),
        checksPassed = checks.isNotEmpty() && checks.all { it.bool("satisfied") },
    )
}

private fun JsonObject.category() = BudgetCategory(id("id"), text("name"), optional("color"))
private fun JsonObject.violations() = objects("violations").map {
    BudgetViolation(it.text("code"), it.optional("shortfall")?.toBigDecimal())
}

private fun JsonObject.objects(key: String) = getValue(key).jsonArray.map { it.jsonObject }
private fun JsonObject.obj(key: String) = getValue(key).jsonObject
private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
private fun JsonObject.optional(key: String) = get(key)?.jsonPrimitive?.contentOrNull
private fun JsonObject.id(key: String) = UUID.fromString(text(key))
private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
private fun JsonObject.long(key: String) = getValue(key).jsonPrimitive.long
private fun JsonObject.bool(key: String) = getValue(key).jsonPrimitive.boolean
private fun JsonObject.money(key: String) = text(key).toBigDecimal()
private inline fun <reified T : Enum<T>> JsonObject.enum(key: String) = enumValueOf<T>(text(key))
