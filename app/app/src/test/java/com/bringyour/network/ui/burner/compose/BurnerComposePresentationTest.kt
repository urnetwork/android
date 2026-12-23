package com.bringyour.network.ui.burner.compose

import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.burner.BurnerAddress
import com.bringyour.network.ui.burner.BurnerAddressKind
import com.bringyour.network.ui.burner.BurnerAttachment
import com.bringyour.network.ui.burner.BurnerBanner
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerCoverage
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerLabel
import com.bringyour.network.ui.burner.BurnerMail
import com.bringyour.network.ui.burner.BurnerMessage
import com.bringyour.network.ui.burner.BurnerPerson
import com.bringyour.network.ui.burner.BurnerVerdict
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Writing a message and what became of it, as data: what the screen shows for
 * every state of the host and every answer of the sdk's.
 */
class BurnerComposePresentationTest {

    private val settings = BurnerComposeSettings.default()

    // synthetic, as the sdk's own tests have it
    private val size = 1_049_600L
    private val cap = 1_048_576L

    private val book = BurnerBook(
        coverage = BurnerCoverage.INDEXER,
        coverageCopy = "",
        addresses = listOf(
            BurnerAddress("admin@net.example", BurnerAddressKind.ADMIN, known = true, mine = true),
            BurnerAddress("sam@net.example", BurnerAddressKind.ID, known = true, mine = true),
        ),
        groups = listOf(),
        categories = listOf(),
        people = listOf(BurnerPerson("1", "owner", me = true)),
        unavailable = mapOf(),
    )

    private fun message(burnerLabel: String = "", attachments: List<BurnerAttachment> = listOf()) = BurnerMessage(
        mail = BurnerMail(
            id = "202611/4d01", address = "sam@net.example", burnerLabel = burnerLabel, timeMillis = 0, from = "dana@sender.example",
            subject = "", snippet = "", attachmentCount = 0, seen = true, flagged = false, trash = false, archived = false, sent = false,
            spam = false, spamReason = null, spamScore = 0, verdict = BurnerVerdict.NONE, label = BurnerLabel.VALIDATED, code = "",
        ),
        headers = listOf(), text = "", attachments = attachments, labelStatement = "", replyFrom = "sam@net.example",
    )

    private val form = BurnerComposeForm(
        from = "sam@net.example",
        to = BurnerRecipients(listOf("someone@plain.example")),
        subject = "s",
        text = "t",
    )

    private fun facts(
        host: SidecarHostState = SidecarHostState.Online,
        open: Boolean = true,
        owned: Boolean = true,
        waitsForMail: Boolean = false,
        place: BurnerComposePlace = BurnerComposePlace.New(""),
        kind: BurnerComposeKind = BurnerComposeKind.NEW,
        book: BurnerBook? = this.book,
        bookFailure: BurnerFailure? = null,
        message: BurnerMessage? = null,
        messageFailure: BurnerFailure? = null,
        started: Boolean = true,
        form: BurnerComposeForm = this.form,
        written: Boolean = true,
        textFull: Boolean = false,
        check: BurnerCheckState = BurnerCheckState(),
        send: BurnerSend? = null,
    ) = BurnerComposeFacts(
        host, open, owned, waitsForMail, place, kind, book, bookFailure, message, messageFailure, started, form, written, textFull, check, send,
    )

    private fun body(facts: BurnerComposeFacts) = burnerComposeBody(facts, settings)

    private fun view(facts: BurnerComposeFacts) = (body(facts) as BurnerComposeBody.Form).view

    private fun send(stage: BurnerSendStage, form: BurnerComposeForm = this.form, maybeSent: Boolean = false, outside: Set<String>? = null) =
        BurnerSend("1", BurnerComposeKind.NEW, form, stage, outside, maybeSent)

    private fun check(
        domain: String = "plain.example",
        mode: BurnerSendMode = BurnerSendMode.DATA,
        prediction: BurnerPrediction = BurnerPrediction.TOO_LARGE,
        byteCount: Long = size,
        capByteCount: Long = cap,
        delayMillis: Long = 0,
    ) = BurnerDomainCheck(domain, mode, byteCount, capByteCount, prediction, delayMillis)

