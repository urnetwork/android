package com.bringyour.network.ui.burner.spam

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBlock
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.settings.disclosures.DisclosureDetail
import com.bringyour.network.ui.settings.disclosures.DisclosurePane
import com.bringyour.network.ui.settings.disclosures.DisclosuresActions
import com.bringyour.network.ui.settings.disclosures.DisclosuresViewModel
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class SpamViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val spam = sidecarPage(
        host, access, { sidecar, api -> sidecar.openMailSpamViewController(api) }, ::mailSpamController,
        isLoading = { it.read.isLoading },
    )
}

/** What Spam asks for. */
internal interface SpamActions {
    fun refresh() = Unit
    fun choose(id: String) = Unit

    /** Also that the person has read what a report sends. */
    fun setReports(on: Boolean) = Unit
    fun setProviderReports(on: Boolean) = Unit
    fun clearError() = Unit
}

/** Mail tools > Spam (B18): the model that reads new mail beside the filter, and who is told of what is marked as spam. */
@Composable
internal fun SpamScreen(viewModel: SpamViewModel, onBack: () -> Unit, openModels: () -> Unit) {
    val page = viewModel.spam
    val host by viewModel.hostState.collectAsState()
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : SpamActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun choose(id: String) {
                page.controller?.choose(id)
            }

            override fun setReports(on: Boolean) {
                page.controller?.setReports(on)
            }

            override fun setProviderReports(on: Boolean) {
                page.controller?.setProviderReports(on)
            }

            override fun clearError() {
                page.controller?.clearError()
            }
        }
    }
    val disclosureId = if (ui?.refusedId == Sdk.SidecarMailSpamDisclosure) ui.disclosureId else ""
    SpamFrame(
        ui, host, actions, onBack, openModels,
        disclosure = if (ui == null || disclosureId.isEmpty()) null else {
            { SpamDisclosure(disclosureId, host, onAccepted = { actions.choose(ui.refusedModelId) }, onClose = actions::clearError) }
        },
    )
}

/** Spam, drawn from state alone, with the [disclosure] that a model waits for beside it or over it. */
@Composable
internal fun SpamFrame(
    ui: SpamUi?,
    host: SidecarHostState,
    actions: SpamActions,
    onBack: () -> Unit,
    openModels: () -> Unit = {},
    disclosure: (@Composable () -> Unit)? = null,
) {
    var asking by rememberSaveable { mutableStateOf("") }
    KitPanes(detail = disclosure, onCloseDetail = actions::clearError) {
        val read = ui?.read ?: pageReadOf(host)
        val failed = stringResource(R.string.load_failed)
        val words = pageWords(read, host, empty = failed, failed = failed)
        val modelTitle = stringResource(R.string.burner_spam_model)
        val modelLine = stringResource(R.string.burner_spam_model_line)
        KitScreen(title = stringResource(R.string.burner_spam_title), onBack = onBack) {
            KitColumn {
                if (!ui?.errorId.isNullOrEmpty()) {
                    block("error") {
                        KitMessage(
                            stringResource(if (ui?.errorId == Sdk.SidecarMailSpamErrorOffline) R.string.burner_spam_offline else R.string.burner_spam_failed),
                            action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError),
                            inCard = true,
                        )
                    }
                }
                read(read.shown, words, onRetry = actions::refresh) {
                    if (ui == null) return@read
                    title(modelTitle, key = "model")
                    note(modelLine, key = "model-line")
                    group("choices") {
                        for (choice in ui.choices) SpamChoiceRow(choice, ui, onChoose = { if (choice.asks) asking = choice.id else actions.choose(choice.id) }, openModels)
                    }
                    if (ui.hasReports) reports(ui, actions)
                }
            }
        }
    }
    ui?.choices?.firstOrNull { it.asks && it.id == asking && it.canChoose }?.let { choice ->
        KitConfirm(
            title = stringResource(R.string.burner_spam_model_ask_title, pageName(choice.modelName)),
            body = listOfNotNull(kindLine(choice), stringResource(R.string.burner_spam_model_ask_line)).joinToString("\n\n"),
            confirm = KitAction(stringResource(R.string.burner_spam_model_use)) {
                asking = ""
                actions.choose(choice.id)
            },
            onDismiss = { asking = "" },
        )
    }
}

/** A model that isn't this device's gets the person's mail, so it is asked about first. */
private val SpamChoice.asks: Boolean get() = kindId != Sdk.SidecarMailSpamKindFilter && kindId != Sdk.SidecarMailSpamKindDevice

