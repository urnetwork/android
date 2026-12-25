package com.bringyour.network.ui.bot.agents

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.review.ApprovalFile
import com.bringyour.network.ui.bot.review.ApprovalFiles
import com.bringyour.network.ui.bot.review.ApprovalFilesShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T5, T6 and T8's state machine over a fake agents(): every call is recorded
 * and answered by the test, the live changes are the test's to tell, and
 * every answer reaches the model through the posted queue, as the main
 * thread would run it. Nothing here loads the sdk.
 */
class BotAgentsScreenModelTest {

    private class FakeAgents(val listener: BotAgentsListener) : BotAgentsController {
        val calls = mutableListOf<String>()
        private val pending = mutableMapOf<String, ArrayDeque<(BotRead<*>) -> Unit>>()
        var listening = false
        var closed = false

        @Suppress("UNCHECKED_CAST")
        private fun <T> hold(call: String, answer: (BotRead<T>) -> Unit) {
            calls += call
            pending.getOrPut(call) { ArrayDeque() }.addLast { answer(it as BotRead<T>) }
        }

        fun waiting(call: String): Int = pending[call]?.size ?: 0

        fun answer(call: String, read: BotRead<*>) = pending.getValue(call).removeFirst()(read)

        override fun roster(answer: (BotRead<BotAgentsRoster>) -> Unit) = hold("roster", answer)
        override fun retired(answer: (BotRead<List<BotAgent>>) -> Unit) = hold("retired", answer)
        override fun inbox(answer: (BotRead<List<BotAgentsThread>>) -> Unit) = hold("inbox", answer)
        override fun approvals(answer: (BotRead<BotAgentsApprovals>) -> Unit) = hold("approvals", answer)
        override fun graph(name: String, answer: (BotRead<BotAgentGraph?>) -> Unit) = hold("graph:$name", answer)
        override fun runs(name: String, answer: (BotRead<List<BotAgentRun>?>) -> Unit) = hold("runs:$name", answer)
        override fun send(to: String, body: String, answer: (BotRead<Unit>) -> Unit) = hold("send:$to:$body", answer)
        override fun broadcast(body: String, answer: (BotRead<Unit>) -> Unit) = hold("broadcast:$body", answer)
        override fun decide(approvalId: String, decision: String, answer: (BotRead<Unit>) -> Unit) =
            hold("decide:$approvalId:$decision", answer)

        override fun listen(on: Boolean) {
            listening = on
            calls += "listen:$on"
        }

        override fun close() {
            closed = true
            calls += "close"
        }
    }

    private val posted = ArrayDeque<() -> Unit>()
    private var now = 1_000_000L
    private val model = BotAgentsScreenModel(post = { posted += it }, clock = { now }, settings = BotAgentsSettings.default())
    private val opened = mutableListOf<FakeAgents>()
    private val fake: FakeAgents get() = opened.last()

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private fun bind(key: Any = "s1", host: SidecarHostState = SidecarHostState.Online) {
        model.setTarget(host, key) { listener -> FakeAgents(listener).also { opened += it } }
    }

    private fun agent(name: String, state: BotAgentState = BotAgentState.WORKING, updated: Long? = 900_000, parent: String = "") = BotAgent(
        name = name, host = "build1", harness = "ur", model = "local", parent = parent, startedMillis = 800_000, retired = false,
        state = state, updatedMillis = updated, activity = "Reading", task = "fix it", summary = "", summaryAtMillis = null,
        trusted = true,
    )

    private fun roster(vararg agents: BotAgent) = BotAgentsRoster(agents.toList(), me = "me", more = false)

    private fun message(thread: String, id: String, seq: Long, from: String = "", to: String = "", body: String = "hi", at: Long = 950_000) =
        BotAgentsMessage(
            thread = thread, id = id, seq = seq, kind = "message", from = from, fromPerson = from.isEmpty(), fromVerified = true,
            toAll = to.isEmpty(), to = to, subject = "", body = body, withheld = false, trust = BotAgentsTrust.MEMBER_RUN, createdMillis = at,
        )

    private fun graph(name: String) = BotAgentGraph(agent(name, parent = "me"), BotAgentSummary.NoneAvailable, listOf(), listOf())