    private fun outcome(
        kind: BurnerOutcomeKind,
        domain: String = "plain.example",
        byteCount: Long = 0,
        capByteCount: Long = 0,
        retryAtMillis: Long = 0,
        replyCode: Int = 0,
        readable: Boolean = false,
    ) = BurnerDomainOutcome(domain, kind, byteCount, capByteCount, retryAtMillis, replyCode, readable)

    private fun sent(vararg outcomes: BurnerDomainOutcome) =
        BurnerSendStage.Sent("id", BurnerOutcomes.Read(outcomes.toList()))

    @Test
    fun theWordsAreTheSdks() {
        assertEquals(
            listOf(Sdk.SidecarSendModeBdat, Sdk.SidecarSendModeData, Sdk.SidecarSendModeUnknown),
            BurnerSendMode.entries.map { it.word },
        )
        assertEquals(
            listOf(Sdk.SidecarSendPredictionOk, Sdk.SidecarSendPredictionTooLarge, Sdk.SidecarSendPredictionUnknown),
            BurnerPrediction.entries.map { it.word },
        )
        assertEquals(
            listOf(
                Sdk.SidecarSendOutcomeSent, Sdk.SidecarSendOutcomeQueued, Sdk.SidecarSendOutcomeDeferred,
                Sdk.SidecarSendOutcomeTooLarge, Sdk.SidecarSendOutcomeRefused, Sdk.SidecarSendOutcomeTlsRefused,
                Sdk.SidecarSendOutcomeFailed, Sdk.SidecarSendOutcomeUnknown,
            ),
            BurnerOutcomeKind.entries.map { it.word },
        )
    }

    @Test
    fun aWordTheAppDoesNotKnowClaimsNothing() {
        for (word in listOf(null, "", "delivered", "OK", "Sent")) {
            assertEquals(BurnerSendMode.UNKNOWN, burnerSendMode(word))
            assertEquals(BurnerPrediction.UNKNOWN, burnerPrediction(word))
            assertEquals(BurnerOutcomeKind.UNKNOWN, burnerOutcomeKind(word))
        }
        assertEquals(BurnerOutcomeKind.TLS_REFUSED, burnerOutcomeKind("tls_refused"))
    }

    @Test
    fun aSendHeldByTheDayLimitNamesIt() {
        val limit = burnerSendLimit("smtp_connections_per_day", 5)
        assertEquals(BurnerSendLimit(BurnerSendLimitKind.SENDS, 5), limit)
        assertEquals(BurnerSendLimitKind.RECIPIENTS, burnerSendLimit("smtp_recipients_per_day", 100)?.kind)
        assertEquals(BurnerSendLimitKind.BYTES, burnerSendLimit("smtp_bytes_per_day", 50_000_000)?.kind)
        val held = outcome(BurnerOutcomeKind.DEFERRED, retryAtMillis = 7)
        assertEquals(BurnerOutcomeLine.Deferred(7, limit), burnerOutcomeRow(held.copy(limit = limit), listOf()).line)
        assertEquals(BurnerOutcomeLine.Deferred(7), burnerOutcomeRow(held, listOf()).line)
        // no limit, and one the app does not know, leave the time alone
        assertEquals(null, burnerSendLimit("", 0))
        assertEquals(null, burnerSendLimit("smtp_connections_per_day", 0))
        assertEquals(null, burnerSendLimit("smtp_messages_per_moon", 3))
    }

    @Test
    fun aHostThatCannotRunSaysSoWhateverWasWritten() {
        for (host in listOf(
            SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Locked, SidecarHostState.Revoked,
            SidecarHostState.Unenrolled(""), SidecarHostState.Unavailable("x", "synthetic"),
        )) {
            assertEquals(BurnerComposeBody.Host(sidecarStateWords(host)), body(facts(host = host)))
            assertEquals(BurnerComposeBody.Host(sidecarStateWords(host)), body(facts(host = host, send = send(sent()))))
        }
        // over a background what was written stays, and nothing can be sent
        for (host in listOf(SidecarHostState.Paused, SidecarHostState.Starting)) {
            assertFalse(view(facts(host = host, open = false)).canSend)
        }
        assertTrue(view(facts(host = SidecarHostState.Offline(""))).canSend)
    }

