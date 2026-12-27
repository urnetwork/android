package com.bringyour.network.ui.settings.assistants

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.lastingapprovals.LastingApproval
import com.bringyour.network.ui.settings.lastingapprovals.lastingApproved
import com.bringyour.network.ui.settings.lastingapprovals.lastingBlocked
import com.bringyour.network.ui.settings.lastingapprovals.lastingOutcome
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk
import java.util.Date

internal interface AssistantsActions {
    fun refresh() = Unit
    fun askTurnOn() = Unit
    fun askTurnOff() = Unit
    fun connect() = Unit
    fun askRemove(key: String) = Unit
    fun confirm(revision: String) = Unit
    fun cancelReview() = Unit
    fun dismissNotice() = Unit
}

/** Settings > Agents > Assistants. Every rule, count and order is the sdk's. */
@Composable
internal fun AssistantsScreen(viewModel: AssistantsViewModel, onBack: () -> Unit, openApprovals: () -> Unit) {
    val page = viewModel.page
    val actions = remember(page) {
        object : AssistantsActions {
            override fun refresh() { page.controller?.refresh() }
            override fun askTurnOn() { page.controller?.askTurnOn() }
            override fun askTurnOff() { page.controller?.askTurnOff() }
            override fun connect() { page.controller?.connect() }
            override fun askRemove(key: String) { page.controller?.askRemove(key) }
            override fun confirm(revision: String) { page.controller?.confirm(revision) }
            override fun cancelReview() { page.controller?.cancelReview() }
            override fun dismissNotice() { page.controller?.dismissNotice() }
        }
    }
    val host = viewModel.hostState.now()
    AssistantsPage(page.shown() ?: AssistantsUi(pageReadOf(host)), host, actions, onBack, openApprovals)
}

/** The page from state alone: the list, the assistant that is open beside or over it, and the question. */
@Composable
internal fun AssistantsPage(ui: AssistantsUi, host: SidecarHostState, actions: AssistantsActions, onBack: () -> Unit, openApprovals: () -> Unit) {
    var openKey by rememberSaveable { mutableStateOf("") }
    val open = ui.assistants.firstOrNull { it.approval.key == openKey }
    // one that was removed, here or on another device, takes its page with it
    val gone = openKey.isNotEmpty() && open == null && !ui.assistantsUnread && ui.read.shown.body == KitBody.Content
    LaunchedEffect(gone) { if (gone) openKey = "" }
    KitPanes(
        detail = if (open == null) null else ({ AssistantFrame(open, actions) { openKey = "" } }),
        onCloseDetail = { openKey = "" },
        list = { AssistantsFrame(ui, host, openKey, actions, onBack, openApprovals) { openKey = it } },
    )
    ui.review?.let { AssistantsQuestion(it, actions) }
}

@Composable
private fun AssistantsFrame(
    ui: AssistantsUi,
    host: SidecarHostState,
    openKey: String,
    actions: AssistantsActions,
    onBack: () -> Unit,
    openApprovals: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val text = assistantsText()
    val words = pageWords(ui.read, host, empty = text.unread, failed = text.unread)
    val notice = ui.notice?.let { assistantsNotice(it) }
    KitScreen(title = stringResource(R.string.assistants_title), onBack = onBack) {
        KitColumn {
            note(text.note, "note")
            if (notice != null) {
                block("notice") {
                    KitMessage(notice, action = KitAction(stringResource(R.string.got_it), onClick = actions::dismissNotice), inCard = true)
                }
            }
            read(ui.read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                here(ui, text, actions, openApprovals)
                if (ui.computersUnread) {
                    title(text.computers)
                    note(text.computersUnread, "computers:unread")
                } else if (ui.computers.isNotEmpty()) {
                    title(text.computers)
                    rows(ui.computers, { "computer:" + it.deviceId }) { ComputerRow(it) }
                    note(text.awake, "computers:awake")
                }
                title(text.list)
                when {
                    ui.assistantsUnread -> note(text.unread, "list:unread")
                    ui.assistants.isEmpty() -> note(text.empty, "list:empty")
                    else -> rows(ui.assistants, { "assistant:" + it.approval.key }) { assistant ->
                        AssistantRow(assistant.approval, assistant.approval.key == openKey) { onOpen(assistant.approval.key) }
                    }
                }
            }
        }
    }
}

/** The list's words, read before its column is laid out. */
private class AssistantsText(
    val note: String,
    val here: String,
    val computers: String,
    val computersUnread: String,
    val awake: String,
    val list: String,
    val empty: String,
    val unread: String,
)

@Composable
private fun assistantsText() = AssistantsText(
    note = stringResource(R.string.assistants_note),
    here = stringResource(R.string.assistants_here),
    computers = stringResource(R.string.assistants_computers),
    computersUnread = stringResource(R.string.assistants_computers_unread),
    awake = stringResource(R.string.assistants_awake),
    list = stringResource(R.string.assistants_list),
    empty = stringResource(R.string.assistants_empty),
    unread = stringResource(R.string.assistants_list_unread),
)

