package ru.digitalhustle.certis.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

@Composable
internal fun CategoryAssignmentDialog(
    review: CategoryAssignmentState,
    state: CategoriesState,
    locale: Locale,
    model: CategoriesViewModel,
) {
    val options = review.options
    val page = review.page
    val enabled = !state.busy
    val money = NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance(state.query.currency)
        maximumFractionDigits = 4
    }
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val noCategory = stringResource(R.string.category_pick_category)
    val choices = listOf(null to stringResource(R.string.category_clear_assignment)) +
        options.orEmpty().map { it.id to it.name }
    AlertDialog(
        onDismissRequest = model::dismissReview,
        title = { Text(stringResource(R.string.category_assign_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.error?.let { error ->
                    Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = model::reloadReview, enabled = enabled) {
                        Text(stringResource(R.string.account_retry))
                    }
                }
                if (options?.isEmpty() == true) {
                    Text(stringResource(R.string.category_assign_no_options))
                } else if (page?.items?.isEmpty() == true && enabled) {
                    Text(stringResource(R.string.category_assign_empty))
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(page?.items.orEmpty(), key = { it.id.toString() }) { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val title = item.merchant?.takeIf(String::isNotBlank)
                                ?: item.note?.takeIf(String::isNotBlank)
                                ?: item.account
                            Text(title, style = MaterialTheme.typography.titleMedium)
                            Text(money.format(item.amount), style = MaterialTheme.typography.labelLarge)
                            val label = item.occurredAt.atZoneSameInstant(ZoneId.systemDefault()).format(date)
                            Text(
                                if (title == item.account) label else stringResource(R.string.tx_labeled_value, item.account, label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!item.note.isNullOrBlank() && item.note != title) {
                                Text(item.note, style = MaterialTheme.typography.bodySmall)
                            }
                            if (!options.isNullOrEmpty()) {
                                val category = options.firstOrNull { it.id == review.pending[item.id] }
                                CategoryMenu(category?.name ?: noCategory, choices, enabled) {
                                    model.selectAssignment(item.id, it)
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
                if (page != null && page.totalPages > 1) {
                    StepControl(
                        label = stringResource(R.string.category_page, review.pageIndex + 1, page.totalPages),
                        previousLabel = R.string.category_previous_page,
                        nextLabel = R.string.category_next_page,
                        previous = { model.changeReviewPage(review.pageIndex - 1) },
                        next = { model.changeReviewPage(review.pageIndex + 1) },
                        previousEnabled = enabled && review.pageIndex > 0,
                        nextEnabled = enabled && review.pageIndex + 1 < page.totalPages,
                    )
                }
                if (review.pending.isNotEmpty()) {
                    TextButton(onClick = model::clearAssignments, enabled = enabled) {
                        Text(stringResource(R.string.category_clear_assignments))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = model::assignCategories, enabled = enabled && review.pending.isNotEmpty()) {
                Text(
                    if (review.pending.isEmpty()) stringResource(R.string.category_assign_action)
                    else stringResource(R.string.category_assign_count, review.pending.size),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = model::dismissReview, enabled = enabled) {
                Text(stringResource(R.string.account_cancel))
            }
        },
    )
}
