package ru.digitalhustle.certis.transaction

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Response
import ru.digitalhustle.certis.category.CategoryMonth
import ru.digitalhustle.certis.category.CategoryType
import ru.digitalhustle.certis.network.CertisClient
import ru.digitalhustle.certis.network.toJsonBody
import java.io.IOException
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.UUID

internal class TransactionApi(private val client: CertisClient) {
    fun transactions(filter: TransactionFilter, zone: ZoneId): TransactionPage =
        client.execute("GET", TRANSACTIONS, query = filter.parameters(zone)) { response ->
            parseTransactionPage(response.body?.string() ?: throw IOException("Empty transaction list"))
        }

    fun uncategorized(
        month: CategoryMonth,
        currency: String,
        type: CategoryType,
        page: Int,
    ): UncategorizedPage = client.execute(
        "GET",
        "$TRANSACTIONS/uncategorized",
        query = mapOf(
            "month" to month.apiValue(),
            "currency" to currency,
            "type" to type.name,
            "page" to page.toString(),
            "size" to "20",
        ),
    ) { parseUncategorizedPage(it.json()) }

    fun assignCategories(assignments: Map<UUID, UUID>) {
        client.execute("PATCH", "$TRANSACTIONS/category-assignments", categoryAssignmentsPayload(assignments).toString().toJsonBody())
    }

    fun transfers(): List<Transfer> = client.execute("GET", TRANSFERS) { response ->
        response.json().objects("transfers").map { item ->
            Transfer(
                id = item.uuid("id"),
                sourceId = item.uuid("sourceAccountId"),
                destinationId = item.uuid("destinationAccountId"),
                reversalOf = item.optionalUuid("reversalOfTransferId"),
                currency = item.text("currency"),
                amount = item.text("amount").toBigDecimal(),
                note = item.optionalText("note"),
                occurredAt = OffsetDateTime.parse(item.text("occurredAt")),
            )
        }
    }

    fun accounts(): List<TransactionAccount> = client.execute("GET", ACCOUNTS) { response ->
        response.json().objects("accounts").map(JsonObject::account)
    }

    fun save(draft: TransactionDialog.Edit, amount: BigDecimal) {
        val body = transactionPayload(draft, amount).toString().toJsonBody()
        val id = draft.transaction?.id
        if (id == null) client.execute("POST", TRANSACTIONS, body)
        else client.execute("PUT", "$TRANSACTIONS/$id", body)
    }

    fun delete(id: UUID) = client.execute("DELETE", "$TRANSACTIONS/$id")

    fun createTransfer(draft: TransactionDialog.Move, amount: BigDecimal) {
        val body = buildJsonObject {
            put("sourceAccountId", checkNotNull(draft.sourceId).toString())
            put("destinationAccountId", checkNotNull(draft.destinationId).toString())
            put("amount", JsonPrimitive(amount))
            put("note", draft.note.trim().takeIf(String::isNotEmpty))
            put("occurredAt", draft.occurredAt.toString())
        }.toString().toJsonBody()
        client.execute("POST", TRANSFERS, body)
    }

    fun reverseTransfer(id: UUID, occurredAt: OffsetDateTime) {
        val body = buildJsonObject { put("occurredAt", occurredAt.toString()) }.toString().toJsonBody()
        client.execute("POST", "$TRANSFERS/$id/reversal", body)
    }

    fun createAccount(draft: TransactionDialog.Account, balance: BigDecimal): TransactionAccount {
        val body = buildJsonObject {
            put("name", draft.name.trim())
            put("type", draft.type.name)
            put("currency", draft.currency)
            put("openingBalance", JsonPrimitive(balance))
        }.toString().toJsonBody()
        return client.execute("POST", ACCOUNTS, body) { it.json().account() }
    }

    private companion object {
        const val TRANSACTIONS = "/api/v1/transactions"
        const val TRANSFERS = "/api/v1/transfers"
        const val ACCOUNTS = "/api/v1/accounts"
    }
}

internal data class UncategorizedPage(val items: List<UncategorizedTransaction>, val totalPages: Int)

internal data class UncategorizedTransaction(
    val id: UUID,
    val account: String,
    val merchant: String?,
    val note: String?,
    val amount: BigDecimal,
    val occurredAt: OffsetDateTime,
)

internal fun parseUncategorizedPage(root: JsonObject): UncategorizedPage = UncategorizedPage(
    items = root.objects("items").map { item ->
        UncategorizedTransaction(
            id = item.uuid("id"),
            account = item.getValue("account").jsonObject.text("name"),
            merchant = item.optionalText("merchant"),
            note = item.optionalText("note"),
            amount = item.text("amount").toBigDecimal(),
            occurredAt = OffsetDateTime.parse(item.text("occurredAt")),
        )
    },
    totalPages = root.getValue("totalPages").jsonPrimitive.int,
)

internal const val MAX_CATEGORY_ASSIGNMENTS = 100

internal fun categoryAssignmentsPayload(assignments: Map<UUID, UUID>): JsonObject {
    require(assignments.size in 1..MAX_CATEGORY_ASSIGNMENTS)
    return buildJsonObject {
        put("assignments", buildJsonArray {
            assignments.forEach { (transaction, category) ->
                add(buildJsonObject {
                    put("transactionId", transaction.toString())
                    put("categoryId", category.toString())
                })
            }
        })
    }
}

internal fun transactionPayload(draft: TransactionDialog.Edit, amount: BigDecimal): JsonObject =
    buildJsonObject {
        put("accountId", checkNotNull(draft.accountId).toString())
        put("type", draft.type.name)
        put("amount", JsonPrimitive(amount))
        put("categoryId", draft.categoryId?.toString())
        put("merchant", draft.merchant.trim().takeIf(String::isNotEmpty))
        put("note", draft.note.trim().takeIf(String::isNotEmpty))
        put("occurredAt", draft.occurredAt.toString())
    }

internal fun parseTransactionPage(body: String): TransactionPage {
    val root = Json.parseToJsonElement(body).jsonObject
    return TransactionPage(
        items = root.objects("items").map { item ->
            Transaction(
                id = item.uuid("id"),
                accountId = item.uuid("accountId"),
                type = TransactionType.valueOf(item.text("type")),
                amount = item.text("amount").toBigDecimal(),
                categoryId = item.optionalUuid("categoryId"),
                merchant = item.optionalText("merchant"),
                note = item.optionalText("note"),
                occurredAt = OffsetDateTime.parse(item.text("occurredAt")),
                transferId = item.optionalUuid("transferId"),
            )
        },
        totalPages = root.getValue("totalPages").jsonPrimitive.int,
    )
}

private fun Response.json() =
    Json.parseToJsonElement(body?.string() ?: throw IOException("Empty response")).jsonObject

private fun JsonObject.account() =
    TransactionAccount(
        id = uuid("id"),
        name = text("name"),
        currency = text("currency"),
        closed = optionalText("closedAt") != null,
        balance = optionalText("balance")?.toBigDecimal(),
    )

private fun JsonObject.objects(name: String) = getValue(name).jsonArray.map { it.jsonObject }
private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
private fun JsonObject.uuid(name: String) = UUID.fromString(text(name))
private fun JsonObject.optionalText(name: String) = get(name)?.jsonPrimitive?.contentOrNull
private fun JsonObject.optionalUuid(name: String) = optionalText(name)?.let(UUID::fromString)
