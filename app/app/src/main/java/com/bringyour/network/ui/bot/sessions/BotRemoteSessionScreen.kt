package com.bringyour.network.ui.bot.sessions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotComposer
import com.bringyour.network.ui.bot.run.BotActFailed
import com.bringyour.network.ui.bot.run.BotCalendarOffers
import com.bringyour.network.ui.bot.run.BotConversation
import com.bringyour.network.ui.bot.run.BotQueuedMessages
import com.bringyour.network.ui.bot.run.BotRunActs
import com.bringyour.network.ui.bot.run.BotRunRequest
import com.bringyour.network.ui.bot.run.BotRunRequestActions
import com.bringyour.network.ui.bot.run.BotRunRequestCard
import com.bringyour.network.ui.bot.run.BotRunRequestOption
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.burner.deletions.rememberHiddenTextReview
import com.bringyour.network.ui.bot.run.BotThreadRequest
import com.bringyour.network.ui.bot.run.BotThreadRow
import com.bringyour.network.ui.bot.run.BotThreadRowContent
import com.bringyour.network.ui.bot.run.threadNotCheckedWords
import com.bringyour.network.ui.bot.run.BotThreadUi
import com.bringyour.network.ui.bot.run.BotToNewest
import com.bringyour.network.ui.bot.run.rememberJobLinks
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.LocalKitCardRoom
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitWindowState
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseRoute
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** The page of a [BotRemoteSessionRoute], over its controller. */
@Composable
internal fun BotRemoteSessionPage(
    viewModel: BotRemoteSessionViewModel,
    onBack: () -> Unit,
    openBalance: (() -> Unit)? = null,
    onErase: ((RecordEraseRoute) -> Unit)? = null,
) {
    val host by viewModel.host.collectAsStateWithLifecycle()
    val ui = viewModel.sidecar.shown()
    BotRemoteSessionScreen(viewModel.route, ui, host.takeIf { ui == null }, viewModel.actions, onBack, openBalance, viewModel.offers, onErase)
}

/**
 * A session that another device or an enclave runs: T1's conversation under a
 * bar that names the holder and leaves it, while the session goes on there. A
 * joined one takes prompts alone, and one in an enclave can be stopped and
 * answered too: the sdk says which.
 */
@Composable
internal fun BotRemoteSessionScreen(
    session: BotRemoteSessionRoute,
    ui: BotThreadUi?,
    host: SidecarHostState?,
    actions: BotRemoteSessionActions,
    onBack: () -> Unit,
    openBalance: (() -> Unit)? = null,
    calendarOffers: BotCalendarOffers? = null,
    onErase: ((RecordEraseRoute) -> Unit)? = null,
) {
    val holder = if (session.holder.isEmpty()) stringResource(R.string.bot_sessions_another_device) else pageName(session.holder)
    val state = rememberKitWindowState()
    // what the thread names is on the other side, and opens nothing here. An event is the person's on every device, and so is the record
    val reviewText = rememberHiddenTextReview()
    val links = rememberJobLinks(
        remember(session.holder, calendarOffers, onErase) {
            object : BotThreadLinks {
                override val device = session.holder
                override val offers = calendarOffers
                override val erase = onErase
                override val reviewHidden = reviewText
            }
        },
        ui?.acts ?: BotRunActs(),
        if (ui?.can?.stopJob == true) actions::stopJob else null,
    )
    val linkFailed = if (ui == null) "" else remoteLinkWords(ui.linkErrorId, holder)
    val words = if (host != null) {
        pageWords(pageReadOf(host), host, empty = "", failed = linkFailed)
    } else {
        KitReadWords(empty = "", failed = linkFailed, unavailable = linkFailed)
    }
    val filesElsewhere = stringResource(R.string.bot_session_files_elsewhere, holder)
    val trimmed = stringResource(R.string.bot_run_trimmed)
    val incomplete = stringResource(R.string.bot_run_incomplete)
    // how watching works is said until a prompt has gone or the person reads back
    var known by rememberSaveable { mutableStateOf(false) }
    BotConversation(
        head = { RemoteBar(session, holder, ui, actions, onBack) },
        foot = { room ->
            val waiting = ui?.waiting.orEmpty()
            if (ui != null && waiting.isNotEmpty()) {
                BoxWithConstraints(Modifier.weight(1f, fill = false).heightIn(max = room.height / 2)) {
                    CompositionLocalProvider(LocalKitCardRoom provides maxHeight) {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                            waiting.forEach { RemoteWaiting(it, ui, links, actions, openBalance) }
                        }
                    }
                }
            }
            // where a plan's progress would stand: whether there is one is only known there
            if (ui?.follow == Sdk.SidecarThreadLive) {
                KitNote(
                    if (session.holder.isEmpty()) stringResource(R.string.bot_work_on_other_device)
                    else stringResource(R.string.bot_work_on_device, holder),
                )
            }
            if (ui != null && ui.can.prompt && !known && ui.told.sentCount == 0L) KitNote(stringResource(R.string.bot_sessions_join_scope))
            if (ui != null) RemotePrompt(session, ui, actions)
        },
    ) {
        val notChecked = threadNotCheckedWords(ui?.notChecked.orEmpty())
        KitWindowList(
            window = ui?.window ?: KitWindow(emptyList(), KitNewest.Last),
            failed = linkFailed,
            onOlder = actions::loadOlder,
            onNewer = actions::loadNewer,
            state = state,
            onFollowing = { atNewest ->
                if (!atNewest) known = true
                actions.setAtNewest(atNewest)
            },
            onCard = false,
            head = {
                read(if (host != null) pageReadOf(host).shown else ui?.read?.shown ?: KitShown(KitBody.Skeleton), words, onRetry = actions::retry) {}
                if (ui != null && ui.filesElsewhere) note(filesElsewhere)
                when {
                    ui == null -> {}
                    ui.olderUnavailable -> note(trimmed)
                    ui.incomplete -> note(incomplete)
                }
                notChecked.forEach { note(it) }
            },
        ) { row -> BotThreadRowContent(row, ui?.texts?.get(row.key)?.string.orEmpty(), links) { null } }
        BotToNewest(state, actions::goToNewest)
    }
}

