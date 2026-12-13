package ru.digitalhustle.certis.category

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal

internal data class CategoryAnalytics(
    val totalCount: Int,
    val uncategorizedCount: Int,
    val coverage: BigDecimal?,
    val top: List<RankedCategory>,
)

internal data class RankedCategory(val name: String, val color: String, val share: BigDecimal)

internal fun parseCategoryAnalytics(root: JsonObject): CategoryAnalytics =
    CategoryAnalytics(
        totalCount = root.getValue("totalTransactionCount").jsonPrimitive.int,
        uncategorizedCount = root.getValue("uncategorizedTransactionCount").jsonPrimitive.int,
        coverage = root["coveragePercentage"]?.jsonPrimitive?.contentOrNull?.toBigDecimal(),
        top = root.getValue("topExpenseCategories").jsonArray.map { element ->
            val category = element.jsonObject
            RankedCategory(
                name = category.getValue("name").jsonPrimitive.content,
                color = category.getValue("color").jsonPrimitive.content,
                share = category.getValue("sharePercentage").jsonPrimitive.content.toBigDecimal(),
            )
        },
    )
