package com.bringyour.network.ui.burner.compose

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHostEvent
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerPendingApproval
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The messages on their way, over a fake controller: each send asked once,
 * what an approval leaves, what is never called not sent, what became of a
 * message as the sdk's event says it changed, and what a background and a
 * sign-out leave. Every answer is held until the test gives it.
 */
class BurnerSendsModelTest {

    private val posted = ArrayDeque<() -> Unit>()
    private val controllers = mutableListOf<FakeController>()
    private val settings = BurnerComposeSettings.default()
    private var ids = 0

    private class FakeController(override val owner: String) : BurnerSendsController {
        val sends = ArrayDeque<Pair<BurnerDraft, (SidecarAnswer) -> Unit>>()
        val results = ArrayDeque<Pair<String, (BurnerRead<List<BurnerDomainOutcome>>) -> Unit>>()
        var closed = false
        lateinit var approval: (BurnerPendingApproval) -> Unit

        // the sends an approval would finish by itself
        var finishing = 0

        override fun send(
            draft: BurnerDraft,
            pending: (BurnerPendingApproval) -> Unit,
            answer: (SidecarAnswer) -> Unit,
        ) {
            approval = pending
            finishing += 1
            send(draft, answer)
        }

        override fun send(draft: BurnerDraft, answer: (SidecarAnswer) -> Unit) = sends.addLast(draft to answer)

        override fun result(sendId: String, answer: (BurnerRead<List<BurnerDomainOutcome>>) -> Unit) =
            results.addLast(sendId to answer)

        override fun close() {
            closed = true
        }
    }

    private class FakeSidecar(val owner: String)

    private val model = BurnerSendsModel<FakeSidecar>(
        openController = { sidecar -> FakeController(sidecar.owner).also { controllers.add(it) } },
        post = { posted.addLast(it) },
        schedule = { _, _ -> BurnerTimer {} },
        newId = { ids += 1; "$ids" },
        settings = settings,
    )

    private val controller: FakeController get() = controllers.last()

    private val form = BurnerComposeForm(
        from = "sam@net.example",
        to = BurnerRecipients(listOf("someone@plain.example")),
        subject = "s",
        text = "t",
    )

