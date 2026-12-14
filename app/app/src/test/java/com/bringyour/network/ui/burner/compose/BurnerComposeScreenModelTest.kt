package com.bringyour.network.ui.burner.compose

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerAddress
import com.bringyour.network.ui.burner.BurnerAddressKind
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerCoverage
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerHeader
import com.bringyour.network.ui.burner.BurnerLabel
import com.bringyour.network.ui.burner.BurnerMail
import com.bringyour.network.ui.burner.BurnerMessage
import com.bringyour.network.ui.burner.BurnerPerson
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSchedule
import com.bringyour.network.ui.burner.BurnerTimer
import com.bringyour.network.ui.burner.BurnerVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The state machine behind the screen that writes a message, over fake
 * controllers: what it starts as, the check as the typing rests, sending and
 * what each answer leaves, and what leaving, a background and a sign-out
 * keep. Every answer is held until the test gives it, and time passes only
 * as the test runs a timer.
 */
class BurnerComposeScreenModelTest {

    private val posted = ArrayDeque<() -> Unit>()
    private val timers = mutableListOf<Timer>()
    private val controllers = mutableListOf<FakeController>()
    private val sent = ArrayDeque<Pair<BurnerDraft, (SidecarAnswer) -> Unit>>()
    private val results = ArrayDeque<Pair<String, (BurnerRead<List<BurnerDomainOutcome>>) -> Unit>>()
    private val settings = BurnerComposeSettings.default()
    private var ids = 0

    private class Timer(val delayMillis: Long, val block: () -> Unit) {
        var cancelled = false
    }

    private class FakeController(override val owner: String) : BurnerComposeController {
        val books = ArrayDeque<(BurnerRead<BurnerBook>) -> Unit>()
        val reads = ArrayDeque<Pair<String, (BurnerRead<BurnerMessage>) -> Unit>>()
        val checks = ArrayDeque<Pair<BurnerDraft, (BurnerRead<List<BurnerDomainCheck>>) -> Unit>>()
        var closed = false

        // the session's listeners on the sdk's attachments (AN-51)
        val watchers = mutableListOf<() -> Unit>()

        override fun watchComponents(changed: () -> Unit) {
            watchers.add(changed)
        }

        // the sdk attached a component: each listener is told, on the sdk's thread
        fun attached() = watchers.toList().forEach { it() }

        override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) = books.addLast(answer)

        override fun read(id: String, answer: (BurnerRead<BurnerMessage>) -> Unit) = reads.addLast(id to answer)

        override fun check(draft: BurnerDraft, answer: (BurnerRead<List<BurnerDomainCheck>>) -> Unit) =
            checks.addLast(draft to answer)