    @Test
    fun beforeTheFormIsFilledInTheScreenWaitsOrSaysWhy() {
        val reply = BurnerComposePlace.Reply("202611/4d01")
        val before = facts(started = false, book = null, written = false)
        assertEquals(BurnerComposeBody.Loading, body(before))
        assertEquals(BurnerComposeBody.Loading, body(before.copy(open = false)))
        assertEquals(
            BurnerComposeBody.Host(sidecarStateWords(SidecarHostState.Starting)),
            body(before.copy(open = false, host = SidecarHostState.Starting)),
        )
        val noMail = BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")
        assertEquals(BurnerComposeBody.Loading, body(before.copy(bookFailure = noMail, waitsForMail = true)))
        assertEquals(BurnerComposeBody.NotReady, body(before.copy(bookFailure = noMail)))
        assertEquals(
            BurnerComposeBody.Failed("synthetic"),
            body(before.copy(bookFailure = BurnerFailure("MAIL_UNAVAILABLE", "synthetic"))),
        )
        assertEquals(
            BurnerComposeBody.Failed("synthetic"),
            body(before.copy(place = reply, messageFailure = BurnerFailure("MAIL_UNAVAILABLE", "synthetic"))),
        )
        assertEquals(
            BurnerComposeBody.Gone,
            body(before.copy(place = reply, messageFailure = BurnerFailure(BurnerFailure.CODE_INVALID, "no such entry"))),
        )
        assertEquals(BurnerComposeBody.Gone, body(before.copy(place = BurnerComposePlace.Kept("1"))))
    }

    @Test
    fun anAnswerFromACategorysAddressIsComing() {
        val facts = facts(
            started = false, place = BurnerComposePlace.Reply("1"), kind = BurnerComposeKind.REPLY, message = message("heron-0937"),
        )
        assertEquals(BurnerComposeBody.Coming, body(facts))
        // sending it on goes out from another address, so it can be written
        assertFalse(burnerComingReply(facts.copy(kind = BurnerComposeKind.FORWARD)))
        assertFalse(burnerComingReply(facts.copy(message = message())))
        assertFalse(burnerComingReply(facts.copy(message = null)))
    }

    @Test
    fun withNoAddressThereIsNothingToWriteFrom() {
        val none = facts(book = book.copy(addresses = listOf()), form = BurnerComposeForm(), written = false)
        assertEquals(BurnerComposeBody.NoAddress, body(none))
        // what was written is never taken away
        assertTrue(body(none.copy(written = true)) is BurnerComposeBody.Form)
        // whose the addresses are could not be read
        assertEquals(
            BurnerComposeBody.Failed("synthetic"),
            body(none.copy(book = book.copy(unavailable = mapOf(BurnerBookPart.PEOPLE to BurnerFailure("MAIL_UNAVAILABLE", "synthetic"))))),
        )
    }

    @Test
    fun theFormSaysWhatStandsInItsWay() {
        val plain = view(facts())
        assertEquals(listOf("sam@net.example", "admin@net.example"), plain.froms)
        assertTrue(plain.canSend)
        assertTrue(plain.canDiscard)
        assertFalse(plain.locked)
        assertNull(plain.result)
        // an answer's own address stands with the person's
        assertEquals("bot@net.example", view(facts(form = form.copy(from = "bot@net.example"))).froms.first())

        val wrong = view(facts(form = form.copy(to = BurnerRecipients(listOf("wrong", "someone@plain.example"), typed = "half"))))
        assertEquals(listOf("wrong"), wrong.badAddresses)
        assertFalse(wrong.canSend)

        val many = view(facts(form = form.copy(cc = BurnerRecipients((1..settings.recipientMaxCount).map { "a$it@x.example" }))))
        assertTrue(many.tooMany)
        assertFalse(many.canSend)

        assertTrue(view(facts(textFull = true)).textFull)
        assertFalse(view(facts(form = form.copy(from = ""))).canSend)
        assertFalse(view(facts(open = false)).canSend)
        assertFalse(view(facts(owned = false)).canSend)
        assertFalse(view(facts(written = false)).canDiscard)
    }