    private fun draft(form: BurnerComposeForm = this.form) = burnerDraft(form, settings)!!

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    private fun open(owner: String = "a") {
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar(owner))
    }

    private fun send(
        id: String = "",
        form: BurnerComposeForm = this.form,
        outside: Set<String>? = null,
        owner: String = "a",
        finishOnApproval: Boolean = false,
    ) = model.send(owner, id, BurnerComposeKind.NEW, form, draft(form), outside, finishOnApproval)

    private fun answer(answer: SidecarAnswer) {
        controller.sends.removeFirst().second(answer)
        runPosted()
    }

    private fun done(sendId: String = "send-1") = answer(SidecarAnswer.Done(sendId))

    private fun outcome(kind: BurnerOutcomeKind, domain: String = "plain.example") =
        BurnerDomainOutcome(domain, kind, 0, 0, 0, 0, readable = false)

    private fun result(vararg outcomes: BurnerDomainOutcome) {
        controller.results.removeFirst().second(BurnerRead.Ok(outcomes.toList()))
        runPosted()
    }

    private fun noResult(code: String = "MAIL_UNAVAILABLE", message: String = "synthetic") {
        controller.results.removeFirst().second(BurnerRead.Failed(BurnerFailure(code, message)))
        runPosted()
    }

    private fun event(sendId: String, kind: String = "mail_send") =
        model.onEvent(SidecarHostEvent(kind, mapOf(SidecarHostEvent.FIELD_SEND_ID to sendId)))

    private fun only() = model.ui.sends.single()

    private fun outcomes() = (only().stage as BurnerSendStage.Sent).outcomes

    @Test
    fun aMessageIsAskedForOnceAndFollowedByItsId() {
        open()
        val id = send()
        assertEquals(BurnerSendStage.Sending, only().stage)
        assertEquals(draft(), controller.sends.single().first)
        // a second press while it is on its way is the same message
        assertEquals(id, send(id))
        assertEquals(1, controller.sends.size)
        done()
        assertEquals(BurnerSendStage.Sent("send-1", BurnerOutcomes.Loading), only().stage)
        assertEquals("send-1", controller.results.single().first)
        result(outcome(BurnerOutcomeKind.QUEUED))
        assertEquals(BurnerOutcomes.Read(listOf(outcome(BurnerOutcomeKind.QUEUED))), outcomes())
        // and one that went is never sent again
        assertEquals(id, send(id))
        assertEquals(0, controller.sends.size)
    }

    @Test
    fun aMessageThatWaitsForAnApprovalIsKeptAsItIsAndSentByThePersonsNextPress() {
        open()
        val id = send(outside = setOf("plain.example"))
        answer(SidecarAnswer.ApprovalPending("approval"))
        assertEquals(BurnerSendStage.Waiting, only().stage)
        assertFalse(only().maybeSent)
        assertEquals(0, controller.sends.size)
        // leaving the screen changes nothing of it
        model.keep("a", id, BurnerComposeKind.NEW, form.copy(text = "other"))
        assertEquals(BurnerSendStage.Waiting, only().stage)
        assertEquals(form, only().form)
        // the very same message again
        assertEquals(id, send(id))
        assertEquals(draft(), controller.sends.single().first)
        assertEquals(setOf("plain.example"), only().outside)
        answer(SidecarAnswer.ApprovalPending("approval"))
        assertEquals(BurnerSendStage.Waiting, only().stage)
        send(id)
        done()
        assertTrue(only().stage is BurnerSendStage.Sent)
    }

    @Test
    fun anApprovalNeverSendsUnlessThePersonAskedForThat() {
        open()
        // exactly what the screens call
        val id = model.send("a", "", BurnerComposeKind.NEW, form, draft(), null)
        assertEquals(0, controller.finishing)
        answer(SidecarAnswer.ApprovalPending("approval"))
        assertEquals(BurnerSendStage.Waiting, only().stage)
        assertTrue(controller.sends.isEmpty())
        // the choice was one message's: the next press does not carry it on
        send(finishOnApproval = true)
        assertEquals(1, controller.finishing)
        send(id)
        assertEquals(1, controller.finishing)
    }

    @Test
    fun aLiveApprovalHoldsTheMessageAndCompletesOnlyTheOriginalPress() {
        open()
        val id = send(finishOnApproval = true)
        controller.approval(BurnerPendingApproval { false })
        runPosted()
        assertEquals(BurnerSendStage.AwaitingApproval, only().stage)
        model.edit(id)
        model.discard(id)
        send(id)
        assertEquals(BurnerSendStage.AwaitingApproval, only().stage)
        assertEquals(1, controller.sends.size)
        val finish = controller.sends.removeFirst().second
        finish(SidecarAnswer.Done("send-1"))
        finish(SidecarAnswer.Done("send-2"))
        runPosted()
        assertEquals("send-1", (only().stage as BurnerSendStage.Sent).sendId)
        assertEquals("send-1", controller.results.single().first)
    }

    @Test
    fun editingWithdrawsAndLateAnswersCannotFinishAnotherAttempt() {
        open()
        val id = send(finishOnApproval = true)
        var withdrawals = 0
        controller.approval(BurnerPendingApproval {
            withdrawals += 1
            true
        })
        runPosted()
        model.edit(id)
        assertEquals(1, withdrawals)
        assertEquals(BurnerSendStage.Draft, only().stage)
        send(id, form.copy(subject = "changed"), finishOnApproval = true)
        done("stale")
        assertEquals(BurnerSendStage.Sending, only().stage)
        assertTrue(controller.results.isEmpty())
        controller.approval(BurnerPendingApproval { false })
        runPosted()
        answer(SidecarAnswer.Refused(code = "EVS_HOLDER_OFFLINE", message = "synthetic"))
        assertEquals("changed", only().form.subject)
        assertTrue(only().stage is BurnerSendStage.Refused)
        assertTrue(controller.sends.isEmpty())
    }

    @Test
    fun aLateWaitAfterAnOwnerChangeIsWithdrawn() {
        open()
        send(finishOnApproval = true)
        val previous = controller
        open("b")
        var withdrawn = false
        previous.approval(BurnerPendingApproval {
            withdrawn = true
            true
        })
        previous.sends.removeFirst().second(SidecarAnswer.Done("other-owner"))
        runPosted()
        assertTrue(withdrawn)
        assertTrue(model.ui.sends.isEmpty())
        assertTrue(controller.results.isEmpty())
    }

    @Test
    fun cosignsThatAreDueWaitToo() {
        open()
        send()
        answer(SidecarAnswer.CosignsPending("proposal"))
        assertEquals(BurnerSendStage.Waiting, only().stage)
    }

    @Test
    fun changingAMessageThatWaitsMakesItADraft() {
        open()
        val id = send()
        answer(SidecarAnswer.ApprovalPending("approval"))
        model.edit(id)
        assertEquals(BurnerSendStage.Draft, only().stage)
        assertNull(only().outside)
        // no other is changed by it
        send(id)
        model.edit(id)
        assertEquals(BurnerSendStage.Sending, only().stage)
        model.edit("other")
    }

    @Test
    fun onlyWhatSurelySentNothingReadsAsNotSent() {
        for (code in listOf("no_mail", "MAIL_INVALID", "MAIL_NO_MAILBOX", "MAIL_NOT_CONSENTED")) {
            assertFalse(code, burnerMayHaveSent(SidecarAnswer.Refused(code, "")))
        }
        // a call that ended early, one the gate could not tell the end of, an
        // error, and an answer the app cannot read
        for (code in listOf("MAIL_UNAVAILABLE", "MAIL_REFUSED", "MAIL_TAKEN", SidecarAnswers.CODE_ERROR, SidecarAnswers.CODE_MALFORMED_ANSWER, "", "new")) {
            assertTrue(code, burnerMayHaveSent(SidecarAnswer.Refused(code, "")))
        }
        open()
        val id = send()
        answer(SidecarAnswer.Refused("MAIL_INVALID", "synthetic"))
        assertEquals(BurnerSendStage.Refused("synthetic"), only().stage)
        assertFalse(only().maybeSent)
        send(id)
        answer(SidecarAnswer.Refused("MAIL_REFUSED", "mail send: whether the send happened is not known"))
        assertTrue(only().maybeSent)
        // it stays said, whatever the next try comes to
        send(id)
        answer(SidecarAnswer.Refused("MAIL_INVALID", "synthetic"))
        assertTrue(only().maybeSent)
        model.keep("a", id, BurnerComposeKind.NEW, form.copy(text = "other"))
        assertEquals(BurnerSendStage.Draft, only().stage)
        assertTrue(only().maybeSent)
    }

    @Test
    fun anAnswerTheAppCannotReadHasNoMessageOfTheSdks() {
        open()
        send()
        answer(SidecarAnswer.Refused(SidecarAnswers.CODE_MALFORMED_ANSWER, "the app's own"))
        assertEquals(BurnerSendStage.Refused(""), only().stage)
    }

    @Test
    fun withNoSidecarOpenNothingIsAskedAndNothingWasSent() {
        open()
        model.setHost(SidecarHostState.Paused)
        model.setSidecar(null)
        send()
        assertEquals(BurnerSendStage.Refused(""), only().stage)
        assertFalse(only().maybeSent)
        assertEquals(0, controller.sends.size)
    }

    @Test
    fun anotherPersonsMessageIsNeitherSentNorKept() {
        assertEquals("", send())
        open()
        assertEquals("", send(owner = "b"))
        assertEquals("", send(owner = ""))
        model.keep("b", "", BurnerComposeKind.NEW, form)
        assertEquals(BurnerSendsUi(), model.ui)
        assertEquals(0, controller.sends.size)
    }

    @Test
    fun aDraftIsKeptOnceAndFollowsWhatThePersonWrites() {
        open()
        model.keep("a", "", BurnerComposeKind.REPLY, form)
        val draft = only()
        assertEquals(BurnerComposeKind.REPLY, draft.kind)
        assertEquals(BurnerSendStage.Draft, draft.stage)
        model.keep("a", draft.id, BurnerComposeKind.REPLY, form.copy(text = "more"))
        assertEquals("more", only().form.text)
        assertEquals(draft.id, only().id)
        // sent from there it is the same message
        assertEquals(draft.id, send(draft.id, form.copy(text = "more")))
        assertEquals(1, model.ui.sends.size)
        // a second message stands before it
        model.keep("a", "", BurnerComposeKind.NEW, form)
        assertEquals(listOf("2", "1"), model.ui.sends.map { it.id })
    }

    @Test
    fun aRefusedMessageKeepsWhyUntilItIsChanged() {
        open()
        val id = send()
        answer(SidecarAnswer.Refused("MAIL_INVALID", "synthetic"))
        model.keep("a", id, BurnerComposeKind.NEW, form)
        assertEquals(BurnerSendStage.Refused("synthetic"), only().stage)
        model.keep("a", id, BurnerComposeKind.NEW, form.copy(text = "other"))
        assertEquals(BurnerSendStage.Draft, only().stage)
    }

    @Test
    fun whatBecameOfAMessageIsReadAgainAsTheSdkSaysItChanged() {
        open()
        send()
        done("AB-1")
        result(outcome(BurnerOutcomeKind.QUEUED))
        event("other")
        event("AB-1", kind = "approval_pending")
        assertEquals(0, controller.results.size)
        // ids are the same in either case
        event("ab-1")
        assertEquals("AB-1", controller.results.single().first)
        // one read at a time, and one more after it
        event("ab-1")
        event("ab-1")
        assertEquals(1, controller.results.size)
        result(outcome(BurnerOutcomeKind.DEFERRED))
        assertEquals(1, controller.results.size)
        result(outcome(BurnerOutcomeKind.SENT))
        assertEquals(BurnerOutcomes.Read(listOf(outcome(BurnerOutcomeKind.SENT))), outcomes())
        assertEquals(0, controller.results.size)
        model.onEvent(SidecarHostEvent("mail_send", mapOf()))
        assertEquals(0, controller.results.size)
    }

    @Test
    fun mailThatQueuedNothingStayedInsideUnlessTheCheckNamedADomainOutside() {
        val unknown = BurnerRead.Failed(BurnerFailure("MAIL_INVALID", "no such send"))
        assertEquals(BurnerOutcomes.Inside, burnerOutcomes(unknown, BurnerOutcomes.Loading, outside = setOf()))
        assertEquals(BurnerOutcomes.Inside, burnerOutcomes(unknown, BurnerOutcomes.Loading, outside = null))
        assertEquals(
            BurnerOutcomes.Failed("no such send"),
            burnerOutcomes(unknown, BurnerOutcomes.Loading, outside = setOf("plain.example")),
        )
        assertEquals(BurnerOutcomes.Inside, burnerOutcomes(BurnerRead.Ok(listOf()), BurnerOutcomes.Loading, outside = null))
        open()
        send(outside = setOf())
        done()
        noResult("MAIL_INVALID", "no such send")
        assertEquals(BurnerOutcomes.Inside, outcomes())
    }

    @Test
    fun anOutcomeThatCannotBeReadKeepsTheOneBefore() {
        open()
        val id = send()
        done()
        noResult()
        assertEquals(BurnerOutcomes.Failed("synthetic"), outcomes())
        model.refreshOutcomes(id)
        result(outcome(BurnerOutcomeKind.QUEUED))
        model.refreshOutcomes(id)
        noResult()
        assertEquals(BurnerOutcomes.Read(listOf(outcome(BurnerOutcomeKind.QUEUED))), outcomes())
    }

    @Test
    fun theNextOpenReadsWhatCanStillChange() {
        open()
        send()
        done("send-1")
        result(outcome(BurnerOutcomeKind.QUEUED))
        send(form = form.copy(text = "two"))
        done("send-2")
        result(outcome(BurnerOutcomeKind.SENT))
        model.setHost(SidecarHostState.Paused)
        model.setSidecar(null)
        open()
        assertEquals(listOf("send-1"), controller.results.map { it.first })
    }

    @Test
    fun aBackgroundEndsWhatIsBeingReadAndNotWhatIsBeingSent() {
        open()
        val id = send()
        val first = controller
        val sending = first.sends.removeFirst()
        model.setHost(SidecarHostState.Paused)
        model.setSidecar(null)
        assertTrue(first.closed)
        sending.second(SidecarAnswer.Done("send-1"))
        runPosted()
        assertEquals(BurnerSendStage.Sent("send-1", BurnerOutcomes.Loading), only().stage)
        open()
        assertEquals("send-1", controller.results.single().first)
        // an answer of the Sidecar before is nobody's, and a read that never
        // answered does not hold the next one up
        val late = controller.results.removeFirst()
        model.setSidecar(null)
        open()
        late.second(BurnerRead.Ok(listOf(outcome(BurnerOutcomeKind.FAILED))))
        runPosted()
        assertEquals(BurnerOutcomes.Loading, outcomes())
        result(outcome(BurnerOutcomeKind.SENT))
        assertEquals(id, only().id)
        assertEquals(BurnerOutcomes.Read(listOf(outcome(BurnerOutcomeKind.SENT))), outcomes())
    }

    @Test
    fun aSignOutOrAnotherPersonDropsEverything() {
        open()
        send()
        val late = controller.sends.removeFirst()
        assertEquals("sam@net.example", model.lastFrom)
        model.setHost(SidecarHostState.NotSignedIn)
        model.setSidecar(null)
        assertEquals(BurnerSendsUi(), model.ui)
        assertEquals("", model.lastFrom)
        late.second(SidecarAnswer.Done("send-1"))
        runPosted()
        assertEquals(BurnerSendsUi(), model.ui)
        open("a")
        model.keep("a", "", BurnerComposeKind.NEW, form)
        open("b")
        assertEquals(BurnerSendsUi(), model.ui)
    }

    @Test
    fun aMessageIsThrownAwayButNotOneOnItsWay() {
        open()
        val id = send()
        model.discard(id)
        assertEquals(1, model.ui.sends.size)
        done()
        model.discard(id)
        assertEquals(BurnerSendsUi(), model.ui)
        // what is still being read of it answers nobody
        result(outcome(BurnerOutcomeKind.SENT))
        assertEquals(BurnerSendsUi(), model.ui)
        model.discard("gone")
    }

    @Test
    fun whatWentIsKeptForAWhileAndWhatDidNotUntilThePersonSays() {
        open()
        model.keep("a", "", BurnerComposeKind.NEW, form)
        repeat(settings.sentMaxCount + 2) { number ->
            send(form = form.copy(text = "$number"))
            done("send-$number")
            result(outcome(BurnerOutcomeKind.SENT))
        }
        assertEquals(settings.sentMaxCount, model.ui.sends.count { it.stage is BurnerSendStage.Sent })
        assertEquals(1, model.ui.sends.count { it.stage == BurnerSendStage.Draft })
        assertEquals("${settings.sentMaxCount + 1}", model.ui.sends.first().form.text)
    }

    @Test
    fun theScreensAreToldOfEveryChangeUntilTheyAreDone() {
        var told = 0
        val watcher = BurnerSendsWatcher { told += 1 }
        model.watch(watcher)
        open()
        val id = send()
        assertEquals(1, told)
        done()
        result(outcome(BurnerOutcomeKind.QUEUED))
        assertEquals(3, told)
        // the same again is no change
        model.refreshOutcomes(id)
        result(outcome(BurnerOutcomeKind.QUEUED))
        assertEquals(3, told)
        model.unwatch(watcher)
        model.discard(id)
        assertEquals(3, told)
    }

    @Test
    fun nothingOfAMessageIsInACrashReport() {
        open()
        send()
        done()
        result(outcome(BurnerOutcomeKind.SENT))
        for (text in listOf(only().toString(), outcome(BurnerOutcomeKind.SENT).toString())) {
            assertFalse(text, "@" in text || "example" in text)
        }
    }
}
