package com.bringyour.network.ui.bot.providers

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun ProviderScreen(
    pages: ProviderPages,
    focus: String?,
    onBack: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                Text(stringResource(R.string.overrun_title), style = MaterialTheme.typography.titleLarge)
            }
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (val page = pages.page) {
                    ProviderPage.Loading -> Text(stringResource(R.string.loading))
                    ProviderPage.Unavailable -> RetryRead(pages)
                    is ProviderPage.Current -> {
                        val data = page.review
                        ResultLine(page)
                        for (row in data.ordered().sortedByDescending { it.id == focus }) {
                            ProviderCard(pages, page, row, null)
                        }
                        if (data.access == ProviderAccess.MEMBER) Text(stringResource(R.string.overrun_admins))
                        if (data.verifiedHardware.isNotEmpty()) {
                            Text(stringResource(R.string.overrun_hardware), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.overrun_never))
                            for (verified in data.verifiedHardware) Text(verified)
                        }
                    }
                }
            }
        }
    }
}

/** Reused at the top of T7 and in Needs you. A member's call line never becomes a decision. */
@Composable
internal fun BalanceOverruns(
    pages: ProviderPages,
    openProviders: (String?) -> Unit,
    needsYouOnly: Boolean = false,
) {
    when (val page = pages.page) {
        ProviderPage.Loading -> Unit
        ProviderPage.Unavailable -> RetryRead(pages)
        is ProviderPage.Current -> {
            ResultLine(page)
            for (row in page.review.pending()) ProviderCard(pages, page, row, openProviders)
            if (!needsYouOnly) {
                for (row in page.review.ordered()) {
                    if (row in page.review.pending()) continue
                    if (row.state == ProviderState.KEPT && row.sinceAnswer > 0) {
                        TextButton(onClick = { openProviders(row.id) }) {
                            Text(stringResource(R.string.overrun_since, row.name, row.sinceAnswer))
                        }
                    }
                    for (charge in row.charges) {
                        ChargeLine(row.name, charge, page.review.access, Modifier.clickable { openProviders(row.id) })
                    }
                }
                TextButton(onClick = { openProviders(null) }) { Text(stringResource(R.string.overrun_title)) }
            }
        }
    }
}

@Composable
private fun RetryRead(pages: ProviderPages) {
    Text(stringResource(R.string.sidecar_state_unavailable))
    TextButton(onClick = pages::refresh) { Text(stringResource(R.string.try_again)) }
}

@Composable
private fun ResultLine(page: ProviderPage.Current) {
    when (page.result) {
        ProviderOutcome.REFUSED -> Text(stringResource(R.string.overrun_changed))
        ProviderOutcome.ALREADY_ANSWERED -> Text(stringResource(R.string.overrun_answered))
        else -> Unit
    }
}

@Composable
private fun ProviderCard(
    pages: ProviderPages,
    page: ProviderPage.Current,
    row: DirectProvider,
    open: ((String?) -> Unit)?,
) {
    val access = page.review.access
    val canDecide = access != ProviderAccess.MEMBER
    val money = providerMoney(row.totalOverNanoUsd, Locale.getDefault())
    var preview by remember(page, row) { mutableStateOf<ProviderDecision?>(null) }
    val modifier = if (open == null) Modifier else Modifier.clickable { open(row.id) }
    Card(Modifier.fillMaxWidth()) {
        Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                when {
                    row.state == ProviderState.PAUSED -> stringResource(R.string.overrun_pause_title, row.name)
                    row.question -> stringResource(R.string.overrun_title_admin, row.name)
                    else -> row.name
                },
                style = MaterialTheme.typography.titleMedium,
            )
            val state = when (row.state) {
                ProviderState.PAUSED -> R.string.overrun_paused
                ProviderState.KEPT -> R.string.overrun_kept
                ProviderState.STOPPED -> R.string.bot_run_stopped
                ProviderState.IN_USE -> R.string.overrun_active
            }
            Text(stringResource(state))
            row.answered?.let { answer ->
                val date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
                    .withZone(ZoneId.systemDefault()).format(answer.at)
                Text(listOfNotNull(answer.by, date).joinToString(" · "))
            }
            if (canDecide) {
                Text(stringResource(R.string.overrun_total, row.count, money))
                for (charge in row.charges) ChargeLine(row.name, charge, access)
                if (row.question) {
                    Text(stringResource(R.string.overrun_question, row.name))
                    Text(stringResource(R.string.overrun_effects, row.name))
                }
                for (option in row.choices(access)) {
                    TextButton(onClick = { preview = ProviderDecision(page.review, row, option) }) {
                        Text(stringResource(choiceLabel(option)))
                    }
                }
            }
        }
    }
    val requested = page.stop?.takeIf { open == null && it.row == row }
    (requested ?: preview)?.let { decision ->
        val dismiss: () -> Unit = {
            if (requested != null) page.dismissStop()
            preview = null
        }
        FoldSafeAlertDialog(
            onDismissRequest = dismiss,
            title = { Text(row.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (decision.choice == ProviderChoice.STOP) {
                        Text(stringResource(R.string.overrun_effects, row.name))
                        for (move in checkNotNull(row.impact).moves) {
                            val target = move.destination
                            Text(
                                if (target == null) stringResource(R.string.overrun_stops, move.model)
                                else stringResource(R.string.overrun_moves, move.model, target),
                            )
                        }
                    } else {
                        Text(stringResource(choiceLabel(decision.choice)) + " · " + row.name)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    dismiss()
                    pages.answer(page, decision)
                }) { Text(stringResource(choiceLabel(decision.choice))) }
            },
            dismissButton = {
                TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@StringRes
private fun choiceLabel(choice: ProviderChoice): Int = when (choice) {
    ProviderChoice.STOP -> R.string.overrun_stop
    ProviderChoice.KEEP -> R.string.overrun_keep
    ProviderChoice.RESUME -> R.string.overrun_resume
}

@Composable
private fun ChargeLine(
    provider: String,
    call: ChargeOverrun,
    access: ProviderAccess,
    modifier: Modifier = Modifier,
) {
    val locale = Locale.getDefault()
    val budget = when {
        access == ProviderAccess.PERSONAL -> stringResource(R.string.overrun_yours)
        else -> bindingBudget(call)
    }
    Column(modifier.fillMaxWidth()) {
        Text(stringResource(
            R.string.overrun_charged, provider, providerMoney(call.chargedNanoUsd, locale),
            providerMoney(call.overNanoUsd, locale), budget,
        ))
        if (call.declared.isNotEmpty() && call.served != call.declared) {
            Text(stringResource(R.string.overrun_served, call.served, call.declared))
        } else {
            Text(call.served)
        }
        if (access == ProviderAccess.MEMBER) Text(stringResource(R.string.overrun_asked, provider))
    }
}

@Composable
private fun bindingBudget(call: ChargeOverrun): String {
    if (call.budget.isEmpty()) return stringResource(R.string.overrun_reservation)
    val period = if (call.budget.endsWith("_day")) R.string.overrun_daily else R.string.overrun_monthly
    val label = when (call.budget.substringBefore('_')) {
        "agent" -> call.agent ?: stringResource(R.string.overrun_agent)
        "device" -> stringResource(R.string.device)
        "tagged" -> stringResource(R.string.overrun_tagged)
        "ceiling" -> stringResource(R.string.overrun_ceiling)
        else -> stringResource(R.string.overrun_policy)
    }
    return label + " · " + stringResource(period)
}