    // shows the feed and answers its first reads
    private fun ready(vararg agents: BotAgent) {
        model.show(BotAgentsPages.FEED)
        fake.answer("roster", BotRead.Ok(roster(*agents)))
        fake.answer("inbox", BotRead.Ok(listOf<BotAgentsThread>()))
        fake.answer("approvals", BotRead.Ok(BotAgentsApprovals()))
        drain()
    }

    @Test
    fun nothingIsReadUntilAPageShowsThenEverythingAndTheLiveChanges() {
        bind()
        assertTrue(fake.calls.isEmpty())
        model.show(BotAgentsPages.FEED)
        assertEquals(listOf("listen:true", "roster", "inbox", "approvals"), fake.calls)
        fake.answer("roster", BotRead.Ok(roster(agent("lint"), agent("docs", BotAgentState.OFFLINE))))
        drain()
        val ui = model.ui
        assertEquals(1, ui.activeCount)
        assertEquals(listOf("lint"), ui.strip.map { it.name })
        assertTrue(ui.roster is BotAgentsPart.Ready)
        // the offline agent's old status is no news unless every agent shows
        assertEquals(listOf("status:lint:900000:WORKING"), ui.feed.map { it.key })
        model.hide(BotAgentsPages.FEED)
        assertFalse(fake.listening)
    }

    @Test
    fun aFailedFirstReadSaysSoAndRetryReadsAgain() {
        bind()
        model.show(BotAgentsPages.FEED)
        fake.answer("roster", BotRead.Failed("no"))
        fake.answer("inbox", BotRead.Failed("no"))
        drain()
        assertEquals(BotAgentsPart.Failed, model.ui.roster)
        assertEquals(BotAgentsPart.Failed, model.ui.inbox)
        model.retry()
        assertEquals(1, fake.waiting("roster"))
        assertEquals(1, fake.waiting("inbox"))
        fake.answer("roster", BotRead.Ok(roster(agent("lint"))))
        drain()
        assertTrue(model.ui.roster is BotAgentsPart.Ready)
    }

    @Test
    fun aChangeDuringARead_readsOnceMoreAfterIt() {
        bind()
        ready(agent("lint"))
        fake.listener.onAgentsChanged()
        fake.listener.onAgentsChanged()
        drain()
        fake.listener.onAgentsChanged()
        drain()
        assertEquals(1, fake.waiting("roster"))
        fake.answer("roster", BotRead.Ok(roster(agent("lint", updated = 950_000))))
        drain()
        assertEquals(1, fake.waiting("roster"))
        fake.answer("roster", BotRead.Ok(roster(agent("lint", updated = 960_000))))
        drain()
        assertEquals(0, fake.waiting("roster"))
        // each status the agent wrote while the feed showed stays in it, newest first
        assertEquals(
            listOf("status:lint:960000:WORKING", "status:lint:950000:WORKING", "status:lint:900000:WORKING"),
            model.ui.feed.map { it.key },
        )
    }

    @Test
    fun aMessageHeardLiveJoinsItsThreadOnce() {
        bind()
        ready(agent("lint"))
        val first = message("t1", "m1", seq = 1, to = "lint", body = "Hold pushes.")
        val reply = message("t1", "m2", seq = 2, from = "lint", to = "", body = "Holding.", at = 960_000)
        fake.listener.onThreadMessage(first)
        fake.listener.onThreadMessage(reply)
        fake.listener.onThreadMessage(reply)
        drain()
        val item = model.ui.feed.first() as BotAgentsFeedItem.Conversation
        assertEquals("Hold pushes.", item.body)
        assertEquals(listOf("lint"), item.to)
        assertEquals(listOf("Holding."), item.replies.map { it.body })
        // the inbox read after a send holds the same messages: each shows once
        model.editDraft("Thanks.", 7)
        model.send()
        fake.answer("broadcast:Thanks.", BotRead.Ok(Unit))
        drain()
        fake.answer("inbox", BotRead.Ok(listOf(BotAgentsThread("t1", toAll = false, closed = false, messages = listOf(first, reply)))))
        drain()
        val again = model.ui.feed.filterIsInstance<BotAgentsFeedItem.Conversation>().single()
        assertEquals(listOf("Holding."), again.replies.map { it.body })
        assertEquals(0, again.moreReplies)
    }

