package com.bringyour.network.ui.burner.compose

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.ToApprovals
import com.bringyour.network.ui.burner.allowed.AllowDomainAct
import com.bringyour.network.ui.burner.allowed.AllowDomainSheet
import com.bringyour.network.ui.burner.allowed.MailAllowedUi
import com.bringyour.network.ui.burner.allowed.mailAllowedController
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.of
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.text
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailComposeViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.launch

/** What a message is written for. */
internal sealed interface ComposePlace {
    // from an inbox's address, "" for none
    data class New(val from: String) : ComposePlace

    data class Reply(val messageId: String) : ComposePlace

    /** As a link of a message asks for it, by its number there. */
    data class Link(val messageId: String, val number: Int) : ComposePlace

    data class Forward(val messageId: String) : ComposePlace

    // one the Outbox holds, by its key
    data class Kept(val key: String) : ComposePlace
}

/** The domain that the person is asked about, "" for none, and for how many days: another one starts at a week again. */
internal class ComposeAllowAsk {
    var domain by mutableStateOf("")
        private set
    var days by mutableLongStateOf(Sdk.SidecarMailAllowWeek)

    // the one that the days were chosen for, also once its sheet is closed
    private var daysFor = ""

    fun about(domain: String) {
        if (domain.isNotEmpty() && domain != daysFor) {
            daysFor = domain
            days = Sdk.SidecarMailAllowWeek
        }
        this.domain = domain
    }
}

@HiltViewModel
internal class ComposeViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val message = sidecarPage(host, access, { sidecar, api -> sidecar.openMailComposeViewController(api) }, ::composeController)

    // where mail goes although a server can't be authenticated: opened only for a message that wasn't sent for that
    val allowed = sidecarPage(host, access, { sidecar, api -> sidecar.openMailAllowedViewController(api) }, ::mailAllowedController)

    // it outlives the way to the approval and back, and no domain is ever saved
    val asking = ComposeAllowAsk()

    fun askAllow(domain: String) {
        asking.about(domain)
        allowed.controller?.showDomain(domain)
    }

    // the fields of the message a controller writes
    var texts by mutableStateOf(ComposeTexts())
        private set

    // the files the person picked, on their way to the message
    var picks by mutableStateOf(ComposePicks())
        private set

    // the rows the person took off, whose copies end
    private val removed = ConcurrentHashMap.newKeySet<String>()

    /**
     * Attaches the files the person picked, each by a copy that the sdk removes. The
     * sdk has each one's name before the first is copied, which takes a file in a cloud
     * a while: the message says so where the page closes meanwhile.
     */
    fun attach(context: Context, picked: List<Uri>, maxByteCount: Long) {
        if (picked.isEmpty() || picks.busy) return
        val controller = message.controller
        picks = ComposePicks(busy = controller != null, failed = controller == null)
        if (controller == null) return
        // another controller counts its rows anew
        removed.clear()
        viewModelScope.launch {
            val expected = pickedNames(context, picked).map { controller.expectCopy(it) }
            for ((id, uri) in expected.zip(picked)) {
                controller.attachExpected(id, copyPicked(context, uri, maxByteCount) { id !in removed }.orEmpty())
            }
            picks = ComposePicks()
        }
    }

    fun removeFile(id: String) {
        removed += id
        message.controller?.removeFile(id)
    }

    fun pickFailed() {
        picks = ComposePicks(failed = true)
    }

    // where the message is, for the next controller to go on with it
    private var key = ""
    private var begun: SidecarMailComposeViewController? = null

    fun begin(place: ComposePlace) {
        val controller = message.controller ?: return
        if (begun === controller) return
        begun = controller
        texts = ComposeTexts()
        when {
            // another Sidecar opened under the screen: the Outbox has what was written
            key.isNotEmpty() -> controller.continue_(key)
            place is ComposePlace.New -> controller.write(place.from)
            place is ComposePlace.Link -> controller.writeFromLink(place.messageId, place.number.toLong())
            place is ComposePlace.Reply -> controller.reply(place.messageId)
            place is ComposePlace.Forward -> controller.forward(place.messageId)
            place is ComposePlace.Kept -> controller.continue_(place.key)
        }
    }

    fun keep(key: String) {
        this.key = key
    }
}