        override fun close() {
            closed = true
        }
    }

    private class FakeSidecar(val owner: String)

    private val post: (() -> Unit) -> Unit = { posted.addLast(it) }

    private val schedule: BurnerSchedule = { delayMillis, block ->
        Timer(delayMillis, block).also { timers.add(it) }.let { timer -> BurnerTimer { timer.cancelled = true } }
    }

    private val sends = BurnerSendsModel<FakeSidecar>(
        openController = { sidecar ->
            object : BurnerSendsController {
                override val owner = sidecar.owner

                override fun send(draft: BurnerDraft, answer: (SidecarAnswer) -> Unit) = sent.addLast(draft to answer)

                override fun result(sendId: String, answer: (BurnerRead<List<BurnerDomainOutcome>>) -> Unit) =
                    results.addLast(sendId to answer)

                override fun close() = Unit
            }
        },
        post = post,
        schedule = schedule,
        newId = { ids += 1; "kept-$ids" },
        settings = settings,
    )

    private val words = object : BurnerQuoteWords {
        override fun wrote(message: BurnerMessage) = "wrote:"

        override fun forwarded() = "forwarded"
    }

    private fun model() = BurnerComposeScreenModel<FakeSidecar>(
        openController = { sidecar -> FakeController(sidecar.owner).also { controllers.add(it) } },
        post = post,
        schedule = schedule,
        words = words,
        settings = settings,
        sends = sends,
    )

    private val controller: FakeController get() = controllers.last()

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    // the timers that are due now
    private fun runTimers() {
        val due = timers.filter { !it.cancelled }
        timers.clear()
        due.forEach { it.block() }
        runPosted()
    }

    private fun book(vararg own: String = arrayOf("sam@net.example")) = BurnerBook(
        coverage = BurnerCoverage.INDEXER,
        coverageCopy = "",
        addresses = own.map { BurnerAddress(it, BurnerAddressKind.ID, known = true, mine = true) },
        groups = listOf(),
        categories = listOf(),
        people = listOf(BurnerPerson("1", "member", me = true)),
        unavailable = mapOf(),
    )

    private fun message(burnerLabel: String = "", address: String = "sam@net.example") = BurnerMessage(
        mail = BurnerMail(
            id = "202611/4d01", address = address, burnerLabel = burnerLabel, timeMillis = 0, from = "Dana <dana@sender.example>",
            subject = "Plans", snippet = "", attachmentCount = 0, seen = true, flagged = false, trash = false, archived = false,
            sent = false, spam = false, spamReason = null, spamScore = 0, verdict = BurnerVerdict.NONE,
            label = BurnerLabel.VALIDATED, code = "",
        ),
        headers = listOf(BurnerHeader("From", "Dana <dana@sender.example>")),
        text = "Still on?", attachments = listOf(), labelStatement = "", replyFrom = address,
    )

    private fun open(model: BurnerComposeScreenModel<FakeSidecar>, owner: String = "a") {
        sends.setHost(SidecarHostState.Online)
        sends.setSidecar(FakeSidecar(owner))
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar(owner))
        model.setVisible(true)
    }

    private fun answerBook(book: BurnerBook = book()) {
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
    }

    private fun answerMessage(message: BurnerMessage = message()) {
        controller.reads.removeFirst().second(BurnerRead.Ok(message))
        runPosted()
    }

    private fun answerCheck(vararg domains: BurnerDomainCheck) {
        controller.checks.removeFirst().second(BurnerRead.Ok(domains.toList()))
        runPosted()
    }

    private fun answerSend(answer: SidecarAnswer) {
        sent.removeFirst().second(answer)
        runPosted()
    }

    private fun tooLarge(domain: String = "plain.example") =
        BurnerDomainCheck(domain, BurnerSendMode.DATA, 1_049_600, 1_048_576, BurnerPrediction.TOO_LARGE, 0)

    // a new message that could be sent as it is
    private fun written(): BurnerComposeScreenModel<FakeSidecar> {
        val model = model()
        model.setPlace(BurnerComposePlace.New(""))
        open(model)
        answerBook()
        model.typeRecipients(BurnerRecipientField.TO, "someone@plain.example,")
        model.editSubject("s")
        model.editText("t")
        return model
    }

    private fun view(model: BurnerComposeScreenModel<*>) = (model.ui.body as BurnerComposeBody.Form).view

    @Test
    fun aNewMessageWaitsForTheAddressesAndFillsInTheOnlyOne() {
        val model = model()
        model.setPlace(BurnerComposePlace.New(""))
        assertEquals(0, model.ui.starts)
        open(model)
        assertEquals(BurnerComposeBody.Loading, model.ui.body)
        // nothing is written before there is a form
        model.editSubject("early")
        assertFalse(model.editText("early"))
        answerBook()
        assertEquals("sam@net.example", view(model).form.from)
        assertEquals("", view(model).form.subject)
        assertEquals(1, model.ui.starts)
        assertEquals(BurnerComposeKind.NEW, model.ui.kind)
        // another message is another screen
        model.setPlace(BurnerComposePlace.Reply("1"))
        assertEquals(BurnerComposeKind.NEW, model.ui.kind)
    }

    @Test
    fun theInboxItWasOpenedFromIsItsAddressAndThePersonsChoiceStays() {
        val model = model()
        model.setPlace(BurnerComposePlace.New("receipts@net.example"))
        open(model)
        answerBook(book("receipts@net.example", "sam@net.example"))
        assertEquals("receipts@net.example", view(model).form.from)
        model.chooseFrom("sam@net.example")
        model.retry()
        answerBook(book("receipts@net.example", "sam@net.example"))
        assertEquals("sam@net.example", view(model).form.from)
        assertEquals(1, model.ui.starts)
    }

    @Test
    fun withSeveralAddressesThePersonSaysUntilTheyHaveWrittenFromOne() {
        val first = model()
        first.setPlace(BurnerComposePlace.New(""))
        open(first)
        answerBook(book("receipts@net.example", "sam@net.example"))
        assertEquals("", view(first).form.from)
        first.typeRecipients(BurnerRecipientField.TO, "someone@plain.example,")
        assertFalse(view(first).canSend)
        first.chooseFrom("sam@net.example")
        first.send()
        answerSend(SidecarAnswer.ApprovalPending("1"))
        val second = model()
        second.setPlace(BurnerComposePlace.New(""))
        open(second)
        answerBook(book("receipts@net.example", "sam@net.example"))
        assertEquals("sam@net.example", view(second).form.from)
    }

    @Test
    fun anAnswerIsFilledInOnceFromTheMessageItAnswers() {
        val model = model()
        model.setPlace(BurnerComposePlace.Reply("202611/4d01"))
        open(model)
        assertEquals("202611/4d01", controller.reads.single().first)
        answerBook()
        assertEquals(BurnerComposeBody.Loading, model.ui.body)
        answerMessage()
        assertEquals(listOf("dana@sender.example"), view(model).form.to.entered)
        assertEquals("\n\nwrote:\n> Still on?", view(model).form.text)
        assertFalse(view(model).canDiscard)
        model.editText("Yes.\n\nwrote:\n> Still on?")
        assertTrue(view(model).canDiscard)
        // another appearance reads the book and not the message, and changes nothing
        model.setVisible(false)
        model.setVisible(true)
        assertEquals(0, controller.reads.size)
        assertTrue(view(model).form.text.startsWith("Yes."))
    }

    @Test
    fun anAnswerFromACategorysAddressIsNeverFilledIn() {
        val model = model()
        model.setPlace(BurnerComposePlace.Reply("202611/4d01"))
        open(model)
        answerBook()
        answerMessage(message(burnerLabel = "heron-0937", address = "bank@heron-0937.net.example"))
        assertEquals(BurnerComposeBody.Coming, model.ui.body)
        model.editSubject("s")
        model.send()
        assertEquals(0, sent.size)
        model.close()
        assertEquals(BurnerSendsUi(), sends.ui)
    }

    @Test
    fun aMessageSentOnGoesOutFromWhereItLandedAndNeverFromACategory() {
        val model = model()
        model.setPlace(BurnerComposePlace.Forward("202611/4d01"))
        open(model)
        answerMessage(message(address = "receipts@net.example"))
        assertEquals("", view(model).form.from)
        answerBook(book("receipts@net.example", "sam@net.example"))
        assertEquals("receipts@net.example", view(model).form.from)
        assertEquals("Fwd: Plans", view(model).form.subject)

        val fromCategory = model()
        fromCategory.setPlace(BurnerComposePlace.Forward("202611/4d01"))
        open(fromCategory)
        answerBook(book("receipts@net.example", "sam@net.example"))
        answerMessage(message(burnerLabel = "heron-0937", address = "bank@heron-0937.net.example"))
        assertEquals("", view(fromCategory).form.from)
    }

    @Test
    fun theMessageIsCheckedOnceTheTypingRests() {
        val model = model()
        model.setPlace(BurnerComposePlace.New(""))
        open(model)
        answerBook()
        model.editText("t")
        runTimers()
        // there is nothing to check before it names somebody
        assertEquals(0, controller.checks.size)
        model.typeRecipients(BurnerRecipientField.TO, "someone@plain.example")
        assertEquals(settings.checkDelayMillis, timers.last { !it.cancelled }.delayMillis)
        model.editText("tt")
        model.editText("ttt")
        assertEquals(1, timers.count { !it.cancelled })
        assertEquals(0, controller.checks.size)
        runTimers()
        assertEquals("ttt", controller.checks.single().first.text)
        answerCheck(tooLarge())
        assertEquals(1, view(model).lines.size)
        // an edit that changes nothing asks nothing
        model.enterRecipients(BurnerRecipientField.TO)
        runTimers()
        assertEquals(0, controller.checks.size)
    }

    @Test
    fun anAnswerForAnEarlierMessageIsDroppedAndItsLinesStayUntilTheNext() {
        val model = written()
        runTimers()
        answerCheck(tooLarge())
        model.editText("more")
        runTimers()
        model.editText("even more")
        // the lines do not flicker while the next answer is on its way
        assertEquals(1, view(model).lines.size)
        answerCheck()
        assertEquals(1, view(model).lines.size)
        runTimers()
        answerCheck()
        assertEquals(0, view(model).lines.size)
    }

    @Test
    fun aDomainThatWasTakenOutSaysNothing() {
        val model = written()
        runTimers()
        answerCheck(tooLarge())
        model.typeRecipients(BurnerRecipientField.CC, "b@chunking.example,")
        model.removeRecipient(BurnerRecipientField.TO, "someone@plain.example")
        assertEquals(0, view(model).lines.size)
        model.removeRecipient(BurnerRecipientField.CC, "b@chunking.example")
        runTimers()
        assertEquals(0, controller.checks.size)
    }

    @Test
    fun aCheckThatFailedSaysSoAndIsAskedAgain() {
        val model = written()
        runTimers()
        controller.checks.removeFirst().second(BurnerRead.Failed(BurnerFailure("MAIL_REFUSED", "synthetic")))
        runPosted()
        assertEquals(BurnerCheckFailure(refused = true, message = "synthetic"), view(model).checkFailure)
        model.checkAgain()
        answerCheck()
        assertNull(view(model).checkFailure)
        // one that answered is not asked again
        model.checkAgain()
        assertEquals(0, controller.checks.size)
    }

    @Test
    fun aHiddenScreenChecksNothingAndTheNextAppearanceDoes() {
        val model = written()
        model.setVisible(false)
        runTimers()
        assertEquals(0, controller.checks.size)
        model.setVisible(true)
        assertEquals(1, controller.checks.size)
        answerCheck()
        model.setVisible(false)
        model.setVisible(true)
        assertEquals(0, controller.checks.size)
    }

    @Test
    fun sendingLocksTheMessageAndWhatWentShowsWhatBecameOfIt() {
        val model = written()
        runTimers()
        answerCheck(tooLarge())
        model.send()
        assertTrue(view(model).sending)
        assertTrue(view(model).locked)
        assertEquals(setOf("plain.example"), sends.ui.sends.single().outside)
        model.editSubject("other")
        assertFalse(model.editText("other"))
        model.chooseFrom("other@net.example")
        model.removeRecipient(BurnerRecipientField.TO, "someone@plain.example")
        assertEquals("s", view(model).form.subject)
        model.send()
        assertEquals(1, sent.size)
        answerSend(SidecarAnswer.Done("send-1"))
        assertEquals(BurnerSentOutcomes.Loading, (model.ui.body as BurnerComposeBody.Sent).view.outcomes)
        results.removeFirst().second(
            BurnerRead.Ok(listOf(BurnerDomainOutcome("plain.example", BurnerOutcomeKind.QUEUED, 0, 0, 0, 0, readable = false))),
        )
        runPosted()
        val sentView = (model.ui.body as BurnerComposeBody.Sent).view
        assertEquals(BurnerOutboxState.ON_WAY, sentView.state)
        // nothing more is checked or kept of it
        runTimers()
        assertEquals(0, controller.checks.size)
        model.close()
        assertEquals(1, sends.ui.sends.size)
    }

    @Test
    fun aMessageOnItsWayIsNotCheckedAndOneThatCameBackIs() {
        val model = written()
        // the typing has not rested yet as the person sends it
        model.send()
        runTimers()
        assertEquals(0, controller.checks.size)
        answerSend(SidecarAnswer.Refused("MAIL_INVALID", "synthetic"))
        assertEquals(1, controller.checks.size)
        answerCheck(tooLarge())
        assertEquals(1, view(model).lines.size)
        // one on its way as the message is sent answers nobody
        model.editText("other")
        runTimers()
        model.send()
        answerCheck()
        answerSend(SidecarAnswer.Refused("MAIL_INVALID", "synthetic"))
        assertEquals(1, controller.checks.size)
        assertEquals("other", controller.checks.single().first.text)
    }

    @Test
    fun whatIsStillBeingTypedGoesToo() {
        val model = written()
        model.typeRecipients(BurnerRecipientField.BCC, "b@chunking.example")
        model.send()
        assertEquals(listOf("b@chunking.example"), sent.single().first.bcc)
        assertEquals("", view(model).form.bcc.typed)
    }

    @Test
    fun aMessageThatCannotBeReadIsNotAskedFor() {
        val model = written()
        model.typeRecipients(BurnerRecipientField.CC, "wrong")
        model.send()
        assertEquals(0, sent.size)
        // what was being typed is entered, so the person sees what is wrong
        assertEquals(listOf("wrong"), view(model).badAddresses)
    }

    @Test
    fun aMessageThatWaitsIsLockedSentAgainAsItIsAndUnlockedByThePerson() {
        val model = written()
        runTimers()
        answerCheck()
        model.send()
        answerSend(SidecarAnswer.ApprovalPending("1"))
        assertEquals(BurnerSendResult.Waiting, view(model).result)
        assertTrue(view(model).locked)
        assertFalse(model.editText("other"))
        val asked = view(model).form
        model.send()
        assertEquals(burnerDraft(asked, settings), sent.single().first)
        answerSend(SidecarAnswer.ApprovalPending("1"))
        model.editWaiting()
        assertFalse(view(model).locked)
        assertNull(view(model).result)
        assertTrue(model.editText("other"))
        model.send()
        assertEquals("other", sent.single().first.text)
        // it is the same message all along
        assertEquals(1, sends.ui.sends.size)
    }

    @Test
    fun aRefusedMessageSaysWhyUntilItIsChanged() {
        val model = written()
        model.send()
        answerSend(SidecarAnswer.Refused("MAIL_INVALID", "synthetic"))
        assertEquals(BurnerSendResult.Refused("synthetic"), view(model).result)
        assertFalse(view(model).maybeSent)
        model.editText("other")
        assertNull(view(model).result)
        model.send()
        answerSend(SidecarAnswer.Refused("MAIL_REFUSED", "synthetic"))
        assertTrue(view(model).maybeSent)
        model.editText("another")
        // an earlier try may still have sent it
        assertTrue(view(model).maybeSent)
    }

    @Test
    fun leavingKeepsWhatWasWrittenAndOnlyThat() {
        val empty = model()
        empty.setPlace(BurnerComposePlace.New(""))
        open(empty)
        answerBook()
        empty.close()
        assertEquals(BurnerSendsUi(), sends.ui)
        val answered = model()
        answered.setPlace(BurnerComposePlace.Reply("202611/4d01"))
        open(answered)
        answerMessage()
        answered.close()
        // an answer nobody wrote a word of is nothing to keep
        assertEquals(BurnerSendsUi(), sends.ui)

        val model = written()
        model.typeRecipients(BurnerRecipientField.CC, "b@chunking.example")
        model.close()
        val kept = sends.ui.sends.single()
        assertEquals(BurnerSendStage.Draft, kept.stage)
        assertEquals(listOf("b@chunking.example"), kept.form.cc.entered)
        assertEquals(BurnerComposeUi(), model.ui)
        // and nothing of it is kept twice
        model.close()
        assertEquals(1, sends.ui.sends.size)
    }

    @Test
    fun aKeptMessageIsWrittenOnWhereItWasLeft() {
        val first = written()
        first.close()
        val kept = sends.ui.sends.single()
        val model = model()
        model.setPlace(BurnerComposePlace.Kept(kept.id))
        open(model)
        // it waits for no book
        assertEquals("t", view(model).form.text)
        assertEquals("sam@net.example", view(model).form.from)
        answerBook()
        model.editText("more")
        model.close()
        assertEquals("more", sends.ui.sends.single().form.text)
        assertEquals(kept.id, sends.ui.sends.single().id)
    }

    @Test
    fun aKeptMessageThePersonEmptiesIsGone() {
        written().close()
        val model = model()
        model.setPlace(BurnerComposePlace.Kept(sends.ui.sends.single().id))
        open(model)
        answerBook()
        model.removeRecipient(BurnerRecipientField.TO, "someone@plain.example")
        model.editSubject("")
        model.editText("")
        model.close()
        assertEquals(BurnerSendsUi(), sends.ui)
    }

    @Test
    fun aMessageTheOutboxNoLongerHoldsIsGone() {
        val model = model()
        model.setPlace(BurnerComposePlace.Kept("gone"))
        open(model)
        assertEquals(BurnerComposeBody.Gone, model.ui.body)
    }

    @Test
    fun aKeptMessageThatWentShowsWhatBecameOfItAndReadsItAgain() {
        val first = written()
        first.send()
        answerSend(SidecarAnswer.Done("send-1"))
        first.close()
        results.clear()
        val model = model()
        model.setPlace(BurnerComposePlace.Kept(sends.ui.sends.single().id))
        // the Sidecar that was asked is still the one that is open
        open(model)
        assertTrue(model.ui.body is BurnerComposeBody.Sent)
        model.retryOutcomes()
        results.removeFirst().second(BurnerRead.Failed(BurnerFailure("MAIL_INVALID", "no such send")))
        runPosted()
        assertEquals(BurnerOutboxState.SENT, (model.ui.body as BurnerComposeBody.Sent).view.state)
    }

    @Test
    fun discardingKeepsNothing() {
        val model = written()
        model.discard()
        model.close()
        assertEquals(BurnerSendsUi(), sends.ui)

        val sentAway = written()
        sentAway.send()
        answerSend(SidecarAnswer.ApprovalPending("1"))
        sentAway.discard()
        sentAway.close()
        assertEquals(BurnerSendsUi(), sends.ui)
    }

    @Test
    fun aPasteOfAddressesIsReadUpToABoundWithRoomForEveryOneAMessageNames() {
        val model = written()
        model.typeRecipients(BurnerRecipientField.BCC, "x".repeat(settings.recipientTextMaxCharCount + 1))
        assertEquals(settings.recipientTextMaxCharCount, view(model).form.bcc.typed.length)
        // the most addresses, each the longest, and what stands between them
        assertTrue(settings.recipientMaxCount * (settings.addressMaxByteCount + 2) <= settings.recipientTextMaxCharCount)
    }

    @Test
    fun textPastWhatOneMessageHoldsIsNotTakenAndSaysSo() {
        val model = written()
        val most = "x".repeat(settings.textMaxCharCount)
        assertTrue(model.editText(most))
        assertFalse(view(model).textFull)
        assertFalse(model.editText(most + "y"))
        assertTrue(view(model).textFull)
        assertEquals(most, view(model).form.text)
        assertTrue(model.editText("short"))
        assertFalse(view(model).textFull)
    }

    @Test
    fun aMailThatIsNotThereYetIsWaitedForAndThenSaysSo() {
        val model = model()
        model.setPlace(BurnerComposePlace.New(""))
        open(model)
        val noMail = BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")
        val waits = { timers.count { !it.cancelled && it.delayMillis == settings.mail.home.session.mailWaitMillis } }
        controller.books.removeFirst()(BurnerRead.Failed(noMail))
        runPosted()
        assertEquals(BurnerComposeBody.Loading, model.ui.body)
        assertEquals(1, waits())
        // the wait runs out: the book is read once more, and mail is not ready
        runTimers()
        controller.books.removeFirst()(BurnerRead.Failed(noMail))
        runPosted()
        assertEquals(BurnerComposeBody.NotReady, model.ui.body)
        assertEquals(0, waits())
        model.retry()
        assertEquals(BurnerComposeBody.Loading, model.ui.body)
        answerBook()
        assertTrue(model.ui.body is BurnerComposeBody.Form)
    }

    @Test
    fun aMailTheSdkAttachesLateIsReadAtOnce() {
        val model = model()
        model.setPlace(BurnerComposePlace.New(""))
        open(model)
        controller.books.removeFirst()(BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")))
        runPosted()
        assertTrue(controller.books.isEmpty())
        // the sdk says it attached a component: the book is read again at once
        controller.attached()
        runPosted()
        answerBook()
        assertTrue(model.ui.body is BurnerComposeBody.Form)
        // mail is there: the wait is over
        assertTrue(timers.none { !it.cancelled && it.delayMillis == settings.mail.home.session.mailWaitMillis })
    }

    @Test
    fun aReadThatFoundNoMailBeforeAnotherFoundItIsReadAgainAtOnce() {
        val model = model()
        model.setPlace(BurnerComposePlace.Reply("202611/4d01"))
        open(model)
        // the book asked before the sdk attached mail, and the message after
        // it, past the attachment the sdk told
        controller.books.removeFirst()(BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")))
        runPosted()
        assertEquals(BurnerComposeBody.Loading, model.ui.body)
        assertTrue(controller.books.isEmpty())
        answerMessage()
        // mail is there: the book is read again at once, not when a wait runs out
        assertEquals(1, controller.books.size)
        assertTrue(timers.none { !it.cancelled && it.delayMillis == settings.mail.home.session.mailWaitMillis })
        answerBook()
        assertTrue(model.ui.body is BurnerComposeBody.Form)
        assertEquals(listOf("dana@sender.example"), view(model).form.to.entered)
    }

    @Test
    fun aBackgroundKeepsWhatIsWrittenAndASignOutDropsIt() {
        val model = written()
        val first = controller
        model.setHost(SidecarHostState.Paused)
        model.setSidecar(null)
        assertTrue(first.closed)
        assertEquals("t", view(model).form.text)
        assertFalse(view(model).canSend)
        model.send()
        assertEquals(0, sent.size)
        open(model)
        assertEquals("t", view(model).form.text)
        assertTrue(view(model).canSend)
        // what the first Sidecar still answers is nobody's
        first.books.forEach { it(BurnerRead.Ok(book("other@net.example"))) }
        runPosted()
        assertEquals("sam@net.example", view(model).form.from)
        model.setHost(SidecarHostState.NotSignedIn)
        model.setSidecar(null)
        assertTrue(model.ui.body is BurnerComposeBody.Host)
        sends.setHost(SidecarHostState.NotSignedIn)
        open(model, owner = "b")
        assertEquals(BurnerComposeBody.Loading, model.ui.body)
        answerBook()
        assertEquals("", view(model).form.text)
        // the first person's words are kept for nobody
        model.close()
        assertEquals(BurnerSendsUi(), sends.ui)
    }

    @Test
    fun anotherPersonsSidecarNeverSendsTheFirstsMessage() {
        val model = written()
        sends.setSidecar(FakeSidecar("b"))
        model.send()
        assertEquals(0, sent.size)
        assertEquals(BurnerSendsUi(), sends.ui)
    }

    @Test
    fun aSidecarThatDoesNotSayWhoseItIsSendsNothing() {
        val model = model()
        model.setPlace(BurnerComposePlace.New(""))
        open(model, owner = "")
        answerBook()
        model.typeRecipients(BurnerRecipientField.TO, "someone@plain.example,")
        assertFalse(view(model).canSend)
        model.send()
        assertEquals(0, sent.size)
        model.close()
        assertEquals(BurnerSendsUi(), sends.ui)
    }

    @Test
    fun aScreenThatIsGoneHoldsAndHearsNothing() {
        val model = written()
        model.send()
        val first = controller
        model.close()
        assertTrue(first.closed)
        assertEquals(BurnerComposeUi(), model.ui)
        // the message is sent all the same
        answerSend(SidecarAnswer.Done("send-1"))
        assertTrue(sends.ui.sends.single().stage is BurnerSendStage.Sent)
        assertEquals(BurnerComposeUi(), model.ui)
        model.setPlace(BurnerComposePlace.New(""))
        model.editText("late")
        assertEquals(BurnerComposeUi(), model.ui)
    }
}