    @Test
    fun onlyAMessageSentOnLeavesItsFilesBehind() {
        val files = listOf(BurnerAttachment("a.pdf", "application/pdf", 1))
        assertTrue(view(facts(kind = BurnerComposeKind.FORWARD, message = message(attachments = files))).leavesFiles)
        assertFalse(view(facts(kind = BurnerComposeKind.FORWARD, message = message())).leavesFiles)
        assertFalse(view(facts(kind = BurnerComposeKind.REPLY, message = message(attachments = files))).leavesFiles)
    }

    @Test
    fun aMessageOnItsWayOrWaitingForAnApprovalIsLocked() {
        val sending = view(facts(send = send(BurnerSendStage.Sending), check = BurnerCheckState(listOf(check()))))
        assertTrue(sending.locked)
        assertTrue(sending.sending)
        assertFalse(sending.canSend)
        assertFalse(sending.canDiscard)
        assertEquals(listOf<BurnerCheckLine>(), sending.lines)

        val waiting = view(facts(send = send(BurnerSendStage.Waiting)))
        assertEquals(BurnerSendResult.Waiting, waiting.result)
        assertTrue(waiting.locked)
        // the same words again, once another device approved them
        assertTrue(waiting.canSend)
        assertTrue(waiting.canDiscard)
        assertFalse(waiting.maybeSent)

        val completing = view(facts(send = send(BurnerSendStage.AwaitingApproval)))
        assertEquals(BurnerSendResult.AwaitingApproval, completing.result)
        assertTrue(completing.locked)
        assertFalse(completing.canSend)
        assertFalse(completing.canDiscard)
        assertEquals(BurnerOutboxState.AWAITING_APPROVAL, burnerOutboxState(send(BurnerSendStage.AwaitingApproval)))
        assertEquals(R.string.waiting_for_approval, burnerOutboxWord(BurnerOutboxState.AWAITING_APPROVAL))
    }

    @Test
    fun aMessageThatMayHaveGoneIsNeverCalledNotSent() {
        val refused = view(facts(send = send(BurnerSendStage.Refused("synthetic"))))
        assertEquals(BurnerSendResult.Refused("synthetic"), refused.result)
        assertFalse(refused.maybeSent)
        assertFalse(refused.locked)
        val maybe = view(facts(send = send(BurnerSendStage.Refused("synthetic"), maybeSent = true)))
        assertTrue(maybe.maybeSent)
        // it is still said once the person changed it
        assertTrue(view(facts(send = send(BurnerSendStage.Draft, maybeSent = true))).maybeSent)
        assertFalse(view(facts(send = send(BurnerSendStage.Sending, maybeSent = true))).maybeSent)
    }

    @Test
    fun theLinesWhileWritingAreTheDesignsForTheDomainsNamed() {
        val recipients = listOf("a@plain.example", "b@CHUNKING.example")
        assertEquals(
            listOf(
                BurnerCheckLine.TooLarge("plain.example", burnerSize(size, roundUp = true), burnerSize(cap, roundUp = false)),
                BurnerCheckLine.MaybeTooLarge("chunking.example", burnerSize(size, roundUp = true), burnerSize(cap, roundUp = false)),
            ),
            burnerCheckLines(
                listOf(
                    check(),
                    check("chunking.example", BurnerSendMode.UNKNOWN, BurnerPrediction.UNKNOWN),
                    // the person took this one out
                    check("gone.example"),
                ),
                recipients,
            ),
        )
        assertEquals(
            listOf(BurnerCheckLine.Slow("plain.example", BurnerDelay(0, 40))),
            burnerCheckLines(listOf(check(prediction = BurnerPrediction.OK, delayMillis = 2_400_000)), recipients),
        )
        // no line: a server that takes any size, no delay, under the cap, and no cap
        for (silent in listOf(
            check(mode = BurnerSendMode.BDAT, prediction = BurnerPrediction.OK, delayMillis = 30_000),
            check(prediction = BurnerPrediction.OK),
            check(prediction = BurnerPrediction.UNKNOWN, byteCount = 10, capByteCount = 20),
            check(capByteCount = 0),
        )) {
            assertEquals(listOf<BurnerCheckLine>(), burnerCheckLines(listOf(silent), recipients))
        }
        // and a message too large for one domain still goes to the rest
        assertTrue(view(facts(check = BurnerCheckState(listOf(check())))).canSend)
    }