/** Why a session on another device or in an enclave isn't followed, an Sdk.SidecarThreadLink* value or a reason that this device was refused for. */
@Composable
internal fun remoteLinkWords(id: String, holder: String): String = when (id) {
    Sdk.SidecarThreadLinkOlder, Sdk.SidecarErrorUnsupported -> stringResource(R.string.sidecar_thread_link_older, holder)
    Sdk.SidecarThreadLinkNotAnswering -> stringResource(R.string.sidecar_thread_link_not_answering, holder)
    Sdk.SidecarThreadLinkStopped -> stringResource(R.string.sidecar_thread_link_stopped, holder)
    Sdk.SidecarThreadLinkStoppedCredit -> stringResource(R.string.sidecar_thread_link_stopped_credit, holder)
    Sdk.SidecarThreadLinkStoppedHold -> stringResource(R.string.compute_hold)
    Sdk.SidecarThreadLinkSessionEnded -> stringResource(R.string.sidecar_thread_link_ended, holder)
    // a reason this build doesn't know claims nothing of the other device
    "" -> stringResource(R.string.bot_agents_live_unavailable)
    else -> stringResource(R.string.sidecar_thread_link_denied, holder)
}

@Composable
private fun RemoteBar(session: BotRemoteSessionRoute, holder: String, ui: BotThreadUi?, actions: BotRemoteSessionActions, onLeave: () -> Unit) {
    Column {
        Row(Modifier.heightIn(min = KitSpace.row), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    botSessionName(session.label, session.runId.ifEmpty { session.agentId }),
                    Modifier.semantics { heading() },
                    style = KitType.body, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(stringResource(R.string.bot_sessions_join_holder, holder), style = KitType.detail, color = TextMuted)
            }
            if (ui != null && ui.running && ui.can.stop) {
                KitButton(KitAction(stringResource(R.string.bot_run_stop), enabled = !ui.told.stopping, onClick = actions::stop), KitWeight.Text)
            }
            KitButton(KitAction(stringResource(R.string.bot_sessions_leave), onClick = onLeave), KitWeight.Text)
        }
        // over a record that stands here to be read
        if (ui != null && ui.linkErrorId.isNotEmpty() && ui.window.rows.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KitNote(remoteLinkWords(ui.linkErrorId, holder), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                KitButton(KitAction(stringResource(R.string.retry), onClick = actions::retry), KitWeight.Text)
            }
        }
    }
}

// an approval is the person's own to give, and its card names where; a dialog is answered here where the session takes that
@Composable
private fun RemoteWaiting(row: BotThreadRow, ui: BotThreadUi, links: BotThreadLinks, actions: BotRemoteSessionActions, openBalance: (() -> Unit)?) {
    val request = row.part as? BotThreadRequest
    if (request == null) {
        BotThreadRowContent(row, ui.texts[row.key]?.string.orEmpty(), links) { null }
        return
    }
    var text by rememberSaveable(request.requestId) { mutableStateOf("") }
    BotRunRequestCard(
        remoteRequest(row, request, ui, text),
        remember(request.requestId, actions) {
            object : BotRunRequestActions {
                override fun choose(key: String, option: String) = actions.choose(request.requestId, option)
                override fun confirm(key: String, confirmed: Boolean) = actions.confirm(request.requestId, confirmed)
                override fun cancel(key: String) = actions.dismiss(request.requestId)
                override fun setText(key: String, value: String) {
                    text = value
                }

                override fun sendText(key: String) = actions.choose(request.requestId, text)
            }
        },
        openBalance = openBalance,
    )
}