internal interface ComposeActions {
    fun refresh() = Unit
    fun setFrom(address: String) = Unit
    fun setRecipientText(field: String, text: String, number: Long) = Unit
    fun enterRecipients(field: String) = Unit
    fun removeRecipient(field: String, address: String) = Unit
    fun setSubject(text: String, number: Long) = Unit
    fun setText(text: String, number: Long) = Unit

    /** Has the person choose files with the system's own dialog. */
    fun attach() = Unit
    fun removeFile(id: String) = Unit

    /** Reads the files of the message that is sent on once more. */
    fun copyFilesAgain() = Unit
    fun checkAgain() = Unit
    fun setSendWhenApproved(on: Boolean) = Unit
    fun send() = Unit

    /** Sends once more a message that was refused because it was sent before. */
    fun sendAnyway() = Unit
    fun edit() = Unit
    fun discard() = Unit
    fun retryOutcomes() = Unit
    fun cancelSend() = Unit

    /** Fills in the same message anew; nothing goes until the person presses Send. */
    fun sendAgain() = Unit

    /** The same to the people of [domain] alone, once the person allowed it. */
    fun sendToAllowed(domain: String) = Unit

    /** Asks for how long mail may go to [domain], "" for no question. */
    fun askAllow(domain: String) = Unit
    fun setAllowDays(days: Long) = Unit
    fun allow(domain: String, days: Long) = Unit

    /** When a choice for [days] ends, if it is made now. */
    fun allowEndMillis(days: Long): Long = 0
    fun refreshAllowed() = Unit
}

/** A message being written, an answer or one sent on, and what became of it once it went. */
@Composable
internal fun ComposeScreen(place: ComposePlace, viewModel: ComposeViewModel, onBack: () -> Unit) {
    val page = viewModel.message
    val host by viewModel.hostState.collectAsState()
    val context = LocalContext.current
    val ui = page.shown()
    LaunchedEffect(page.holder) { viewModel.begin(place) }
    ui?.quote?.let { quote ->
        // the words above what is answered, in the person's language and for good
        val wrote = quoteLine(quote) { millis ->
            DateUtils.formatDateTime(
                context,
                millis,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH,
            )
        }
        LaunchedEffect(page.holder, quote) { page.controller?.setQuoteLine(wrote) }
    }
    val texts = viewModel.texts
    SideEffect {
        if (ui != null) {
            texts.take(ui)
            // the Outbox holds what the person wrote, and nothing of a form they left as it came
            viewModel.keep(if (ui.canDiscard || ui.locked || ui.sent != null) ui.key else "")
        }
    }
    val maxByteCount by rememberUpdatedState(ui?.filesMaxByteCount ?: 0)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked ->
        viewModel.attach(context.applicationContext, picked, maxByteCount)
    }
    val actions = remember(viewModel, pick) {
        ComposePageActions(viewModel) {
            // a device can come without the system's dialog
            runCatching { pick.launch(arrayOf("*/*")) }.onFailure { viewModel.pickFailed() }
        }
    }
    // another view of the domains knows nothing yet of the one that is asked about
    val asks = ui?.sent?.domains.orEmpty().any { it.canAllow }
    val allowed = if (asks) viewModel.allowed.shown() else null
    LaunchedEffect(viewModel.allowed.holder) { if (viewModel.asking.domain.isNotEmpty()) viewModel.askAllow(viewModel.asking.domain) }
    ComposeFrame(ui, texts, host, actions, onBack, viewModel.picks, ComposeAllowing(allowed, viewModel.asking.domain, viewModel.asking.days))
}

@Composable
private fun quoteLine(quote: ComposeQuote, time: (Long) -> String): String = if (quote.kind == Sdk.SidecarMailComposeForward) {
    stringResource(R.string.burner_forwarded_line)
} else {
    stringResource(R.string.burner_quote_line, time(quote.timeMillis), quote.sender)
}

private class ComposePageActions(private val viewModel: ComposeViewModel, private val pick: () -> Unit) : ComposeActions {
    private val controller get() = viewModel.message.controller

    override fun refresh() {
        controller?.refresh()
    }