    @Test
    fun aCheckThatFailedSaysWhetherSendWouldToo() {
        for (code in listOf("MAIL_INVALID", "MAIL_REFUSED", "MAIL_NO_MAILBOX", "MAIL_NOT_CONSENTED")) {
            assertEquals(BurnerCheckFailure(refused = true, message = "synthetic"), burnerCheckFailure(BurnerFailure(code, "synthetic")))
        }
        for (code in listOf("MAIL_UNAVAILABLE", BurnerFailure.CODE_NO_MAIL, "error", "")) {
            assertFalse(code, burnerCheckFailure(BurnerFailure(code, "")).refused)
        }
        val failed = facts(check = BurnerCheckState(failure = BurnerFailure("MAIL_REFUSED", "synthetic")))
        assertEquals(BurnerCheckFailure(true, "synthetic"), view(failed).checkFailure)
        // the core decides at the send: a check stops nothing
        assertTrue(view(failed).canSend)
        assertNull(view(failed.copy(waitsForMail = true)).checkFailure)
        assertNull(view(failed.copy(send = send(BurnerSendStage.Waiting))).checkFailure)
    }

    @Test
    fun theBannerSaysWhatKeepsTheMessageFromGoing() {
        fun banner(facts: BurnerComposeFacts) = burnerComposeBanner(facts, body(facts))
        assertNull(banner(facts()))
        val offline = SidecarHostState.Offline("")
        assertEquals(BurnerBanner.Host(sidecarStateWords(offline)), banner(facts(host = offline)))
        assertEquals(BurnerBanner.Host(sidecarStateWords(offline)), banner(facts(host = offline, send = send(sent()))))
        assertNull(banner(facts(host = offline, started = false, book = null)))
        // with no book there is no address to choose
        val failure = BurnerFailure("MAIL_UNAVAILABLE", "synthetic")
        assertEquals(BurnerBanner.Stale("synthetic"), banner(facts(book = null, bookFailure = failure)))
        assertNull(banner(facts(book = null, bookFailure = failure, waitsForMail = true)))
        assertNull(banner(facts(bookFailure = failure)))
    }

    @Test
    fun eachDomainsOutcomeIsTheDesignsLine() {
        fun line(outcome: BurnerDomainOutcome) = burnerOutcomeRow(outcome, listOf()).line
        assertEquals(BurnerOutcomeLine.Sent, line(outcome(BurnerOutcomeKind.SENT)))
        assertEquals(BurnerOutcomeLine.Queued, line(outcome(BurnerOutcomeKind.QUEUED)))
        assertEquals(BurnerOutcomeLine.Deferred(7), line(outcome(BurnerOutcomeKind.DEFERRED, retryAtMillis = 7)))
        assertEquals(
            BurnerOutcomeLine.TooLarge("plain.example", burnerSize(size, roundUp = true), burnerSize(cap, roundUp = false)),
            line(outcome(BurnerOutcomeKind.TOO_LARGE, byteCount = size, capByteCount = cap)),
        )
        assertEquals(BurnerOutcomeLine.TooLargePlain("plain.example"), line(outcome(BurnerOutcomeKind.TOO_LARGE)))
        assertEquals(BurnerOutcomeLine.Refused("plain.example", 554), line(outcome(BurnerOutcomeKind.REFUSED, replyCode = 554)))
        assertEquals(BurnerOutcomeLine.Refused("plain.example", 0), line(outcome(BurnerOutcomeKind.REFUSED)))
        assertEquals(BurnerOutcomeLine.TlsRefused("plain.example"), line(outcome(BurnerOutcomeKind.TLS_REFUSED)))
        assertEquals(BurnerOutcomeLine.Failed("plain.example"), line(outcome(BurnerOutcomeKind.FAILED)))
        assertEquals(BurnerOutcomeLine.Unknown, line(outcome(BurnerOutcomeKind.UNKNOWN)))
    }

