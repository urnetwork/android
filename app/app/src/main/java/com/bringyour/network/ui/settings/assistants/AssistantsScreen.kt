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
    fun askTurnOnCloud(key: String) = Unit
    fun askTurnOffCloud(key: String) = Unit
    fun connectCloud(key: String) = Unit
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
            override fun askTurnOnCloud(key: String) { page.controller?.askTurnOnCloud(key) }
            override fun askTurnOffCloud(key: String) { page.controller?.askTurnOffCloud(key) }
            override fun connectCloud(key: String) { page.controller?.connectCloud(key) }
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
                title(text.here)
                serving("here", null, ui.here, ui.actId, text.awake, openApprovals, actions::connect, actions::askTurnOff, actions::askTurnOn)
                if (ui.computersUnread) {
                    title(text.computers)
                    note(text.computersUnread, "computers:unread")
                } else if (ui.computers.isNotEmpty()) {
                    title(text.computers)
                    rows(ui.computers, { "computer:" + it.deviceId }) { ComputerRow(it) }
                    note(text.awake, "computers:awake")
                }
                if (ui.cloudsUnread) {
                    title(text.clouds)
                    note(text.cloudsUnread, "clouds:unread")
                } else if (ui.clouds.isNotEmpty()) {
                    title(text.clouds)
                    for (cloud in ui.clouds) {
                        serving(
                            "cloud:" + cloud.key, cloud.name, cloud.status, cloud.actId, awake = null, openApprovals,
                            onConnect = { actions.connectCloud(cloud.key) },
                            onTurnOff = { actions.askTurnOffCloud(cloud.key) },
                            onTurnOn = { actions.askTurnOnCloud(cloud.key) },
                        )
                    }
                    note(text.cloudsNote, "clouds:note")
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
    val clouds: String,
    val cloudsNote: String,
    val cloudsUnread: String,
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
    clouds = stringResource(R.string.assistants_clouds),
    cloudsNote = stringResource(R.string.assistants_clouds_note),
    cloudsUnread = stringResource(R.string.assistants_clouds_unread),
    list = stringResource(R.string.assistants_list),
    empty = stringResource(R.string.assistants_empty),
    unread = stringResource(R.string.assistants_list_unread),
)

/**
 * One computer as it serves: how it stands, its address, and what may be done. A cloud computer has its [name], and
 * says nothing of being [awake]. Every button is one that the sdk offers now.
 */
private fun KitColumnScope.serving(
    key: String,
    name: String?,
    here: AssistantsHere,
    actId: String,
    awake: String?,
    openApprovals: () -> Unit,
    onConnect: () -> Unit,
    onTurnOff: () -> Unit,
    onTurnOn: () -> Unit,
) {
    group(key) {
        val line = assistantsHereLine(here)
        val asks = here.stateId == Sdk.SidecarAssistantsAsked
        KitRow(
            title = name?.let { computerTitle(it) } ?: line,
            titleLines = KIT_WHOLE,
            supporting = if (name == null) null else line,
            supportingLines = KIT_WHOLE,
            // its request to be turned on waits there
            end = if (asks) KitEnd.Go() else KitEnd.None,
            onClick = if (asks) openApprovals else null,
        )
        if (0 < here.waitingCount) {
            KitRow(
                pluralStringResource(R.plurals.assistants_waiting, here.waitingCount.toInt(), here.waitingCount.toInt()),
                titleLines = KIT_WHOLE, end = KitEnd.Go(), onClick = openApprovals,
            )
        }
    }
    if (here.address.isNotEmpty()) {
        block("$key:address") { AddressBlock(here.address) }
        if (awake != null) note(awake, "$key:awake")
    }
    // the button of the act under way stays, and shows that it works
    val connects = here.canConnect || actId == Sdk.SidecarAssistantsActConnect
    val turnsOff = here.canTurnOff || actId == Sdk.SidecarAssistantsActTurnOff
    val turnsOn = here.canTurnOn || actId == Sdk.SidecarAssistantsActTurnOn
    if (!connects && !turnsOff && !turnsOn) return
    block("$key:acts") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            if (connects) ActButton(R.string.assistants_connect, actId == Sdk.SidecarAssistantsActConnect, KitWeight.Primary, onConnect)
            if (turnsOff) ActButton(R.string.assistants_turn_off, actId == Sdk.SidecarAssistantsActTurnOff, KitWeight.Secondary, onTurnOff)
            if (turnsOn) ActButton(R.string.assistants_turn_on, actId == Sdk.SidecarAssistantsActTurnOn, KitWeight.Primary, onTurnOn)
        }
    }
}