    @Test
    fun aMessageShownUnverifiedForWantOfItsSendersCardIsReadAgainWithTheAgents() {
        bind()
        ready(agent("lint"))
        val verified = message("t1", "m1", seq = 1, from = "lint", to = "", body = "Holding.")
        fake.listener.onThreadMessage(verified.copy(fromVerified = false, trust = BotAgentsTrust.UNTRUSTED, senderUnread = true))
        drain()
        fun shown() = model.ui.feed.filterIsInstance<BotAgentsFeedItem.Conversation>().single()
        assertEquals(false, shown().fromVerified)
        fake.listener.onAgentsChanged()
        drain()
        fake.answer("inbox", BotRead.Ok(listOf(BotAgentsThread("t1", toAll = true, closed = false, messages = listOf(verified)))))
        drain()
        assertEquals(true, shown().fromVerified)
        // with every sender known, a change of the agents reads no message again
        fake.answer("roster", BotRead.Ok(roster(agent("lint"))))
        drain()
        fake.listener.onAgentsChanged()
        drain()
        assertEquals(0, fake.waiting("inbox"))
    }

    @Test
    fun noMentionGoesToEveryAgentInOneBroadcast() {
        bind()
        ready(agent("lint"), agent("docs"))
        model.editDraft("Hold pushes to main.", 20)
        assertEquals(BotAgentsRecipients.All, model.composer.recipients)
        model.send()
        assertTrue(model.composer.sending)
        assertEquals(1, fake.waiting("broadcast:Hold pushes to main."))
        fake.answer("broadcast:Hold pushes to main.", BotRead.Ok(Unit))
        drain()
        assertEquals("", model.composer.draft)
        assertFalse(model.composer.sending)
        assertNull(model.ui.notice)
        assertEquals(1, fake.waiting("inbox"))
    }

    @Test
    fun eachAgentNamedGetsItsOwnMessage() {
        bind()
        ready(agent("lint"), agent("docs"))
        model.editDraft("@lint @docs bump the version", 27)
        assertEquals(BotAgentsRecipients.Named(listOf("lint", "docs")), model.composer.recipients)
        model.send()
        // Q-UI-14: one message to each, the words as written
        assertEquals(1, fake.waiting("send:lint:@lint @docs bump the version"))
        assertEquals(1, fake.waiting("send:docs:@lint @docs bump the version"))
        fake.answer("send:lint:@lint @docs bump the version", BotRead.Ok(Unit))
        drain()
        assertTrue(model.composer.sending)
        fake.answer("send:docs:@lint @docs bump the version", BotRead.Failed("no"))
        drain()
        // sent to one: the words go, so a second Send repeats nothing, and the notice names who missed it
        assertEquals("", model.composer.draft)
        assertEquals(BotAgentsNotice.NotSent(listOf("docs"), sentToSome = true), model.ui.notice)
    }

    @Test
    fun aMessageThatReachedNoOneStaysToSendAgain() {
        bind()
        ready(agent("lint"))
        model.editDraft("Hold.", 5)
        model.send()
        fake.answer("broadcast:Hold.", BotRead.Failed("no"))
        drain()
        assertEquals("Hold.", model.composer.draft)
        assertEquals(BotAgentsNotice.NotSent(listOf(), sentToSome = false), model.ui.notice)
        model.dismissNotice()
        assertNull(model.ui.notice)
    }

    @Test
    fun anUnknownMentionOrATooLongMessageIsNotSent() {
        bind()
        ready(agent("lint"))
        model.editDraft("@nobody hi", 10)
        assertEquals(BotAgentsRecipients.Unknown(listOf("nobody")), model.composer.recipients)
        assertFalse(model.composer.canSend)
        model.send()
        assertTrue(fake.calls.none { it.startsWith("send") || it.startsWith("broadcast") })
        val long = "x".repeat(BotAgentsSettings.default().bodyMaxByteCount + 1)
        model.editDraft(long, long.length)
        assertTrue(model.composer.tooLong)
        assertFalse(model.composer.canSend)
    }