    @Test
    fun theLabelOfMailAnEdgeCouldReadStaysWithMailThatWent() {
        assertTrue(burnerOutcomeRow(outcome(BurnerOutcomeKind.SENT, readable = true), listOf()).readable)
        assertFalse(burnerOutcomeRow(outcome(BurnerOutcomeKind.SENT), listOf()).readable)
        // what was not sent was read by nobody
        for (kind in BurnerOutcomeKind.entries.filter { it != BurnerOutcomeKind.SENT }) {
            assertFalse(kind.name, burnerOutcomeRow(outcome(kind, readable = true), listOf()).readable)
        }
    }

    @Test
    fun whatBecameOfAMessageNamesEachOfItsRecipientsOnce() {
        val written = form.copy(
            to = BurnerRecipients(listOf("a@plain.example", "b@Plain.example")),
            bcc = BurnerRecipients(listOf("c@chunking.example", "dana@net.example")),
        )
        val view = (body(
            facts(
                send = send(
                    sent(outcome(BurnerOutcomeKind.SENT), outcome(BurnerOutcomeKind.QUEUED, "chunking.example")),
                    form = written,
                ),
            ),
        ) as BurnerComposeBody.Sent).view
        assertEquals("sam@net.example", view.from)
        assertEquals("s", view.subject)
        val rows = view.outcomes as BurnerSentOutcomes.Rows
        assertEquals(
            listOf(listOf("a@plain.example", "b@Plain.example"), listOf("c@chunking.example")),
            rows.domains.map { it.recipients },
        )
        // which of the network's people got it the sdk does not say
        assertEquals(BurnerInsideRow(listOf("dana@net.example"), delivered = false), rows.inside)
    }

    @Test
    fun mailThatStayedInsideIsDeliveredOnlyWhereItCanBeNobodyElse() {
        fun inside(vararg recipients: String) = (burnerSentView(
            send(BurnerSendStage.Draft, form = form.copy(to = BurnerRecipients(recipients.toList()))),
            BurnerSendStage.Sent("id", BurnerOutcomes.Inside),
        ).outcomes as BurnerSentOutcomes.Rows)
        assertEquals(BurnerInsideRow(listOf("dana@net.example"), delivered = true), inside("dana@net.example").inside)
        assertEquals(
            BurnerInsideRow(listOf("dana@net.example", "alex@net.example"), delivered = false),
            inside("dana@net.example", "alex@net.example").inside,
        )
        assertEquals(listOf<BurnerOutcomeRow>(), inside("dana@net.example").domains)
    }

    @Test
    fun anOutcomeThatIsNotReadYetOrCannotBeIsNoOutcome() {
        fun outcomes(outcomes: BurnerOutcomes) =
            (body(facts(send = send(BurnerSendStage.Sent("id", outcomes)))) as BurnerComposeBody.Sent).view.outcomes
        assertEquals(BurnerSentOutcomes.Loading, outcomes(BurnerOutcomes.Loading))
        assertEquals(BurnerSentOutcomes.Failed("synthetic"), outcomes(BurnerOutcomes.Failed("synthetic")))
    }

