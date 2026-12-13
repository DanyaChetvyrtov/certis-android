package ru.digitalhustle.certis.transaction

import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

internal enum class TransactionType { EXPENSE, INCOME }
internal enum class TransactionsTab { Transactions, Transfers }
internal enum class TransactionAccountType { CASH, BANK, CARD, INVESTMENT }

internal data class TransactionAccount(
    val id: UUID,
    val name: String,
    val currency: String,
    val closed: Boolean,
    val balance: BigDecimal? = null,
)

internal data class Transaction(
    val id: UUID,
    val accountId: UUID,
    val type: TransactionType,
    val amount: BigDecimal,
    val categoryId: UUID?,
    val merchant: String?,
    val note: String?,
    val occurredAt: OffsetDateTime,
    val transferId: UUID?,
)

internal data class TransactionPage(val items: List<Transaction>, val totalPages: Int)

internal data class Transfer(
    val id: UUID,
    val sourceId: UUID,
    val destinationId: UUID,
    val reversalOf: UUID?,
    val currency: String,
    val amount: BigDecimal,
    val note: String?,
    val occurredAt: OffsetDateTime,
)

internal data class TransactionFilter(
    val month: YearMonth? = YearMonth.now(),
    val accountId: UUID? = null,
    val type: TransactionType? = null,
    val categoryId: UUID? = null,
    val page: Int = 0,
) {
    fun parameters(zone: ZoneId): Map<String, String> = buildMap {
        put("page", page.toString())
        put("size", "20")
        accountId?.let { put("accountId", it.toString()) }
        type?.let { put("type", it.name) }
        categoryId?.let { put("categoryId", it.toString()) }
        month?.let {
            put("from", it.atDay(1).atStartOfDay(zone).toOffsetDateTime().toString())
            // The server compares the upper bound inclusively and stores timestamps to microsecond precision.
            val end = it.plusMonths(1).atDay(1).atStartOfDay(zone).minusNanos(1_000)
            put("to", end.toOffsetDateTime().toString())
        }
    }

    fun includes(transfer: Transfer, zone: ZoneId): Boolean =
        (accountId == null || accountId in listOf(transfer.sourceId, transfer.destinationId)) &&
            (month == null || YearMonth.from(transfer.occurredAt.atZoneSameInstant(zone)) == month)
}

internal sealed interface TransactionDialog {
    data class Edit(
        val transaction: Transaction? = null,
        val accountId: UUID? = transaction?.accountId,
        val type: TransactionType = transaction?.type ?: TransactionType.EXPENSE,
        val amount: String = transaction?.amount?.stripTrailingZeros()?.toPlainString().orEmpty(),
        val categoryId: UUID? = transaction?.categoryId,
        val merchant: String = transaction?.merchant.orEmpty(),
        val note: String = transaction?.note.orEmpty(),
        val occurredAt: OffsetDateTime = transaction?.occurredAt ?: OffsetDateTime.now(),
    ) : TransactionDialog

    data class Move(
        val sourceId: UUID? = null,
        val destinationId: UUID? = null,
        val amount: String = "",
        val note: String = "",
        val occurredAt: OffsetDateTime = OffsetDateTime.now(),
    ) : TransactionDialog

    data class Account(
        val currency: String,
        val name: String = "",
        val type: TransactionAccountType = TransactionAccountType.CASH,
        val balance: String = "0",
    ) : TransactionDialog

    data class Delete(val transaction: Transaction) : TransactionDialog
    data class Reverse(val transfer: Transfer) : TransactionDialog
}

private val DecimalPattern = Regex("[+-]?[0-9]{1,15}(?:[.,][0-9]{1,4})?")

internal fun parseAmount(input: String, positive: Boolean = true): BigDecimal? {
    val value = input.trim().takeIf(DecimalPattern::matches)?.replace(',', '.')?.toBigDecimalOrNull()
    return value?.takeIf { !positive || it.signum() > 0 }
}