    @Test
    fun thePickerShowsWhileAnAtWordIsTypedAndChoosingFillsIt() {
        bind()
        ready(agent("limiter-fix"), agent("lint"), agent("docs"))
        model.editDraft("hey @li", 7)
        val picker = requireNotNull(model.composer.picker)
        assertEquals(listOf("limiter-fix", "lint"), picker.map { (it as BotMentionChoice.Agent).agent.name })
        model.choose(picker.first())
        assertEquals("hey @limiter-fix ", model.composer.draft)
        assertEquals(17, model.composer.cursor)
        assertNull(model.composer.picker)
        assertEquals(BotAgentsRecipients.Named(listOf("limiter-fix")), model.composer.recipients)
        model.editDraft("@", 1)
        model.choose(BotMentionChoice.Everyone)
        assertEquals("@all ", model.composer.draft)
        assertEquals(BotAgentsRecipients.All, model.composer.recipients)
    }

    @Test
    fun approvalsShowAndADecisionReadsThemAgain() {
        bind()
        model.show(BotAgentsPages.FEED)
        fake.answer("roster", BotRead.Ok(roster(agent("lint"))))
        val waiting = BotAgentsApproval("p1", "git push origin main", "", raisedMillis = null, decisions = setOf("approve", "deny"))
        fake.answer("approvals", BotRead.Ok(BotAgentsApprovals(listOf(waiting))))
        drain()
        val item = model.ui.feed.first { it is BotAgentsFeedItem.Approval }
        // no raised time: the time it was first seen
        assertEquals(now, item.atMillis)
        model.decide("p1", approve = true)
        assertEquals(setOf("p1"), model.ui.deciding)
        model.decide("p1", approve = true)
        assertEquals(1, fake.waiting("decide:p1:approve"))
        fake.answer("decide:p1:approve", BotRead.Failed("no"))
        drain()
        assertEquals(BotAgentsNotice.DecideFailed, model.ui.notice)
        assertEquals(1, fake.waiting("approvals"))
        fake.answer("approvals", BotRead.Ok(BotAgentsApprovals()))
        drain()
        assertTrue(model.ui.feed.none { it is BotAgentsFeedItem.Approval })
        assertTrue(model.ui.deciding.isEmpty())
    }

    @Test
    fun requestsThatWereNotAllReadAreSaidToBeStillReading() {
        bind()
        model.show(BotAgentsPages.FEED)
        fake.answer("roster", BotRead.Ok(roster(agent("lint"))))
        val waiting = BotAgentsApproval("p1", "git push origin main", "", raisedMillis = null, decisions = setOf("approve", "deny"))
        fake.answer("approvals", BotRead.Ok(BotAgentsApprovals(listOf(waiting), unread = true)))
        drain()
        assertTrue(model.ui.approvalsUnread)
        assertEquals(1, model.ui.feed.count { it is BotAgentsFeedItem.Approval })
        // the sdk read them whole, and says so
        fake.listener.onApprovalsChanged()
        drain()
        fake.answer("approvals", BotRead.Ok(BotAgentsApprovals(listOf(waiting))))
        drain()
        assertFalse(model.ui.approvalsUnread)
        assertEquals(1, model.ui.feed.count { it is BotAgentsFeedItem.Approval })
    }

    @Test
    fun anAnswerThatHasNotGoneOutStaysInTheFeedAndTakesNoOther() {
        bind()
        model.show(BotAgentsPages.FEED)
        fake.answer("roster", BotRead.Ok(roster(agent("lint"))))
        val answered = BotAgentsApproval("p1", "git push origin main", "", raisedMillis = null, decisions = setOf(), answerUnsent = true)
        fake.answer("approvals", BotRead.Ok(BotAgentsApprovals(listOf(answered))))
        drain()
        val item = model.ui.feed.first { it is BotAgentsFeedItem.Approval } as BotAgentsFeedItem.Approval
        assertTrue(item.approval.answerUnsent)
        model.decide("p1", approve = false)
        assertTrue(model.ui.deciding.isEmpty())
        assertEquals(0, fake.waiting("decide:p1:deny"))
    }