/** This device: how it stands, its address, and what may be done. */
private fun KitColumnScope.here(ui: AssistantsUi, text: AssistantsText, actions: AssistantsActions, openApprovals: () -> Unit) {
    val here = ui.here
    title(text.here)
    group("here") {
        KitRow(title = assistantsHereLine(here), titleLines = KIT_WHOLE)
        if (0 < here.waitingCount) {
            KitRow(
                pluralStringResource(R.plurals.assistants_waiting, here.waitingCount.toInt(), here.waitingCount.toInt()),
                titleLines = KIT_WHOLE, end = KitEnd.Go(), onClick = openApprovals,
            )
        }
    }
    if (here.address.isNotEmpty()) {
        block("here:address") { AddressBlock(here.address) }
        note(text.awake, "here:awake")
    }
    if (!here.canConnect && !here.canTurnOff && !here.canTurnOn) return
    block("here:acts") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            if (here.canConnect) ActButton(ui, R.string.assistants_connect, Sdk.SidecarAssistantsActConnect, KitWeight.Primary, actions::connect)
            if (here.canTurnOff) ActButton(ui, R.string.assistants_turn_off, Sdk.SidecarAssistantsActTurnOff, KitWeight.Secondary, actions::askTurnOff)
            if (here.canTurnOn) ActButton(ui, R.string.assistants_turn_on, Sdk.SidecarAssistantsActTurnOn, KitWeight.Primary, actions::askTurnOn)
        }
    }
}

@Composable
private fun ActButton(ui: AssistantsUi, @StringRes label: Int, actId: String, weight: KitWeight, onPress: () -> Unit) =
    KitButton(KitAction(stringResource(label), onClick = onPress), weight, fill = true, busy = ui.actId == actId)

@Composable
internal fun assistantsHereLine(here: AssistantsHere): String = when (here.stateId) {
    Sdk.SidecarAssistantsOff -> stringResource(R.string.assistants_off)
    Sdk.SidecarAssistantsConnecting -> stringResource(R.string.assistants_connecting)
    Sdk.SidecarAssistantsOn -> stringResource(R.string.assistants_on)
    Sdk.SidecarAssistantsTaking ->
        stringResource(R.string.assistants_taking, DateFormat.getTimeFormat(LocalContext.current).format(Date(here.windowEndMillis)))
    Sdk.SidecarAssistantsUnread -> stringResource(R.string.assistants_unread)
    else -> stringResource(
        when (here.refusalId) {
            Sdk.SidecarAssistantsRefusedPhone -> R.string.assistants_refused_phone
            Sdk.SidecarAssistantsRefusedPage -> R.string.assistants_refused_page
            Sdk.SidecarAssistantsRefusedEnclave -> R.string.assistants_refused_enclave
            Sdk.SidecarAssistantsRefusedNetwork -> R.string.assistants_refused_network
            Sdk.SidecarAssistantsRefusedApp -> R.string.assistants_refused_app
            else -> R.string.assistants_refused_device
        },
    )
}

/** What the person gives the assistant: whole, with Copy. */
@Composable
private fun AddressBlock(address: String) {
    val copy = rememberKitCopy()
    val label = stringResource(R.string.assistants_address)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        KitText(label, KitType.detail, TextMuted, Modifier.padding(horizontal = KitSpace.edge))
        KitCode(address)
        KitButton(KitAction(stringResource(R.string.copy)) { copy(label, address, sensitive = false) }, KitWeight.Text)
    }
}

@Composable
private fun ComputerRow(computer: AssistantsComputer) {
    val copy = rememberKitCopy()
    val label = stringResource(R.string.assistants_address)
    KitRow(
        title = if (computer.name.isEmpty()) stringResource(R.string.remote_harnesses_unnamed) else pageName(computer.name),
        supporting = pageAddress(computer.address),
        end = KitEnd.Act(KitAction(stringResource(R.string.copy)) { copy(label, computer.address, sensitive = false) }),
    )
}

@Composable
private fun AssistantRow(assistant: LastingApproval, selected: Boolean, onOpen: () -> Unit) = KitRow(
    title = pageName(assistant.name),
    titleLines = 2,
    supporting = listOfNotNull(
        kitFacts(assistantThrough(assistant), assistantUntil(assistant)),
        if (assistant.outcomeId.isEmpty()) null else lastingOutcome(assistant.outcomeId, assistant),
    ).joinToString("\n"),
    end = if (assistant.takingBack) KitEnd.Busy(stringResource(R.string.assistants_remove)) else KitEnd.Go(),
    selected = selected,
    onClick = onOpen,
)

@Composable
private fun assistantThrough(assistant: LastingApproval): String? =
    assistant.deviceName.ifEmpty { null }?.let { stringResource(R.string.assistants_through, pageName(it)) }

@Composable
private fun assistantUntil(assistant: LastingApproval): String? =
    if (assistant.expiresAtMillis == 0L) null else stringResource(R.string.assistants_until, pageDate(assistant.expiresAtMillis, time = true))