    override fun setFrom(address: String) {
        controller?.setFrom(address)
    }

    override fun setRecipientText(field: String, text: String, number: Long) {
        controller?.setRecipientText(field, text, number)
    }

    override fun enterRecipients(field: String) {
        controller?.enterRecipients(field)
    }

    override fun removeRecipient(field: String, address: String) {
        controller?.removeRecipient(field, address)
    }

    override fun setSubject(text: String, number: Long) {
        controller?.setSubject(text, number)
    }

    override fun setText(text: String, number: Long) {
        controller?.setText(text, number)
    }

    override fun attach() = pick()

    override fun removeFile(id: String) = viewModel.removeFile(id)

    override fun copyFilesAgain() {
        controller?.copyFilesAgain()
    }

    override fun checkAgain() {
        controller?.checkAgain()
    }

    override fun setSendWhenApproved(on: Boolean) {
        controller?.setSendWhenApproved(on)
    }

    override fun send() {
        controller?.send()
    }

    override fun sendAnyway() {
        controller?.sendAnyway()
    }

    override fun edit() {
        controller?.edit()
    }

    override fun discard() {
        controller?.discard()
    }

    override fun retryOutcomes() {
        controller?.retryOutcomes()
    }

    override fun cancelSend() {
        controller?.cancelSend()
    }

    override fun sendAgain() {
        controller?.sendAgain()
    }

    override fun sendToAllowed(domain: String) {
        controller?.sendToAllowed(domain)
    }

    override fun askAllow(domain: String) = viewModel.askAllow(domain)

    override fun setAllowDays(days: Long) {
        viewModel.asking.days = days
    }

    override fun allow(domain: String, days: Long) {
        viewModel.allowed.controller?.allow(domain, days)
    }

    override fun allowEndMillis(days: Long): Long = viewModel.allowed.controller?.endMillis(days) ?: 0

    override fun refreshAllowed() {
        viewModel.allowed.controller?.refresh()
    }
}

/** Where mail goes although a server can't be authenticated, and the domain that the person is asked about, "" for none. */
@Immutable
internal data class ComposeAllowing(val ui: MailAllowedUi? = null, val domain: String = "", val days: Long = Sdk.SidecarMailAllowWeek) {
    override fun toString() = "ComposeAllowing"
}

/** A message, drawn from state alone but for the texts of its fields, which are ahead of it. */
@Composable
internal fun ComposeFrame(
    ui: ComposeUi?,
    texts: ComposeTexts,
    host: SidecarHostState,
    actions: ComposeActions,
    onBack: () -> Unit,
    picks: ComposePicks = ComposePicks(),
    allowing: ComposeAllowing = ComposeAllowing(),
) {
    var discards by rememberSaveable { mutableStateOf(false) }
    val sent = ui?.sent
    val form = ui?.state == Sdk.SidecarMailComposeStateForm
    val leave = {
        actions.discard()
        onBack()
    }
    KitScreen(
        title = when {
            sent != null -> outboxState(sent.state)
            ui?.kind == Sdk.SidecarMailComposeReply -> stringResource(R.string.burner_reply)
            ui?.kind == Sdk.SidecarMailComposeForward -> stringResource(R.string.burner_forward)
            else -> stringResource(R.string.burner_new_message)
        },
        onBack = onBack,
        action = if (form && ui.canDiscard) {
            KitAction(stringResource(R.string.burner_discard), Icons.Outlined.Delete) { discards = true }
        } else {
            null
        },
        overflow = when {
            // only its line in the Outbox goes, and it stays sent
            sent?.canRemove == true -> listOf(KitAction(stringResource(R.string.burner_remove_outbox), onClick = leave))
            form && ui.sendWhenApproved != null -> listOf(sendWhenApproved(ui.sendWhenApproved, actions))
            else -> emptyList()
        },
        foot = when {
            form -> ({ SendFoot(ui, picks, actions) })
            sent != null -> ({ SentFoot(sent, actions, onBack) })
            else -> null
        },
    ) {
        if (form) {
            ComposeForm(ui, texts, picks, actions)
        } else {
            ComposeOther(ui, host, actions, allowing.ui)
        }
    }
    // only of a message that wasn't sent there, and gone once the domain is allowed
    val asked = sent?.domains.orEmpty().firstOrNull { it.canAllow && it.domain == allowing.domain }
    val allowed = asked != null && allowing.ui?.allows(asked.domain) == true
    LaunchedEffect(allowed) { if (allowed) actions.askAllow("") }
    if (asked != null && !allowed) {
        AllowDomainSheet(
            domain = asked.domain,
            ui = allowing.ui,
            host = host,
            days = allowing.days,
            endMillis = actions::allowEndMillis,
            onDays = actions::setAllowDays,
            onAllow = { actions.allow(asked.domain, allowing.days) },
            onRetry = actions::refreshAllowed,
            onClose = { actions.askAllow("") },
        )
    }
    if (discards) {
        KitConfirm(
            title = stringResource(R.string.burner_discard_title),
            body = stringResource(keepsDraft(ui?.kept == true)),
            confirm = KitAction(stringResource(R.string.burner_discard), danger = true) {
                discards = false
                leave()
            },
            onDismiss = { discards = false },
        )
    }
}