    @Test
    fun theOutboxSaysWhereEachMessageStands() {
        fun state(stage: BurnerSendStage, maybeSent: Boolean = false) = burnerOutboxState(send(stage, maybeSent = maybeSent))
        assertEquals(BurnerOutboxState.DRAFT, state(BurnerSendStage.Draft))
        assertEquals(BurnerOutboxState.MAYBE_SENT, state(BurnerSendStage.Draft, maybeSent = true))
        assertEquals(BurnerOutboxState.SENDING, state(BurnerSendStage.Sending))
        assertEquals(BurnerOutboxState.WAITING, state(BurnerSendStage.Waiting))
        assertEquals(BurnerOutboxState.NOT_SENT, state(BurnerSendStage.Refused("")))
        assertEquals(BurnerOutboxState.MAYBE_SENT, state(BurnerSendStage.Refused(""), maybeSent = true))
        assertEquals(BurnerOutboxState.SENT, state(sent(outcome(BurnerOutcomeKind.SENT))))
        assertEquals(BurnerOutboxState.SENT, state(BurnerSendStage.Sent("id", BurnerOutcomes.Inside)))
        for (kind in listOf(BurnerOutcomeKind.QUEUED, BurnerOutcomeKind.DEFERRED, BurnerOutcomeKind.UNKNOWN)) {
            assertEquals(kind.name, BurnerOutboxState.ON_WAY, state(sent(outcome(BurnerOutcomeKind.SENT), outcome(kind))))
        }
        for (kind in listOf(
            BurnerOutcomeKind.TOO_LARGE, BurnerOutcomeKind.REFUSED, BurnerOutcomeKind.TLS_REFUSED, BurnerOutcomeKind.FAILED,
        )) {
            assertEquals(kind.name, BurnerOutboxState.PROBLEM, state(sent(outcome(BurnerOutcomeKind.QUEUED), outcome(kind))))
        }
        // nothing was read: it is on its way, and neither sent nor failed
        assertEquals(BurnerOutboxState.ON_WAY, state(BurnerSendStage.Sent("id", BurnerOutcomes.Loading)))
        assertEquals(BurnerOutboxState.ON_WAY, state(BurnerSendStage.Sent("id", BurnerOutcomes.Failed(""))))
    }

    @Test
    fun theHomeNamesTheMostPressingAndCountsWhatIsNotDone() {
        fun ui(vararg stages: BurnerSendStage) = BurnerSendsUi(stages.mapIndexed { index, stage -> send(stage).copy(id = "$index") })
        assertNull(burnerOutboxLine(BurnerSendsUi()))
        assertNull(burnerOutboxLine(ui(sent(outcome(BurnerOutcomeKind.SENT)))))
        assertEquals(
            BurnerOutboxLine(2, BurnerOutboxState.DRAFT),
            burnerOutboxLine(ui(sent(outcome(BurnerOutcomeKind.SENT)), sent(outcome(BurnerOutcomeKind.QUEUED)), BurnerSendStage.Draft)),
        )
        assertEquals(
            BurnerOutboxLine(3, BurnerOutboxState.NOT_SENT),
            burnerOutboxLine(ui(BurnerSendStage.Waiting, BurnerSendStage.Refused(""), sent(outcome(BurnerOutcomeKind.FAILED)))),
        )
    }

    @Test
    fun theOutboxListsEachMessageByWhomItGoesTo() {
        val ui = BurnerSendsUi(listOf(send(BurnerSendStage.Waiting), send(BurnerSendStage.Draft, form = BurnerComposeForm()).copy(id = "2")))
        assertEquals(
            listOf(
                BurnerOutboxRow("1", listOf("someone@plain.example"), "s", BurnerOutboxState.WAITING),
                BurnerOutboxRow("2", listOf(), "", BurnerOutboxState.DRAFT),
            ),
            burnerOutboxRows(ui),
        )
        assertEquals("BurnerOutboxRow", burnerOutboxRows(ui).first().toString())
        assertEquals(R.string.burner_waiting, burnerOutboxWord(BurnerOutboxState.WAITING))
        assertEquals(BurnerOutboxState.entries.size, BurnerOutboxState.entries.map { burnerOutboxWord(it) }.toSet().size)
    }
}