    @Test
    fun aMessageWithFilesIsApprovedOnlyOnceEachWasSeenWhole() {
        bind()
        model.show(BotAgentsPages.FEED)
        fake.answer("roster", BotRead.Ok(roster(agent("lint"))))
        val shown = ApprovalFilesShown()
        val note = ApprovalFile(0, "note.txt", 12, "aa", inText = true)
        val picture = ApprovalFile(1, "screen.png", 4_000, "bb", inText = false)
        val files = ApprovalFiles("p1", listOf(note, picture), withheld = false, shown) { _, answer -> answer(null) }
        val waiting = BotAgentsApproval(
            "p1", "support_send", "", raisedMillis = null, decisions = setOf("approve", "deny"), files = files,
        )
        fake.answer("approvals", BotRead.Ok(BotAgentsApprovals(listOf(waiting))))
        drain()
        model.decide("p1", approve = true)
        assertEquals(0, fake.waiting("decide:p1:approve"))
        assertTrue(model.ui.deciding.isEmpty())
        // another request that names the same file was not seen by it
        shown.add("p2", "bb")
        assertFalse(files.allShown)
        files.showed(picture)
        model.decide("p1", approve = true)
        assertEquals(1, fake.waiting("decide:p1:approve"))
    }

    @Test
    fun aMessageWhoseFilesAreNotAllOpenedIsStillDenied() {
        bind()
        model.show(BotAgentsPages.FEED)
        fake.answer("roster", BotRead.Ok(roster(agent("lint"))))
        val held = ApprovalFiles("p1", listOf(ApprovalFile(0, "note.txt", 12, "aa", inText = true)), withheld = true, ApprovalFilesShown()) { _, _ -> }
        assertFalse(held.allShown)
        val waiting = BotAgentsApproval("p1", "support_send", "", raisedMillis = null, decisions = setOf("deny"), files = held)
        fake.answer("approvals", BotRead.Ok(BotAgentsApprovals(listOf(waiting))))
        drain()
        model.decide("p1", approve = false)
        assertEquals(1, fake.waiting("decide:p1:deny"))
    }

    @Test
    fun showAllAddsTheOfflineAndRetiredAgents() {
        bind()
        ready(agent("lint"), agent("docs", BotAgentState.OFFLINE))
        model.setShowAll(true)
        assertEquals(1, fake.waiting("retired"))
        fake.answer("retired", BotRead.Ok(listOf(agent("old", BotAgentState.UNKNOWN).copy(retired = true))))
        drain()
        assertEquals(listOf("lint", "docs", "old"), model.ui.strip.map { it.name })
        assertTrue(model.ui.feed.any { it.key == "status:docs:900000:OFFLINE" })
        model.setShowAll(false)
        assertEquals(listOf("lint"), model.ui.strip.map { it.name })
        assertTrue(model.ui.feed.none { it.key == "status:docs:900000:OFFLINE" })
    }

    @Test
    fun theCardReadsGraphAndRunsAndKeepsShowingThroughAFailedReread() {
        bind()
        ready(agent("lint"))
        model.show(BotAgentsPages.CARD)
        model.openAgent("lint")
        assertEquals(BotAgentCardUi.Loading("lint"), model.card)
        // the runs may answer first
        fake.answer("runs:lint", BotRead.Ok(listOf(BotAgentRun("r1", "local", 1, 2, 3, open = true))))
        drain()
        fake.answer("graph:lint", BotRead.Ok(graph("lint")))
        drain()
        val card = model.card as BotAgentCardUi.Ready
        assertEquals("me", card.me)
        assertEquals(listOf("r1"), (card.runs as BotAgentsPart.Ready).value?.map { it.run })
        fake.listener.onAgentsChanged()
        drain()
        fake.answer("graph:lint", BotRead.Failed("no"))
        drain()
        assertTrue(model.card is BotAgentCardUi.Ready)
    }

    @Test
    fun aCardWithNoHarnessOpenSaysSoAndAMissingAgentIsGone() {
        bind()
        ready(agent("lint"))
        model.show(BotAgentsPages.CARD)
        model.openAgent("lint")
        fake.answer("graph:lint", BotRead.Ok(graph("lint")))
        fake.answer("runs:lint", BotRead.Ok(null))
        drain()
        assertEquals(BotAgentsPart.Ready(null), (model.card as BotAgentCardUi.Ready).runs)
        model.closeAgent("lint")
        model.openAgent("gone")
        fake.answer("graph:gone", BotRead.Ok(null))
        drain()
        assertEquals(BotAgentCardUi.Gone("gone"), model.card)
    }