@Composable
private fun SpamChoiceRow(choice: SpamChoice, ui: SpamUi, onChoose: () -> Unit, openModels: () -> Unit) {
    val name = when (choice.kindId) {
        Sdk.SidecarMailSpamKindFilter -> stringResource(R.string.burner_spam_model_filter)
        Sdk.SidecarMailSpamKindDevice -> kitFacts(stringResource(R.string.burner_spam_model_device), choice.modelName.takeIf { it.isNotEmpty() }).orEmpty()
        else -> pageName(choice.modelName)
    }
    val refused = if (choice.id == ui.refusedModelId) spamWhy(ui.refusedId) else null
    val why = listOfNotNull(spamWhy(choice.notHereId), refused).distinct().map { stringResource(it) }
    KitRow(
        title = name,
        supporting = (listOfNotNull(kindLine(choice)) + why).joinToString("\n").ifEmpty { null },
        supportingTone = if (refused == null) KitTone.Neutral else KitTone.Danger,
        end = KitEnd.Choice(choice.selected, busy = choice.working || ui.choices.any { it.working } && !choice.selected && choice.notHereId.isEmpty()),
        pill = tierPill(choice.tierId),
        // the chosen one is as available as the others
        enabled = choice.canChoose || choice.selected,
        onClick = onChoose,
    )
    if (choice.canGetModel) KitRow(stringResource(R.string.burner_rule_get_model), end = KitEnd.Go(), onClick = openModels)
}

/** Who can read what the model gets, null for the filter, which is no model. */
@Composable
private fun kindLine(choice: SpamChoice): String? = when (choice.kindId) {
    Sdk.SidecarMailSpamKindFilter -> null
    Sdk.SidecarMailSpamKindDevice -> stringResource(R.string.burner_spam_model_device_line)
    Sdk.SidecarMailSpamKindSealed -> stringResource(R.string.burner_spam_model_sealed_line)
    Sdk.SidecarMailSpamKindKey -> stringResource(R.string.burner_spam_model_key_line, pageName(choice.providerName))
    // a kind that this build doesn't know promises nothing
    else -> stringResource(R.string.burner_spam_model_provider_line, pageName(choice.providerName))
}

/** URnetwork is told of spam that it carried, once the person has read what that sends; a sender's provider by a mail that they approve. */
private fun KitColumnScope.reports(ui: SpamUi, actions: SpamActions) {
    group("reports") {
        KitRow(
            stringResource(R.string.burner_spam_report),
            end = KitEnd.Switch(ui.reports, actions::setReports, busy = ui.choices.any { it.working }),
            enabled = ui.canSetReports,
        )
    }
    block("reports-notice", KitBlock.Note) { KitNote(stringResource(R.string.burner_spam_report_notice)) }
    if (ui.reportsWait) {
        block("agree") {
            KitNote(stringResource(R.string.burner_spam_report_wait))
            KitButton(KitAction(stringResource(R.string.burner_spam_report_agree), enabled = ui.canSetReports) { actions.setReports(true) }, KitWeight.Secondary)
        }
    }
    group("provider-reports") {
        KitRow(
            stringResource(R.string.burner_spam_report_provider),
            supporting = stringResource(R.string.burner_spam_report_provider_line),
            end = KitEnd.Switch(ui.providerReports, actions::setProviderReports, busy = ui.choices.any { it.working }),
            enabled = ui.canSetReports,
        )
    }
    block("reports-tap", KitBlock.Note) { KitNote(stringResource(R.string.burner_spam_report_tap)) }
}

/** What the person accepts first, whole. The model is asked for again once they did, and only then. */
@Composable
private fun SpamDisclosure(id: String, host: SidecarHostState, onAccepted: () -> Unit, onClose: () -> Unit, viewModel: DisclosuresViewModel = hiltViewModel()) {
    val page = viewModel.disclosures
    val ui = page.shown()
    LaunchedEffect(page.holder, id) { page.controller?.openDisclosure(id) }
    val detail = ui?.detail?.takeIf { it.text.id == id }
    // one that was accepted before asks for nothing here, else a refusal would ask for the model for ever
    var needed by remember(id) { mutableStateOf(false) }
    val accepted = detail?.standingId == Sdk.SidecarDisclosureAcknowledged
    LaunchedEffect(detail != null, accepted) {
        if (detail != null && !accepted) needed = true
        if (accepted && needed) onAccepted()
    }
    if (detail == null) {
        val read = ui?.read ?: pageReadOf(host)
        val failed = stringResource(R.string.disclosures_failed)
        val words = pageWords(read, host, empty = failed, failed = failed)
        KitScreen(title = stringResource(R.string.disclosures_title), onBack = onClose) {
            KitColumn { read(read.shown, words, onRetry = { page.controller?.refresh() }) {} }
        }
        return
    }
    val actions = remember(viewModel, onClose) {
        object : DisclosuresActions {
            override fun closeDetail() = onClose()
            override fun acknowledge(detail: DisclosureDetail) {
                page.controller?.acknowledge(detail.version)
            }
        }
    }
    DisclosurePane(detail, ui.noticeId, actions)
}
