package com.bringyour.network.ui.burner.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerBanner
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerMessage
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSchedule
import com.bringyour.network.ui.burner.BurnerSession
import com.bringyour.network.ui.burner.BurnerSessionScreen
import com.bringyour.network.ui.burner.BurnerTimer

/** The screen that writes a message, as the person sees it. */
internal data class BurnerComposeUi(
    val kind: BurnerComposeKind = BurnerComposeKind.NEW,
    val body: BurnerComposeBody = BurnerComposeBody.Loading,
    val banner: BurnerBanner? = null,
    // counts the times the form was filled in for the person, each shown from
    // the top of its text
    val starts: Int = 0,
) {
    override fun toString(): String = "BurnerComposeUi"
}

/**
 * The state machine of the screen that writes a message: a new one, an answer,
 * one sent on, or one the Outbox holds. Main-thread confined;
 * [BurnerComposeViewModel] binds it to the host, the open Sidecar and the
 * screen, and [sends] sends for it.
 *
 * [BurnerSession] holds the sdk's mail for it. Once the typing rests, the
 * message is checked: what sending it would meet at each domain outside the
 * network. An answer for an earlier state of it is dropped, and what was said
 * of a domain stays until the next answer, so lines do not flicker as the
 * person types. A check sends nothing, and Send asks again.
 *
 * While a message is sent, and while it waits for an approval of its very
 * words, it cannot be changed. Leaving the screen loses nothing: what was
 * written goes to [sends], which keeps it while the app is open.
 */
