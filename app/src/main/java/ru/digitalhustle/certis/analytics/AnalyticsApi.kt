package ru.digitalhustle.certis.analytics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Response
import ru.digitalhustle.certis.network.CertisClient
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

internal enum class CashRange {
    DAY, WEEK, MONTH, SIX_MONTHS, YEAR;

    fun previous(anchor: LocalDate): LocalDate = when (this) {
        DAY -> anchor.minusDays(1)
        WEEK -> anchor.minusWeeks(1)
        MONTH -> anchor.withDayOfMonth(1).minusMonths(1)
        SIX_MONTHS -> anchor.withDayOfMonth(1).minusMonths(6)
        YEAR -> anchor.withDayOfMonth(1).minusYears(1)
    }
}

internal enum class CashBucket { HOUR, DAY, MONTH }

internal data class CashTotals(
    val income: BigDecimal,
    val expenses: BigDecimal,
    val net: BigDecimal,
)

internal data class CashPoint(val start: OffsetDateTime, val totals: CashTotals)

internal data class CashFlow(
    val bucket: CashBucket,
    val totals: CashTotals,
    val points: List<CashPoint>,
)

internal data class SpendingPoint(val month: YearMonth, val amount: BigDecimal)

internal data class SpendingSeries(
    val categoryId: UUID?,
    val name: String,
    val color: String?,
    val points: List<SpendingPoint>,
)

internal data class SpendingSlice(
    val name: String?,
    val color: String?,
    val amount: BigDecimal,
    val share: BigDecimal,
)

internal data class SpendingBreakdown(val total: BigDecimal, val top: List<SpendingSlice>) {
    fun slices(): List<SpendingSlice> {
        val categories = top.filter { it.amount.signum() > 0 }
        val remaining = total.subtract(categories.fold(BigDecimal.ZERO) { sum, item -> sum + item.amount })
        if (remaining.signum() <= 0 || total.signum() <= 0) return categories
        val share = remaining.movePointRight(2).divide(total, 2, RoundingMode.HALF_UP)
        return categories + SpendingSlice(null, null, remaining, share)
    }
}

internal class AnalyticsApi(private val client: CertisClient) {
    fun cashFlow(range: CashRange, currency: String, anchor: LocalDate, zone: ZoneId): CashFlow =
        client.execute(
            "GET",
            "/api/v1/transactions/analytics/cash-flow",
            query = mapOf(
                "range" to range.name,
                "currency" to currency,
                "anchorDate" to anchor.toString(),
                "timeZone" to zone.id,
            ),
        ) { parseCashFlow(it.analyticsJson()) }

    fun spending(month: YearMonth, currency: String): SpendingBreakdown =
        client.execute("GET", CATEGORIES, query = categoryQuery(month, currency)) {
            parseSpendingBreakdown(it.analyticsJson())
        }

    fun trend(month: YearMonth, currency: String): List<SpendingSeries> =
        client.execute(
            "GET",
            "$CATEGORIES/spending-over-time",
            query = categoryQuery(month, currency) + ("bucketCount" to "6"),
        ) { parseSpendingTrend(it.analyticsJson()) }

    private fun categoryQuery(month: YearMonth, currency: String) = mapOf(
        "month" to month.toString(),
        "currency" to currency,
        "type" to "EXPENSE",
        "topLimit" to "4",
    )

    private companion object {
        const val CATEGORIES = "/api/v1/categories/analytics"
    }
}

internal fun parseCashFlow(root: JsonObject): CashFlow = CashFlow(
    bucket = CashBucket.valueOf(root.text("granularity")),
    totals = root.getValue("totals").jsonObject.cashTotals(),
    points = root.objects("points").map { item ->
        CashPoint(OffsetDateTime.parse(item.text("bucketStart")), item.cashTotals())
    },
)

internal fun parseSpendingTrend(root: JsonObject): List<SpendingSeries> = root.objects("series").map { item ->
    SpendingSeries(
        categoryId = item.optionalText("categoryId")?.let(UUID::fromString),
        name = item.text("categoryName"),
        color = item.optionalText("categoryColor"),
        points = item.objects("points").map { point ->
            SpendingPoint(YearMonth.parse(point.text("bucketMonth")), point.decimal("amount"))
        },
    )
}

internal fun parseSpendingBreakdown(root: JsonObject): SpendingBreakdown = SpendingBreakdown(
    total = root.decimal("totalSum"),
    top = root.objects("topExpenseCategories").map { item ->
        SpendingSlice(
            name = item.text("name"),
            color = item.optionalText("color"),
            amount = item.decimal("amount"),
            share = item.decimal("sharePercentage"),
        )
    },
)

private fun Response.analyticsJson(): JsonObject =
    Json.parseToJsonElement(body?.string() ?: throw IOException("Empty analytics response")).jsonObject

private fun JsonObject.cashTotals() = CashTotals(decimal("income"), decimal("expenses"), decimal("netCashFlow"))
private fun JsonObject.objects(name: String) = getValue(name).jsonArray.map { it.jsonObject }
private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
private fun JsonObject.optionalText(name: String) = get(name)?.jsonPrimitive?.contentOrNull
private fun JsonObject.decimal(name: String) = text(name).toBigDecimal()
