package ru.digitalhustle.certis.category

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject
import ru.digitalhustle.certis.network.CertisClient
import ru.digitalhustle.certis.network.HttpFailure
import ru.digitalhustle.certis.network.toJsonBody
import java.io.IOException
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

internal enum class CategoryType { EXPENSE, INCOME }
internal enum class CategorySort { NAME, AMOUNT_DESC, AMOUNT_ASC }

internal data class Category(
    val id: UUID,
    val name: String,
    val type: CategoryType,
    val icon: String,
    val color: String,
    val archived: Boolean,
    val count: Int,
    val amount: BigDecimal,
    val share: BigDecimal,
)

internal data class CategoryOption(
    val id: UUID,
    val name: String,
    val type: CategoryType,
    val archived: Boolean = false,
    val icon: String? = null,
)

internal data class CategoryDraft(
    val id: UUID? = null,
    val name: String = "",
    val type: CategoryType = CategoryType.EXPENSE,
    val icon: String = "gift",
    val color: String = "#E6655A",
)

internal data class CategoryMonth(val year: Int, val month: Int) {
    fun apiValue(): String = String.format(Locale.ROOT, "%04d-%02d", year, month)

    fun label(locale: Locale): String = SimpleDateFormat("LLLL yyyy", locale).format(calendar().time)

    fun plusMonths(delta: Int): CategoryMonth = calendar().apply { add(Calendar.MONTH, delta) }.toMonth()

    private fun calendar(): Calendar = Calendar.getInstance(Locale.ROOT).apply {
        clear()
        set(year, month - 1, 1)
    }

    companion object {
        fun current(): CategoryMonth = Calendar.getInstance(Locale.ROOT).toMonth()

        private fun Calendar.toMonth() = CategoryMonth(get(Calendar.YEAR), get(Calendar.MONTH) + 1)
    }
}

internal data class CategoryQuery(
    val month: CategoryMonth = CategoryMonth.current(),
    val currency: String,
    val sort: CategorySort = CategorySort.NAME,
    val page: Int = 0,
)

internal data class CategoryPage(val categories: List<Category>, val totalPages: Int) {
    companion object {
        fun fromJson(body: String): CategoryPage {
            val root = Json.parseToJsonElement(body).jsonObject
            val categories = root.getValue("categories").jsonArray.map { element ->
                val item = element.jsonObject
                Category(
                    id = UUID.fromString(item.text("id")),
                    name = item.text("name"),
                    type = CategoryType.valueOf(item.text("type")),
                    icon = item.text("icon"),
                    color = item.text("color"),
                    archived = item["archivedAt"]?.jsonPrimitive?.contentOrNull != null,
                    count = item.getValue("monthlyTransactionCount").jsonPrimitive.int,
                    amount = item.text("monthlyAmount").toBigDecimal(),
                    share = item.text("monthlySharePercentage").toBigDecimal(),
                )
            }
            return CategoryPage(categories, root.getValue("totalPages").jsonPrimitive.int)
        }

        private fun JsonObject.text(name: String): String = getValue(name).jsonPrimitive.content
    }
}

internal class CategoryApi(private val client: CertisClient) {
    fun list(query: CategoryQuery, size: Int = 20): CategoryPage = client.execute(
        "GET",
        PATH,
        query = mapOf(
            "month" to query.month.apiValue(),
            "currency" to query.currency,
            "sort" to query.sort.name,
            "page" to query.page.toString(),
            "size" to size.toString(),
        ),
    ) { response ->
        CategoryPage.fromJson(response.body?.string() ?: throw IOException("Empty categories response"))
    }

    fun analytics(query: CategoryQuery, type: CategoryType): CategoryAnalytics =
        client.execute(
            "GET",
            "$PATH/analytics",
            query = mapOf(
                "month" to query.month.apiValue(),
                "currency" to query.currency,
                "type" to type.name,
                "topLimit" to "4",
            ),
        ) { response ->
            val body = response.body?.string() ?: throw IOException("Empty category analytics response")
            parseCategoryAnalytics(Json.parseToJsonElement(body).jsonObject)
        }

    fun options(type: CategoryType): List<CategoryOption> =
        client.execute("GET", "$PATH/options", query = mapOf("type" to type.name)) { response ->
            val json = Json.parseToJsonElement(response.body?.string() ?: throw IOException("Empty categories response"))
            json.jsonObject.getValue("categoryOptions").jsonArray.map { element ->
                val item = element.jsonObject
                CategoryOption(
                    UUID.fromString(item.getValue("id").jsonPrimitive.content),
                    item.getValue("name").jsonPrimitive.content,
                    type,
                    icon = item["icon"]?.jsonPrimitive?.contentOrNull,
                )
            }
        }

    fun option(id: UUID): CategoryOption? = try {
        client.execute("GET", "$PATH/$id") { response ->
            val json = Json.parseToJsonElement(response.body?.string() ?: throw IOException("Empty category response"))
            val item = json.jsonObject
            CategoryOption(
                id = id,
                name = item.getValue("name").jsonPrimitive.content,
                type = CategoryType.valueOf(item.getValue("type").jsonPrimitive.content),
                archived = item["archivedAt"]?.jsonPrimitive?.contentOrNull != null,
                icon = item["icon"]?.jsonPrimitive?.contentOrNull,
            )
        }
    } catch (failure: HttpFailure) {
        if (failure.status == 404) null else throw failure
    }

    fun save(draft: CategoryDraft) {
        val payload = JSONObject()
            .put("name", draft.name)
            .put("icon", draft.icon)
            .put("color", draft.color)
        if (draft.id == null) {
            client.execute("POST", PATH, payload.put("type", draft.type.name).toJsonBody())
        } else {
            client.execute("PUT", "$PATH/${draft.id}", payload.toJsonBody())
        }
    }

    fun setArchived(category: Category) {
        val path = "$PATH/${category.id}"
        if (category.archived) client.execute("POST", "$path/restore")
        else client.execute("DELETE", path)
    }

    private companion object {
        const val PATH = "/api/v1/categories"
    }
}