/** What becomes of a message that is left as it is. */
@StringRes
private fun keepsDraft(kept: Boolean): Int = if (kept) R.string.burner_keeps_draft_saved else R.string.burner_keeps_draft

/** The person's choice for this device, off until they make it: what waits for their approval goes out as they give it. */
@Composable
private fun sendWhenApproved(on: Boolean, actions: ComposeActions) = KitAction(
    label = stringResource(R.string.burner_send_when_approved),
    checked = on,
) { actions.setSendWhenApproved(!on) }

/** The fields, and the lines that stay whatever is written. Not lazy: a field keeps its focus while it is out of sight. */
@Composable
private fun ComposeForm(ui: ComposeUi, texts: ComposeTexts, picks: ComposePicks, actions: ComposeActions) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .tabletReadableColumn()
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
            // the lines stand over Send, or under a text that is longer than the page
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                // before the fields: these are not the person's own words
                if (ui.fromLink) KitNote(stringResource(R.string.burner_from_link), Modifier.padding(bottom = KitSpace.s))
                // before it is written, not after
                if (ui.needsComputer) KitNote(stringResource(R.string.burner_compose_needs_computer), Modifier.padding(bottom = KitSpace.s))
                ComposeFields(ui, texts, picks, actions)
            }
            Column(Modifier.padding(top = KitSpace.l), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                KitNote(stringResource(keepsDraft(ui.kept)))
            }
        }
    }
}

/** What stands in place of the form: what is read, why nothing can be written, or what became of the message. */
@Composable
private fun ComposeOther(ui: ComposeUi?, host: SidecarHostState, actions: ComposeActions, allowed: MailAllowedUi?) {
    val read = ui?.read ?: pageReadOf(host)
    val gone = stringResource(R.string.burner_gone)
    val words = pageWords(
        read = read,
        host = host,
        empty = gone,
        failed = stringResource(R.string.load_failed),
        unavailable = if (read.errorId == Sdk.SidecarMailErrorNoMail) stringResource(R.string.burner_not_ready) else null,
    )
    val stands = when (ui?.state) {
        Sdk.SidecarMailComposeStateGone -> gone
        Sdk.SidecarMailComposeStateNoAddress -> stringResource(R.string.burner_no_from)
        // from any other address an answer would say who the person is
        Sdk.SidecarMailComposeStateCategoryPaused -> stringResource(R.string.burner_reply_category_paused)
        Sdk.SidecarMailComposeStateCategoryEnded -> stringResource(R.string.burner_reply_category_ended)
        else -> null
    }
    KitColumn {
        when {
            ui?.sent != null -> sentLines(ui.sent, host, actions, allowed)
            stands != null -> block("stands") { KitMessage(stands) }
            // what was read is about to be a form
            read.shown.body == KitBody.Content -> block("filling") { KitSkeleton(4) }
            else -> read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {}
        }
    }
}