// the questions that the card asks in the person's words by their purpose alone; a plan's limit and a provider key need facts that don't come with a dialog
private val remotePurposes = setOf(
    Sdk.SidecarRunPurposeModelFailure, Sdk.SidecarRunPurposeModel, Sdk.SidecarRunPurposeProvider, Sdk.SidecarRunPurposeProviderScope, Sdk.SidecarRunPurposePaidModel,
)

/** A dialog of another device's session as T22's card shows it. A notice, a connection and a delivery's review are answered on their own device. */
internal fun remoteRequest(row: BotThreadRow, request: BotThreadRequest, ui: BotThreadUi, text: String): BotRunRequest {
    val failed = if (ui.told.failed == Sdk.SidecarThreadToldAnswer && ui.told.requestId == request.requestId) ui.told.failedId else ""
    val answersHere = request.method in setOf(Sdk.SidecarRunRequestSelect, Sdk.SidecarRunRequestConfirm, Sdk.SidecarRunRequestInput) && !request.deliveryReview
    // an answer goes once: where nobody knows whether it arrived, this page offers no second one
    val offered = answersHere && ui.can.answer && failed != Sdk.SidecarThreadTellUnsure
    return BotRunRequest(
        key = row.key,
        version = row.version,
        // the tiers' page is accepted on any device, and the run goes on where it is
        kind = if (offered || request.method == Sdk.SidecarRunRequestModelTiers) request.method else "",
        purpose = request.purpose.takeIf { it in remotePurposes }.orEmpty(),
        untrusted = row.untrusted,
        title = request.title,
        message = request.message,
        // the price of a paid model stands only in the option's own text
        options = request.options.mapIndexed { index, option ->
            BotRunRequestOption(option, request.choices.getOrNull(index).orEmpty().takeUnless { it == Sdk.SidecarRunChoicePaidModel }.orEmpty())
        },
        placeholder = request.placeholder,
        text = text,
        maybeCharged = request.maybeCharged,
        canAnswer = offered && (request.method != Sdk.SidecarRunRequestInput || text.isNotBlank()),
        canCancel = offered,
        sending = ui.told.answeringId == request.requestId,
        failedReason = if (failed == Sdk.SidecarThreadTellNotSent) Sdk.SidecarRunRequestFailed else "",
    )
}

// the draft goes once it arrived, and only while it is what was sent
@Composable
private fun RemotePrompt(session: BotRemoteSessionRoute, ui: BotThreadUi, actions: BotRemoteSessionActions) {
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var cleared by rememberSaveable { mutableLongStateOf(0) }
    var sent by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(ui.told.sentCount) {
        // a thread that opened again counts from nothing
        if (cleared < ui.told.sentCount && draft.text == sent) draft = TextFieldValue()
        cleared = ui.told.sentCount
    }
    // a message that came back stands over what was written since
    val focus = remember { FocusRequester() }
    var returned by rememberSaveable { mutableLongStateOf(0) }
    LaunchedEffect(ui.acts.returnedCount) {
        val came = returned < ui.acts.returnedCount
        returned = ui.acts.returnedCount
        if (came) {
            val text = Sdk.sidecarReturnedDraft(ui.acts.returnedText, draft.text)
            draft = TextFieldValue(text, TextRange(text.length))
            if (ui.can.prompt) focus.requestFocus()
        }
    }
    val can = ui.can.prompt
    if (ui.follow == Sdk.SidecarThreadReconnecting) KitStaleLine(stringResource(R.string.sidecar_state_offline))
    BotQueuedMessages(ui.queued, ui.waitingToGo, ui.acts, if (ui.can.takeBack) actions::takeBack else null)
    BotActFailed(ui.acts)
    if (!can && draft.text.isEmpty() && ui.linkErrorId.isNotEmpty()) return
    if (ui.told.failed == Sdk.SidecarThreadToldSay) {
        val line = if (ui.told.failedId == Sdk.SidecarThreadTellUnsure) R.string.bot_agents_send_unsure else R.string.bot_run_send_failed
        Text(stringResource(line), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = KitType.detail, color = Red)
    }
    // an agent that is no longer at work has nothing to stop
    if (ui.told.failed == Sdk.SidecarThreadToldStop && ui.running) {
        Text(stringResource(R.string.bot_session_stop_unsure), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = KitType.detail, color = Red)
    }
    val canSend = can && draft.text.isNotBlank() && !ui.told.sending
    BotComposer(
        value = draft,
        onChange = { draft = it },
        placeholder = stringResource(R.string.bot_run_reply_to, botSessionName(session.label, session.runId.ifEmpty { session.agentId })),
        canSend = canSend,
        sending = ui.told.sending,
        modifier = Modifier.focusRequester(focus),
        enabled = can,
        onSend = {
            if (canSend) {
                sent = draft.text
                actions.say(remoteSay(ui), draft.text)
            }
        },
    )
}