internal class BurnerComposeScreenModel<S : Any>(
    openController: (sidecar: S) -> BurnerComposeController,
    post: (() -> Unit) -> Unit,
    private val schedule: BurnerSchedule,
    private val words: BurnerQuoteWords,
    private val settings: BurnerComposeSettings,
    private val sends: BurnerSendsModel<*>,
) {
    var ui by mutableStateOf(BurnerComposeUi())
        private set

    private val session: BurnerSession<S, BurnerComposeController> = BurnerSession(
        openController = { sidecar, _ -> openController(sidecar) },
        post = post,
        schedule = schedule,
        settings = settings.mail.home.session,
        screen = object : BurnerSessionScreen {
            override fun refresh() = this@BurnerComposeScreenModel.refresh()

            override fun pause() = stopCheck()

            override fun forget() = this@BurnerComposeScreenModel.forget()

            override fun render() = this@BurnerComposeScreenModel.render()
        },
    )

    private val watcher = BurnerSendsWatcher { onSends() }

    private var place: BurnerComposePlace? = null
    private var kind = BurnerComposeKind.NEW

    private var book: BurnerBook? = null
    private var bookFailure: BurnerFailure? = null
    private var message: BurnerMessage? = null
    private var messageFailure: BurnerFailure? = null

    // the form was filled in, and what it was filled in with
    private var started = false
    private var start = BurnerComposeForm()
    private var starts = 0
    private var form = BurnerComposeForm()
    private var textFull = false

    // the message as the Outbox knows it, "" before it does
    private var sendId = ""
    private var wasLocked = false
    private var discarded = false

    // counts the states of the message that were to be checked: an answer for
    // an earlier one is dropped
    private var checks = 0L
    private var checkTimer: BurnerTimer? = null
    private var checking = false

    // what the last answer was for, and what it was
    private var checkedDraft: BurnerDraft? = null
    private var checked: List<BurnerDomainCheck>? = null
    private var checkFailure: BurnerFailure? = null

    private val bookReads = session.reads<BurnerBook>({ opened, answer -> opened.book(answer) }, ::onBook)
    private val messageReads = session.reads<BurnerMessage>(
        { opened, answer -> opened.read(messageId, answer) },
        ::onMessage,
    )

    // the message being answered or sent on, "" for none
    private val messageId: String
        get() = when (val held = place) {
            is BurnerComposePlace.Reply -> held.messageId
            is BurnerComposePlace.Forward -> held.messageId
            is BurnerComposePlace.New, is BurnerComposePlace.Kept, null -> ""
        }

    private val send: BurnerSend? get() = if (sendId.isEmpty()) null else sends.find(sendId)

    init {
        sends.watch(watcher)
    }

    fun setHost(next: SidecarHostState) = session.setHost(next)

    fun setSidecar(next: S?) = session.setSidecar(next)

    /** Whether the screen shows. Hidden it reads and checks nothing; each appearance does again. */
    fun setVisible(next: Boolean) = session.setVisible(next)

    /** What it is for. Another message is another screen, so the first stays. */
    fun setPlace(next: BurnerComposePlace) {
        if (place != null || session.closed) {
            return
        }
        place = next
        kind = when (next) {
            is BurnerComposePlace.New -> BurnerComposeKind.NEW
            is BurnerComposePlace.Reply -> BurnerComposeKind.REPLY
            is BurnerComposePlace.Forward -> BurnerComposeKind.FORWARD
            is BurnerComposePlace.Kept -> sends.find(next.sendId)?.kind ?: BurnerComposeKind.NEW
        }
        if (session.controller != null) {
            refresh()
        }
        render()
    }

    /** Try again: reads everything again, and waits for the sdk's mail again. */
    fun retry() = session.retry()

    /** The address it goes out from. */
    fun chooseFrom(address: String) = edit { it.copy(from = address) }

    /** The person types into a field of addresses. */
    fun typeRecipients(field: BurnerRecipientField, text: String) =
        edit { it.with(field, burnerTyped(it.field(field), text.take(settings.recipientTextMaxCharCount))) }

    /** The person is done with a field of addresses. */
    fun enterRecipients(field: BurnerRecipientField) =
        edit { it.with(field, burnerEntered(it.field(field))) }

    fun removeRecipient(field: BurnerRecipientField, address: String) =
        edit { it.with(field, burnerRemoved(it.field(field), address)) }

    fun editSubject(text: String) = edit { it.copy(subject = burnerSubject(text, settings)) }

    /** False where it is more than one message holds: nothing of it was taken. */
    fun editText(text: String): Boolean {
        if (!started || locked()) {
            return false
        }
        if (settings.textMaxCharCount < text.length && form.text.length < text.length) {
            textFull = true
            render()
            return false
        }
        edit { it.copy(text = text) }
        return true
    }

    /** Try again, on a message that could not be checked. */
    fun checkAgain() {
        askCheck(0)
        render()
    }

    /** Send, and Send again once another device approved it. */
    fun send() {
        if (!started || session.controller == null) {
            return
        }
        form = form.entered()
        val draft = burnerDraft(form, settings)
        if (draft != null) {
            val id = sends.send(session.owner, sendId, kind, form, draft, outside(draft))
            if (id.isNotEmpty()) {
                sendId = id
            }
            followLock()
        }
        render()
    }

    /** The person changes a message that waits for an approval. */
    fun editWaiting() = sends.edit(sendId)

    /** The person throws it away, or is done with one that went. */
    fun discard() {
        discarded = true
        if (sendId.isNotEmpty()) {
            sends.discard(sendId)
        }
        render()
    }

    /** Try again, on what became of it. */
    fun retryOutcomes() = sends.refreshOutcomes(sendId)

    /** The screen is gone: what was written is kept, the controller closes, and nothing updates. */
    fun close() {
        if (session.closed) {
            return
        }
        keep()
        sends.unwatch(watcher)
        session.close()
        // nothing of the person stays in what the screen last drew
        ui = BurnerComposeUi()
    }

    private fun keep() {
        if (!started || discarded) {
            return
        }
        val entered = form.entered()
        if (burnerWritten(entered, start)) {
            sends.keep(session.owner, sendId, kind, entered)
        } else if (send?.stage == BurnerSendStage.Draft) {
            // the person emptied it
            sends.discard(sendId)
        }
    }

    private fun edit(change: (BurnerComposeForm) -> BurnerComposeForm) {
        if (!started || locked()) {
            return
        }
        val next = change(form)
        if (next == form && !textFull) {
            return
        }
        form = next
        textFull = false
        if (send?.stage is BurnerSendStage.Refused) {
            // what was refused was another message
            sends.keep(session.owner, sendId, kind, form)
        }
        askCheck(settings.checkDelayMillis)
        render()
    }

    private fun refresh() {
        startForm()
        bookReads.read()
        if (messageId.isNotEmpty() && message == null) {
            messageReads.read()
        }
        if (session.visible) {
            send?.takeIf { burnerOutcomesOpen(it) }?.let { sends.refreshOutcomes(it.id) }
        }
        askCheck(0)
    }

    private fun onBook(answer: BurnerRead<BurnerBook>) {
        when (answer) {
            is BurnerRead.Ok -> {
                session.mailFound()
                book = answer.value
                bookFailure = null
                startForm()
                fillFrom()
            }
            is BurnerRead.Failed -> {
                // the book read last stays
                bookFailure = answer.failure
                session.waitForMail(answer.failure)
            }
        }
    }

    private fun onMessage(answer: BurnerRead<BurnerMessage>) {
        when (answer) {
            is BurnerRead.Ok -> {
                session.mailFound()
                message = answer.value
                messageFailure = null
                startForm()
            }
            is BurnerRead.Failed -> {
                messageFailure = answer.failure
                session.waitForMail(answer.failure)
            }
        }
    }

    // fills the form in, once, when what it needs is there
    private fun startForm() {
        val held = place
        if (started || held == null || session.controller == null) {
            return
        }
        val source = message
        val next = when (held) {
            is BurnerComposePlace.New -> if (book == null) return else BurnerComposeForm()
            is BurnerComposePlace.Reply ->
                // an answer from a category's address cannot be sent yet
                if (source == null || source.mail.burnerLabel.isNotEmpty()) {
                    return
                } else {
                    burnerReplyForm(source, words, settings)
                }
            is BurnerComposePlace.Forward ->
                if (source == null) return else burnerForwardForm(source, words, settings)
            is BurnerComposePlace.Kept -> {
                val kept = sends.find(held.sendId) ?: return
                sendId = kept.id
                kind = kept.kind
                kept.form
            }
        }
        started = true
        starts += 1
        form = next
        // all of a message the Outbox holds is the person's own words
        start = if (held is BurnerComposePlace.Kept) BurnerComposeForm() else next
        wasLocked = locked()
        fillFrom()
    }

    private fun fillFrom() {
        val froms = book?.let { burnerFroms(it) } ?: return
        if (!started || form.from.isNotEmpty() || locked()) {
            return
        }
        val asked = when (val held = place) {
            is BurnerComposePlace.New -> held.from
            // never a category's address, which is no address to write from
            is BurnerComposePlace.Forward -> message?.mail?.address.orEmpty()
            is BurnerComposePlace.Reply, is BurnerComposePlace.Kept, null -> ""
        }
        form = form.copy(from = burnerDefaultFrom(froms, asked = asked, last = sends.lastFrom))
        askCheck(0)
    }

    // the message cannot be changed now
    private fun locked(): Boolean = when (send?.stage) {
        BurnerSendStage.Sending, BurnerSendStage.Waiting, BurnerSendStage.AwaitingApproval, is BurnerSendStage.Sent -> true
        BurnerSendStage.Draft, is BurnerSendStage.Refused, null -> false
    }

    private fun onSends() {
        if (session.closed) {
            return
        }
        followLock()
        render()
    }

    // a message that is sent or waits is not checked; one that can be changed again is
    private fun followLock() {
        val isLocked = locked()
        if (isLocked != wasLocked) {
            wasLocked = isLocked
            askCheck(0)
        }
    }

    // asks for a check of the message as it is, once the typing rests
    private fun askCheck(delayMillis: Long) {
        stopCheck()
        if (!started || locked()) {
            return
        }
        val draft = burnerDraft(form, settings)
        if (draft == null) {
            // nothing that could be sent: nothing is said of it
            dropCheck()
            return
        }
        // one that was checked as it is
        val same = draft == checkedDraft && checkFailure == null
        if (same || session.controller == null || !session.visible) {
            return
        }
        checking = true
        val asked = checks
        if (delayMillis <= 0) {
            check(asked, draft)
        } else {
            checkTimer = schedule(delayMillis) {
                checkTimer = null
                check(asked, draft)
            }
        }
    }

    private fun check(asked: Long, draft: BurnerDraft) {
        val started = session.call<BurnerRead<List<BurnerDomainCheck>>>(
            { opened, answer -> opened.check(draft, answer) },
        ) { answer ->
            if (asked == checks) {
                onCheck(draft, answer)
                render()
            }
        }
        if (!started) {
            checking = false
        }
    }

    private fun onCheck(draft: BurnerDraft, answer: BurnerRead<List<BurnerDomainCheck>>) {
        checking = false
        when (answer) {
            is BurnerRead.Ok -> {
                session.mailFound()
                checkedDraft = draft
                checked = answer.value
                checkFailure = null
            }
            is BurnerRead.Failed -> {
                dropCheck()
                checkFailure = answer.failure
                session.waitForMail(answer.failure)
            }
        }
    }

    // what is on its way answers nobody; what was answered stays
    private fun stopCheck() {
        checks += 1
        checkTimer?.cancel()
        checkTimer = null
        checking = false
    }

    private fun dropCheck() {
        checkedDraft = null
        checked = null
        checkFailure = null
    }

    // the domains outside the network, where this very message was checked
    private fun outside(draft: BurnerDraft): Set<String>? =
        if (draft == checkedDraft) checked?.mapTo(mutableSetOf()) { it.domain.lowercase() } else null

    private fun forget() {
        book = null
        bookFailure = null
        message = null
        messageFailure = null
        started = false
        start = BurnerComposeForm()
        form = BurnerComposeForm()
        textFull = false
        sendId = ""
        wasLocked = false
        discarded = false
        stopCheck()
        dropCheck()
    }

    private fun render() {
        if (session.closed) {
            return
        }
        val held = place
        val facts = BurnerComposeFacts(
            host = session.host,
            open = session.controller != null,
            owned = session.owner.isNotEmpty(),
            waitsForMail = session.waitsForMail(messageFailure ?: bookFailure ?: checkFailure),
            place = held ?: BurnerComposePlace.New(from = ""),
            kind = kind,
            book = book,
            bookFailure = bookFailure,
            message = message,
            messageFailure = messageFailure,
            started = started,
            form = form,
            written = burnerWritten(form, start),
            textFull = textFull,
            check = BurnerCheckState(domains = checked, failure = checkFailure, checking = checking),
            send = send,
        )
        val body = burnerComposeBody(facts, settings)
        ui = BurnerComposeUi(
            kind = kind,
            body = body,
            banner = burnerComposeBanner(facts, body),
            starts = starts,
        )
    }
}