    @Test
    fun anAnswerForAnEarlierCardIsDropped() {
        bind()
        ready(agent("lint"), agent("docs"))
        model.show(BotAgentsPages.CARD)
        model.openAgent("lint")
        model.closeAgent("lint")
        model.openAgent("docs")
        fake.answer("graph:lint", BotRead.Ok(graph("lint")))
        drain()
        assertEquals(BotAgentCardUi.Loading("docs"), model.card)
        fake.answer("graph:docs", BotRead.Ok(graph("docs")))
        drain()
        assertEquals("docs", (model.card as BotAgentCardUi.Ready).graph.agent.name)
    }

    @Test
    fun aFailedCardRetries() {
        bind()
        ready(agent("lint"))
        model.show(BotAgentsPages.CARD)
        model.openAgent("lint")
        fake.answer("graph:lint", BotRead.Failed("no"))
        drain()
        assertEquals(BotAgentCardUi.Failed("lint"), model.card)
        model.retryAgent()
        assertEquals(BotAgentCardUi.Loading("lint"), model.card)
        assertEquals(1, fake.waiting("graph:lint"))
    }

    @Test
    fun messageFromTheCardAddressesTheComposer() {
        bind()
        ready(agent("lint"))
        model.editDraft("also bump it", 12)
        model.messageAgent("lint")
        assertEquals("@lint also bump it", model.composer.draft)
        assertEquals(BotAgentsRecipients.Named(listOf("lint")), model.composer.recipients)
        model.messageAgent("lint")
        assertEquals("@lint also bump it", model.composer.draft)
    }

    @Test
    fun anotherBindingForgetsEverythingAndDropsTheLastOnesAnswers() {
        bind("s1")
        ready(agent("lint"))
        model.show(BotAgentsPages.CARD)
        model.openAgent("lint")
        model.editDraft("secret plan", 11)
        val first = fake
        first.listener.onAgentsChanged()
        drain()
        bind("s2")
        assertTrue(first.closed)
        val second = fake
        // the new binding listens and reads everything, the card under its own member
        assertEquals(listOf("listen:true", "roster", "inbox", "approvals", "graph:lint", "runs:lint"), second.calls)
        assertEquals("", model.composer.draft)
        assertTrue(model.ui.roster is BotAgentsPart.Loading)
        assertEquals(BotAgentCardUi.Loading("lint"), model.card)
        first.answer("roster", BotRead.Ok(roster(agent("other"))))
        first.answer("graph:lint", BotRead.Ok(graph("lint")))
        first.listener.onThreadMessage(message("t9", "m9", seq = 1, to = "other"))
        drain()
        assertTrue(model.ui.roster is BotAgentsPart.Loading)
        assertTrue(model.ui.feed.isEmpty())
        assertEquals(BotAgentCardUi.Loading("lint"), model.card)
        second.answer("graph:lint", BotRead.Ok(null))
        drain()
        assertEquals(BotAgentCardUi.Gone("lint"), model.card)
    }

    @Test
    fun aBackgroundKeepsWhatShowsAndASignOutForgetsIt() {
        bind()
        ready(agent("lint"))
        model.setTarget(SidecarHostState.Paused, "s1", null)
        assertEquals(SidecarHostState.Paused, model.ui.host)
        assertEquals(listOf("lint"), model.ui.strip.map { it.name })
        model.editDraft("Hold.", 5)
        model.send()
        assertTrue(fake.calls.none { it.startsWith("broadcast") })
        // back in the foreground: read again
        model.setTarget(SidecarHostState.Online, "s1", null)
        assertNull(model.ui.host)
        assertEquals(1, fake.waiting("roster"))
        model.setTarget(SidecarHostState.NotSignedIn, "s1", null)
        assertTrue(model.ui.strip.isEmpty())
        assertTrue(model.ui.roster is BotAgentsPart.Loading)
    }

    @Test
    fun returnFocusIsHeldUntilTheFeedTakesIt() {
        bind()
        ready(agent("lint"))
        model.returnTo(botAgentsChipKey("lint"))
        assertEquals("chip:lint", model.ui.returnFocus)
        model.returnFocusTaken()
        assertNull(model.ui.returnFocus)
    }
}