/** What stands in the message's way, what the last try came to, and Send. */
@Composable
private fun ColumnScope.SendFoot(ui: ComposeUi, picks: ComposePicks, actions: ComposeActions) {
    val keyboard = LocalSoftwareKeyboardController.current
    Column(
        Modifier
            .fillMaxWidth()
            // a message to many domains keeps room to write
            .heightIn(max = 120.dp)
            .verticalScroll(rememberScrollState())
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        AttachLines(ui, picks)
        SendLines(ui, actions)
    }
    val again = ui.waiting || ui.maybeSent
    KitButton(
        KitAction(
            stringResource(if (again) R.string.burner_send_again else R.string.burner_send),
            // a file the person picked goes along
            enabled = ui.canSend && !picks.busy,
        ) {
            keyboard?.hide()
            actions.send()
        },
        KitWeight.Primary,
        fill = true,
        busy = ui.sending,
    )
    if (ui.canEdit) KitButton(KitAction(stringResource(R.string.burner_edit_message), onClick = actions::edit), KitWeight.Text)
}

/** Done, and beside it what the person can still do: take back what waits for a computer, or send again what was never confirmed. */
@Composable
private fun ColumnScope.SentFoot(sent: ComposeSent, actions: ComposeActions, onBack: () -> Unit) {
    if (sent.cancelErrorId.isNotEmpty()) {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            SendWords(
                stringResource(
                    // a computer had it first
                    if (sent.cancelErrorId == "MAIL_NOT_WAITING") R.string.burner_cancel_send_late else R.string.burner_group_write_unknown,
                ),
                KitTone.Danger,
            )
        }
    }
    val done = KitAction(stringResource(R.string.done), onClick = onBack)
    val again = KitAction(stringResource(R.string.burner_send_again), onClick = actions::sendAgain)
    val waits = sent.canCancel || sent.cancelling
    if (waits) {
        KitButtonPair(
            secondary = {
                KitButton(
                    KitAction(stringResource(R.string.burner_cancel_send), onClick = actions::cancelSend),
                    KitWeight.Secondary,
                    fill = true,
                    busy = sent.cancelling,
                )
            },
            primary = { KitButton(done, KitWeight.Primary, fill = true) },
        )
        if (sent.canSendAgain) KitButton(again, KitWeight.Text)
    } else if (sent.canSendAgain) {
        KitButtonPair(
            secondary = { KitButton(again, KitWeight.Secondary, fill = true) },
            primary = { KitButton(done, KitWeight.Primary, fill = true) },
        )
    } else {
        KitButton(done, KitWeight.Primary, fill = true)
    }
}

@Composable
private fun SendLines(ui: ComposeUi, actions: ComposeActions) {
    when {
        ui.onApproval -> SendWords(stringResource(R.string.waiting_for_approval), KitTone.Caution, stringResource(R.string.burner_approval_sends))
        ui.waiting -> {
            SendWords(stringResource(R.string.waiting_for_approval), KitTone.Caution, stringResource(R.string.burner_waiting_line))
            ToApprovals()
        }
        ui.again -> {
            // that this try sent nothing is sure here
            if (ui.refused) RefusedWords(ui, actions)
            SendWords(stringResource(R.string.burner_send_again_twice), KitTone.Caution)
        }
        ui.maybeSent -> SendWords(stringResource(R.string.burner_maybe_sent), KitTone.Caution)
        ui.refused -> RefusedWords(ui, actions)
    }
    for (recipient in ui.to.entered + ui.cc.entered + ui.bcc.entered) {
        if (recipient.bad) SendWords(stringResource(R.string.burner_bad_address, pageAddress(recipient.address)), KitTone.Danger)
    }
    if (ui.tooMany) SendWords(stringResource(R.string.burner_too_many, ui.recipientMaxCount), KitTone.Danger)
    if (ui.textFull) SendWords(stringResource(R.string.burner_text_full), KitTone.Danger)
    for (line in ui.lines) {
        val (words, tone) = sendLine(line)
        SendWords(words, tone)
    }
    if (ui.checkFailed) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (ui.checkRefused) {
                    SendWords(stringResource(R.string.burner_check_message_refused), KitTone.Danger)
                } else {
                    SendWords(stringResource(R.string.burner_check_message_failed), KitTone.Caution)
                }
            }
            KitButton(KitAction(stringResource(R.string.try_again), onClick = actions::checkAgain), KitWeight.Text)
        }
    }
}

