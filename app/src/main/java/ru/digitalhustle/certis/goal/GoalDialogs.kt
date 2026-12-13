package ru.digitalhustle.certis.goal

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ru.digitalhustle.certis.R
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun GoalDialogs(state: GoalsState, locale: Locale, model: GoalsViewModel) {
    val confirmation = state.confirmation
    val payment = state.payment
    val editor = state.editor
    val details = state.details
    when {
        confirmation != null -> ConfirmGoalAction(confirmation, state, locale, model)
        payment != null -> GoalPaymentDialog(payment, state, locale, model)
        editor != null -> GoalEditorDialog(editor, state, locale, model)
        details != null -> GoalDetailsDialog(details, state, locale, model)
    }
}

@Composable
private fun GoalDetailsDialog(details: GoalDetails, state: GoalsState, locale: Locale, model: GoalsViewModel) {
    val goal = details.goal
    GoalDialog(
        title = R.string.goal_details,
        state = state,
        onDismiss = model::dismissDialog,
        footer = {
            TextButton(onClick = model::dismissDialog, enabled = !state.busy) {
                Text(stringResource(R.string.tx_close_details))
            }
        },
    ) {
        if (goal == null) {
            if (!state.busy) GoalRetry(R.string.goal_details_error, true, model::reloadDetails)
            return@GoalDialog
        }
        GoalSummary(goal, locale)
        Text(stringResource(R.string.goal_remaining, goalMoney(goal.remaining, goal.currency, locale)))
        if (goal.canEdit) {
            Text(stringResource(R.string.goal_monthly_amount, goalMoney(goal.monthly, goal.currency, locale)))
            Text(stringResource(R.string.goal_recommended_amount, goalMoney(goal.recommended, goal.currency, locale)))
            goal.projected?.let { Text(stringResource(R.string.goal_projected, goalMonth(it, locale))) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (goal.canContribute) {
                Button(onClick = { model.startPayment(goal) }, enabled = !state.busy) {
                    Text(stringResource(R.string.goal_contribute))
                }
            }
            if (goal.canEdit) {
                OutlinedButton(onClick = { model.edit(goal) }, enabled = !state.busy) {
                    Text(stringResource(R.string.goal_edit))
                }
                TextButton(onClick = { model.toggleStatus(goal) }, enabled = !state.busy) {
                    val label = if (goal.status == GoalStatus.PAUSED) R.string.goal_resume else R.string.goal_pause
                    Text(stringResource(label))
                }
                TextButton(
                    onClick = { model.confirm(GoalConfirmation.Cancel(goal)) },
                    enabled = !state.busy,
                ) { Text(stringResource(R.string.goal_cancel), color = MaterialTheme.colorScheme.error) }
            }
        }
        HorizontalDivider()
        Text(stringResource(R.string.goal_history), style = MaterialTheme.typography.titleMedium)
        if (!details.historyError && details.historyPage >= 0 && details.history.isEmpty()) {
            Text(stringResource(R.string.goal_history_empty))
        }
        val refunded = details.refundedIds
        details.history.forEach { contribution ->
            ContributionRow(
                contribution = contribution,
                currency = goal.currency,
                accountName = state.accounts?.find { it.id == contribution.accountId }?.name,
                refunded = contribution.id in refunded,
                locale = locale,
                enabled = !state.busy,
                onRefund = { model.confirm(GoalConfirmation.Refund(goal, contribution)) },
            )
            HorizontalDivider()
        }
        if (details.historyError) {
            GoalRetry(R.string.goal_history_error, !state.busy, model::loadMoreHistory)
        } else if (details.historyPage + 1 < details.historyTotalPages) {
            TextButton(onClick = model::loadMoreHistory, enabled = !state.busy) {
                Text(stringResource(R.string.goal_more_history))
            }
        }
    }
}

@Composable
private fun ContributionRow(
    contribution: GoalContribution,
    currency: String,
    accountName: String?,
    refunded: Boolean,
    locale: Locale,
    enabled: Boolean,
    onRefund: () -> Unit,
) {
    val isRefund = contribution.type == GoalContributionType.REFUND
    val date = contribution.date.atZoneSameInstant(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale))
    val label = when {
        isRefund -> R.string.goal_return_label
        refunded -> R.string.goal_returned
        else -> R.string.goal_payment_label
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(label, goalMoney(contribution.amount, currency, locale)),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            if (accountName == null) date else stringResource(R.string.goal_history_account, accountName, date),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (!isRefund) contribution.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (!isRefund && !refunded) {
            TextButton(onClick = onRefund, enabled = enabled) {
                Text(stringResource(R.string.goal_refund))
            }
        }
    }
}

@Composable
private fun ConfirmGoalAction(
    action: GoalConfirmation,
    state: GoalsState,
    locale: Locale,
    model: GoalsViewModel,
) {
    val title: Int
    val message: String
    when (action) {
        is GoalConfirmation.Cancel -> {
            title = R.string.goal_cancel
            message = stringResource(R.string.goal_cancel_confirm, action.goal.name)
        }
        is GoalConfirmation.Refund -> {
            title = R.string.goal_refund
            message = stringResource(
                R.string.goal_refund_confirm,
                goalMoney(action.contribution.amount, action.goal.currency, locale),
            )
        }
    }
    AlertDialog(
        onDismissRequest = model::dismissDialog,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message)
                state.error?.let { GoalError(it) }
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = model::applyConfirmation, enabled = !state.busy) {
                Text(stringResource(title), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = model::dismissDialog, enabled = !state.busy) {
                Text(stringResource(R.string.navigate_back))
            }
        },
    )
}

@Composable
internal fun GoalDialog(
    @StringRes title: Int,
    state: GoalsState,
    onDismiss: () -> Unit,
    footer: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
                state.error?.let { GoalError(it) }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) { footer() }
            }
        }
    }
}
