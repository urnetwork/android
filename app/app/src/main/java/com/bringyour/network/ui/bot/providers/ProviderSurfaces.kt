package com.bringyour.network.ui.bot.providers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.sdk.Sdk
import java.util.Locale

/** The app's one inbox, null in a preview or a screenshot. */
@Composable
private fun providerInbox(): ProviderInbox? =
    (LocalContext.current.applicationContext as? MainApplication)?.providerInbox

/** Settings' way to T60, while there is a page to open. */
@Composable
internal fun ProviderSettingsRow(content: @Composable (() -> Unit) -> Unit) {
    val inbox = providerInbox() ?: return
    if (inbox.ui != null) content { inbox.show(null) }
}

/**
 * The providers on another page: what waits on the person, and with
 * [needsYouOnly] nothing else. T7 also gets the way to T60 and the providers
 * that went past a budget since they were kept.
 */
@Composable
internal fun ProviderCards(needsYouOnly: Boolean = false) {
    val inbox = providerInbox() ?: return
    val ui = inbox.ui ?: return
    ProviderCards(ui, needsYouOnly, inbox::show) { provider, answer ->
        inbox.show(provider)
        inbox.actions.ask(provider, answer)
    }
}

/** Whether [ProviderCards] has anything to show on T7. */
@Composable
internal fun hasProviders(): Boolean = providerInbox()?.ui?.rows?.isNotEmpty() == true

/** [ProviderCards] over its values. */
@Composable
internal fun ProviderCards(ui: ProvidersUi, needsYouOnly: Boolean, open: (String?) -> Unit, ask: (String, String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        ui.rows.filter { it.question && ui.canAnswer }.forEach { row ->
            ProviderQuestion(row, ask, KitAction(stringResource(R.string.burner_details)) { open(row.key) })
        }
        if (needsYouOnly) return@Column
        val told = ui.rows.filter { (it.question && !ui.canAnswer) || 0 < it.sinceAnswerCount }
        // no provider is known of yet, or none ever answered for the network
        if (told.isEmpty() && ui.rows.isEmpty()) return@Column
        KitGroup {
            told.forEach { row ->
                KitRow(
                    title = row.name,
                    pill = tierPill(row.tierId),
                    supporting = if (row.question) {
                        stringResource(R.string.overrun_asked, row.name)
                    } else {
                        stringResource(R.string.overrun_since, stringResource(R.string.overrun_kept), row.sinceAnswerCount)
                    },
                    end = KitEnd.Go(),
                    onClick = { open(row.key) },
                )
            }
            KitRow(stringResource(R.string.overrun_title), end = KitEnd.Go(), onClick = { open(null) })
        }
    }
}

/**
 * A provider that waits for an answer: what happened, and the two answers.
 * Keep using is taken at once. A stop first names what it changes.
 */
@Composable
internal fun ProviderQuestion(row: ProviderUi, ask: (String, String) -> Unit, more: KitAction? = null) {
    val locale = Locale.getDefault()
    KitAttention(
        title = stringResource(
            if (row.state == Sdk.SidecarModelProviderPaused) R.string.overrun_pause_title else R.string.overrun_title_admin, row.name,
        ),
        body = kitFacts(
            row.latest?.let { call ->
                val (budget, _) = overrunBudgetWords(call.budget)
                stringResource(
                    R.string.overrun_notice,
                    kitMoney(call.nanoUsd, KitMoney.Exact, locale),
                    overrunBudgetName(call) ?: stringResource(budget),
                    kitMoney(call.leftNanoUsd, KitMoney.Exact, locale),
                )
            },
            if (row.stopUnknown) stringResource(R.string.overrun_stop_unknown) else null,
        ),
        actions = listOfNotNull(
            if (row.canKeep) KitAction(stringResource(R.string.overrun_keep), enabled = !row.sending) { ask(row.key, Sdk.SidecarModelProviderKeep) } else null,
            if (row.canStop) KitAction(stringResource(R.string.overrun_stop), enabled = !row.sending) { ask(row.key, Sdk.SidecarModelProviderStop) } else null,
            more,
        ),
    )
}

/** T60 over whatever page the person was on, which stays as it was. */
@Composable
internal fun ProviderDialog(inbox: ProviderInbox) {
    if (!inbox.pageShown) return
    val ui = inbox.ui ?: return
    Dialog(onDismissRequest = inbox::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ProviderScreen(ui, inbox.actions, inbox::dismiss)
    }
}