@Composable
private fun computerTitle(name: String): String = if (name.isEmpty()) stringResource(R.string.remote_harnesses_unnamed) else pageName(name)

@Composable
private fun ActButton(@StringRes label: Int, runs: Boolean, weight: KitWeight, onPress: () -> Unit) =
    KitButton(KitAction(stringResource(label), enabled = !runs, onClick = onPress), weight, fill = true, busy = runs)

@Composable
internal fun assistantsHereLine(here: AssistantsHere): String = when (here.stateId) {
    Sdk.SidecarAssistantsOff -> stringResource(R.string.assistants_off)
    Sdk.SidecarAssistantsConnecting -> stringResource(R.string.assistants_connecting)
    Sdk.SidecarAssistantsOn -> stringResource(R.string.assistants_on)
    Sdk.SidecarAssistantsTaking ->
        stringResource(R.string.assistants_taking, DateFormat.getTimeFormat(LocalContext.current).format(Date(here.windowEndMillis)))
    Sdk.SidecarAssistantsUnread -> stringResource(R.string.assistants_unread)
    Sdk.SidecarAssistantsAsked -> stringResource(R.string.assistants_cloud_asked)
    else -> stringResource(
        when (here.refusalId) {
            Sdk.SidecarAssistantsRefusedPhone -> R.string.assistants_refused_phone
            Sdk.SidecarAssistantsRefusedPage -> R.string.assistants_refused_page
            Sdk.SidecarAssistantsRefusedEnclave -> R.string.assistants_refused_enclave
            Sdk.SidecarAssistantsRefusedNetwork -> R.string.assistants_refused_network
            Sdk.SidecarAssistantsRefusedApp -> R.string.assistants_refused_app
            Sdk.SidecarAssistantsRefusedNoInternet -> R.string.assistants_refused_no_internet
            Sdk.SidecarAssistantsRefusedUnreachable -> R.string.assistants_refused_unreachable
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
        title = computerTitle(computer.name),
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

/** The question before an act. One that this app doesn't know, or that warns of what it doesn't, has no words, so it asks nothing. */
@Composable
private fun AssistantsQuestion(review: AssistantsReview, actions: AssistantsActions) {
    // part of the question itself, whose button waits until all of it was on the screen
    val warning = when (review.warningId) {
        "" -> null
        Sdk.SidecarAssistantsWarningCathedral -> stringResource(R.string.assistants_cloud_cathedral)
        else -> return
    }
    val (title, body, label) = when (review.actId) {
        Sdk.SidecarAssistantsActTurnOn -> if (review.cloudName == null) {
            Triple(stringResource(R.string.assistants_turn_on_ask), stringResource(R.string.assistants_turn_on_body), stringResource(R.string.assistants_turn_on))
        } else {
            Triple(
                stringResource(R.string.assistants_cloud_turn_on_ask, computerTitle(review.cloudName)),
                stringResource(R.string.assistants_cloud_turn_on_body), stringResource(R.string.assistants_turn_on),
            )
        }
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
        body = listOfNotNull(body, warning).joinToString("\n\n"),
        confirm = KitAction(label, danger = review.actId != Sdk.SidecarAssistantsActTurnOn) { actions.confirm(review.revision) },
        onDismiss = actions::cancelReview,
    )
}

@Composable
internal fun assistantsNotice(notice: AssistantsNotice): String = when (notice.id) {
    Sdk.SidecarAssistantsNoticeTurnedOff -> ofCloud(notice, stringResource(R.string.assistants_turned_off))
    Sdk.SidecarAssistantsNoticeNotKept -> ofCloud(notice, stringResource(R.string.assistants_not_kept))
    Sdk.SidecarAssistantsNoticeUnanswered -> ofCloud(notice, stringResource(R.string.assistants_unanswered))
    Sdk.SidecarAssistantsNoticeAsked -> ofCloud(notice, stringResource(R.string.assistants_cloud_asked))
    Sdk.SidecarAssistantsNoticeRemove -> kitFacts(
        notice.approval?.name?.ifEmpty { null }?.let { pageName(it) },
        when (notice.outcomeId) {
            Sdk.SidecarStandingOutcomeDone, Sdk.SidecarStandingOutcomeGone -> stringResource(R.string.assistants_removed)
            else -> lastingOutcome(notice.outcomeId, notice.approval)
        },
    ).orEmpty()
    else -> ofCloud(notice, stringResource(R.string.assistants_refused))
}

/** [words] under the name of the cloud computer that they are about: "this computer" is that one. */
@Composable
private fun ofCloud(notice: AssistantsNotice, words: String): String = notice.cloudName?.let { computerTitle(it) + "\n" + words } ?: words