/** One assistant: what it calls itself, what it may do, through which computer and until when, and Remove. */
@Composable
internal fun AssistantFrame(assistant: Assistant, actions: AssistantsActions, onBack: () -> Unit) {
    val approval = assistant.approval
    val facts = listOfNotNull(
        assistant.site.ifEmpty { null }?.let { KitFact(stringResource(R.string.approval_field_assistant_site), pageAddress(it)) },
        KitFact(stringResource(R.string.approval_field_assistant_reads), assistantReads(assistant)),
        KitFact(
            stringResource(R.string.approval_field_assistant_changes),
            stringResource(if (assistant.mayChange) R.string.approval_word_assistant_also_changes else R.string.approval_word_assistant_reads_only),
        ),
    )
    val lines = listOfNotNull(assistantThrough(approval), assistantUntil(approval)) + lastingApproved(approval)
    val ownName = stringResource(R.string.assistants_own_name)
    val outcome = if (approval.outcomeId.isEmpty()) null else lastingOutcome(approval.outcomeId, approval)
    val remove = stringResource(R.string.assistants_remove)
    // the words of a refusal can be those of the block: once is enough
    val blocked = if (approval.canTakeBack || approval.takingBack || approval.blockedId.isEmpty()) null else lastingBlocked(approval).takeIf { it != outcome }
    KitScreen(title = pageName(approval.name), onBack = onBack) {
        KitColumn {
            note(ownName, "own-name")
            group("assistant") {
                KitFacts(facts)
                lines.forEach { KitRow(title = it, titleLines = KIT_WHOLE) }
            }
            if (outcome != null) block("outcome") { KitMessage(outcome, inCard = true) }
            if (approval.canTakeBack || approval.takingBack) {
                block("remove") {
                    KitButton(
                        KitAction(remove, danger = true, enabled = !approval.takingBack) { actions.askRemove(approval.key) },
                        KitWeight.Secondary,
                        busy = approval.takingBack,
                    )
                }
            }
            if (blocked != null) note(blocked, "blocked")
        }
    }
}

@Composable
private fun assistantReads(assistant: Assistant): String = listOfNotNull(
    if (assistant.readsFiles) stringResource(R.string.approval_word_assistant_files) else null,
    if (assistant.readsMail) stringResource(R.string.approval_word_assistant_mail) else null,
    if (assistant.readsSessions) stringResource(R.string.approval_word_assistant_sessions) else null,
    if (assistant.readsNetwork) stringResource(R.string.approval_word_assistant_network) else null,
).ifEmpty { listOf(stringResource(R.string.none)) }.joinToString("\n")

/** The question before an act. One that this app doesn't know has no words, so it asks nothing. */
@Composable
private fun AssistantsQuestion(review: AssistantsReview, actions: AssistantsActions) {
    val (title, body, label) = when (review.actId) {
        Sdk.SidecarAssistantsActTurnOn -> Triple(
            stringResource(R.string.assistants_turn_on_ask), stringResource(R.string.assistants_turn_on_body), stringResource(R.string.assistants_turn_on),
        )
        Sdk.SidecarAssistantsActTurnOff -> Triple(
            stringResource(R.string.assistants_turn_off_ask),
            if (review.assistantCount == 0L) stringResource(R.string.assistants_turn_off_none) else {
                pluralStringResource(R.plurals.assistants_turn_off_body, review.assistantCount.toInt(), review.assistantCount.toInt())
            },
            stringResource(R.string.assistants_turn_off),
        )
        Sdk.SidecarAssistantsActRemove -> Triple(
            stringResource(R.string.assistants_remove_ask, pageName(review.assistantName)),
            stringResource(R.string.assistants_remove_body), stringResource(R.string.assistants_remove),
        )
        else -> return
    }
    KitConfirm(
        title = title,
        body = body,
        confirm = KitAction(label, danger = review.actId != Sdk.SidecarAssistantsActTurnOn) { actions.confirm(review.revision) },
        onDismiss = actions::cancelReview,
    )
}

@Composable
internal fun assistantsNotice(notice: AssistantsNotice): String = when (notice.id) {
    Sdk.SidecarAssistantsNoticeTurnedOff -> stringResource(R.string.assistants_turned_off)
    Sdk.SidecarAssistantsNoticeNotKept -> stringResource(R.string.assistants_not_kept)
    Sdk.SidecarAssistantsNoticeUnanswered -> stringResource(R.string.assistants_unanswered)
    Sdk.SidecarAssistantsNoticeRemove -> kitFacts(
        notice.approval?.name?.ifEmpty { null }?.let { pageName(it) },
        when (notice.outcomeId) {
            Sdk.SidecarStandingOutcomeDone, Sdk.SidecarStandingOutcomeGone -> stringResource(R.string.assistants_removed)
            else -> lastingOutcome(notice.outcomeId, notice.approval)
        },
    ).orEmpty()
    else -> stringResource(R.string.assistants_refused)
}