/** Why the last Send was refused. A message that was sent before can be sent all the same. */
@Composable
private fun RefusedWords(ui: ComposeUi, actions: ComposeActions) {
    if (ui.sentBeforeMillis == 0L) {
        SendWords(stringResource(R.string.burner_not_sent), KitTone.Danger, stringResource(sendRefusal(ui.errorId)))
    } else {
        SendWords(stringResource(R.string.mail_sent_before, pageDate(ui.sentBeforeMillis, time = true)), KitTone.Danger)
        KitButton(KitAction(stringResource(R.string.mail_send_again_anyway), onClick = actions::sendAnyway), KitWeight.Text)
    }
}

@Composable
private fun SendWords(words: String, tone: KitTone, more: String? = null) {
    // each keeps its own distance from the next one or Send, so nothing to say takes no room
    Column(Modifier.padding(bottom = KitSpace.s)) {
        Text(words, style = KitType.detail, color = tone.text)
        if (more != null) KitNote(more)
    }
}

/** Why a message was not sent, by the sdk's id. */
private fun sendRefusal(errorId: String): Int = when (errorId) {
    "MAIL_NO_MAILBOX" -> R.string.burner_no_from
    Sdk.SidecarMailErrorFiles -> R.string.burner_attach_not_sent
    "MAIL_INVALID", "MAIL_REFUSED" -> R.string.burner_check_message_refused
    else -> R.string.burner_unavailable
}

/** What became of a message that went out, a row for each domain and one for the people of the network. */
private fun KitColumnScope.sentLines(sent: ComposeSent, host: SidecarHostState, actions: ComposeActions, allowed: MailAllowedUi?) {
    group("message") {
        KitRow(
            title = sent.subject.ifEmpty { stringResource(R.string.burner_no_subject) },
            supporting = stringResource(R.string.burner_sent_from, pageAddress(sent.from)),
        )
    }
    if (sent.read.shown.body != KitBody.Content) {
        block("outcomes") {
            if (sent.read.shown.body == KitBody.Skeleton) {
                KitSkeleton(2)
            } else {
                val words = pageWords(sent.read, host, stringResource(R.string.burner_outcomes_failed), stringResource(R.string.burner_outcomes_failed))
                KitMessage(
                    words.of(sent.read.shown.body).orEmpty(),
                    action = KitAction(stringResource(R.string.try_again), onClick = actions::retryOutcomes),
                    inCard = true,
                )
            }
        }
        return
    }
    rows(sent.domains, key = { "domain:" + it.domain }) { row ->
        val (words, tone) = outcomeLine(row)
        Column {
            OutcomeRow(
                recipients = row.recipients.ifEmpty { listOf(row.domain) },
                words = words,
                tone = tone,
                // the label stays with the message (DESIGN.md I-11)
                readable = row.readable,
            )
            if (row.canAllow) {
                AllowDomainAct(
                    row.domain,
                    allowed = allowed?.allows(row.domain) == true,
                    onAllow = { actions.askAllow(row.domain) },
                    onWrite = { actions.sendToAllowed(row.domain) },
                )
            }
        }
    }
    if (sent.keepOpen) {
        block("keep_open") { KitNote(stringResource(R.string.burner_send_keep_open)) }
    }
    if (sent.inside.isNotEmpty()) {
        group("inside") {
            OutcomeRow(
                recipients = sent.inside,
                words = stringResource(if (sent.insideDelivered) R.string.burner_inside_delivered else R.string.burner_inside_unsure),
                tone = if (sent.insideDelivered) KitTone.Good else KitTone.Neutral,
                lead = stringResource(R.string.burner_inside),
            )
        }
    }
}

@Composable
private fun OutcomeRow(recipients: List<String>, words: String, tone: KitTone, readable: Boolean = false, lead: String? = null) {
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
    ) {
        for (address in recipients) Text(pageAddress(address), style = KitType.body)
        if (lead != null) KitNote(lead)
        Text(words, style = KitType.detail, color = tone.text)
        if (readable) Text(stringResource(R.string.burner_outcome_readable), style = KitType.detail, color = KitTone.Caution.text)
    }
}
