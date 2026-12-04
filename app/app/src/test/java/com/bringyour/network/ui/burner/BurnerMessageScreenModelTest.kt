package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The state machine behind one message's screen (B12) over a fake controller:
 * when it reads, marking it read once as it first shows, what the person does
 * with it, and what a background and a sign-out leave. Every answer is held
 * until the test gives it.
 */
class BurnerMessageScreenModelTest {

    private val posted = ArrayDeque<() -> Unit>()
    private val controllers = mutableListOf<FakeController>()
    private val asked = ArrayDeque<Triple<String, BurnerFlags, (SidecarAnswer) -> Unit>>()
    private val settings = BurnerMailSettings.default()

    private class FakeController(override val owner: String, val listener: BurnerMailListener) : BurnerMailController {
        val reads = ArrayDeque<Pair<String, (BurnerRead<BurnerMessage>) -> Unit>>()
        var closed = false

        override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) = error("a message reads no book")

        override fun unread(answer: (BurnerRead<BurnerUnread>) -> Unit) = error("a message reads no counts")

        override fun list(request: BurnerListRequest, answer: (BurnerRead<BurnerMailPage>) -> Unit) = error("a message reads no list")

        override fun read(id: String, answer: (BurnerRead<BurnerMessage>) -> Unit) = reads.addLast(id to answer)

        override fun close() {
            closed = true
        }
    }

    private class FakeSidecar(val owner: String)

    private val post: (() -> Unit) -> Unit = { posted.addLast(it) }
    private val schedule: BurnerSchedule = { _, _ -> BurnerTimer {} }

    private val changes = BurnerChangesModel<FakeSidecar>(
        openController = { sidecar ->
            object : BurnerChangesController {
                override val owner = sidecar.owner

                override fun flag(id: String, flags: BurnerFlags, answer: (SidecarAnswer) -> Unit) =
                    asked.addLast(Triple(id, flags, answer))

                override fun close() = Unit
            }
        },
        post = post,
        schedule = schedule,
        settings = settings.home.session,
    )

    private fun model() = BurnerMessageScreenModel<FakeSidecar>(
        openController = { sidecar, listener -> FakeController(sidecar.owner, listener).also { controllers.add(it) } },
        post = post,
        schedule = schedule,
        settings = settings,
        changes = changes,
    )

    private val controller: FakeController get() = controllers.last()
    private val id = "202611/4d01"

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    private fun message(seen: Boolean = false, archived: Boolean = false, text: String = "Still on?") = BurnerMessage(
        mail = BurnerMail(
            id = id, address = "sam@net.example", burnerLabel = "", timeMillis = 0, from = "Dana <dana@sender.example>",
            subject = "Saturday plans", snippet = "", attachmentCount = 0, seen = seen, flagged = false, trash = false,
            archived = archived, sent = false, spam = false, spamReason = null, spamScore = 0, verdict = BurnerVerdict.NONE,
            label = BurnerLabel.VALIDATED, code = "",
        ),
        headers = listOf(), text = text, attachments = listOf(), labelStatement = "", replyFrom = "sam@net.example",
    )

    private fun answer(message: BurnerMessage = message()) {
        controller.reads.removeFirst().second(BurnerRead.Ok(message))
        runPosted()
    }

    private fun fail(failure: BurnerFailure) {
        controller.reads.removeFirst().second(BurnerRead.Failed(failure))
        runPosted()
    }

    private fun done() {
        asked.removeFirst().third(SidecarAnswer.Done("""{"ok":true}"""))
        runPosted()
    }

    private fun shown(owner: String = "a"): BurnerMessageScreenModel<FakeSidecar> {
        changes.setHost(SidecarHostState.Online)
        changes.setSidecar(FakeSidecar(owner))
        val model = model()
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar(owner))
        model.setMessage(id)
        model.setVisible(true)
        return model
    }

    private fun view(model: BurnerMessageScreenModel<*>) = (model.ui.body as BurnerMessageBody.Message).view

    @Test
    fun itReadsTheMessageOnlyWhileItShowsAndKnowsWhichOneItIs() {
        val model = model()
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar("a"))
        model.setVisible(true)
        assertEquals(0, controller.reads.size)
        model.setMessage(id)
        assertEquals(id, controller.reads.single().first)
        assertEquals(BurnerMessageBody.Loading, model.ui.body)
        // another message is another screen
        model.setMessage("202611/4d02")
        answer(message(seen = true))
        assertEquals("Still on?", view(model).text)
        model.setVisible(false)
        controller.listener.onInboxChanged()
        runPosted()
        assertEquals(0, controller.reads.size)
        model.setVisible(true)
        assertEquals(id, controller.reads.single().first)
    }

    @Test
    fun itIsMarkedReadOnceAsItFirstShows() {
        val model = shown()
        answer()
        assertEquals(id to BurnerFlags(seen = true), asked.single().let { it.first to it.second })
        done()
        // the change is told to the screen, which reads again and marks nothing again
        answer(message(seen = true))
        assertEquals(0, asked.size)
        // the person marks it unread: it stays so
        assertTrue(model.act(BurnerMessageAct.UNREAD))
        assertEquals(BurnerFlags(seen = false), asked.single().second)
        done()
        answer(message(seen = false))
        controller.listener.onInboxChanged()
        runPosted()
        answer(message(seen = false))
        assertEquals(0, asked.size)
    }

    @Test
    fun oneThatWasReadIsNotMarkedAndOneThatHidBeforeItCameWasNotSeen() {
        shown()
        answer(message(seen = true))
        assertEquals(0, asked.size)
        val model = shown()
        model.setVisible(false)
        answer()
        assertEquals(0, asked.size)
        model.setVisible(true)
        answer()
        assertEquals(1, asked.size)
    }

    @Test
    fun oneThatCouldNotBeMarkedReadIsReadAgainAndAskedNoSecondTime() {
        val model = shown()
        answer()
        asked.removeFirst().third(SidecarAnswer.Refused("MAIL_REFUSED", "synthetic"))
        runPosted()
        answer()
        assertEquals(0, asked.size)
        assertEquals(0, controller.reads.size)
        assertNull(changes.ui.notice)
        assertEquals("Still on?", view(model).text)
    }

    @Test
    fun theActsAreChangesAndSayWhetherTheScreenIsDone() {
        val model = shown()
        assertFalse(model.act(BurnerMessageAct.ARCHIVE))
        assertEquals(0, asked.size)
        answer(message(seen = true))
        assertFalse(model.act(BurnerMessageAct.REPLY))
        assertEquals(0, asked.size)
        assertFalse(model.act(BurnerMessageAct.FLAG))
        assertEquals(BurnerFlags(flagged = true), asked.single().second)
        // it shows at once, and stays once it is done
        assertTrue(view(model).flagged)
        assertTrue(BurnerMessageAct.UNFLAG in view(model).menu)
        done()
        assertTrue(view(model).flagged)
        assertTrue(model.act(BurnerMessageAct.ARCHIVE))
        assertTrue(BurnerMessageAct.TO_INBOX in view(model).bar)
        // the read the first change asked for, from before the second
        answer(message(seen = true))
        assertTrue(BurnerMessageAct.TO_INBOX in view(model).bar)
        done()
        assertTrue(BurnerMessageAct.TO_INBOX in view(model).bar)
    }

    @Test
    fun aRefusedActShowsAsItWas() {
        val model = shown()
        answer(message(seen = true))
        model.act(BurnerMessageAct.TRASH)
        assertTrue(view(model).inTrash)
        asked.removeFirst().third(SidecarAnswer.Refused("MAIL_REFUSED", "synthetic"))
        runPosted()
        assertFalse(view(model).inTrash)
        assertEquals("synthetic", (changes.ui.notice as BurnerNotice.Failed).message)
    }

    @Test
    fun aMessageThatIsGoneSaysSoAndOneOutOfReachSaysWhy() {
        val model = shown()
        fail(BurnerFailure("MAIL_UNAVAILABLE", "synthetic"))
        assertEquals(BurnerMessageBody.Failed("synthetic"), model.ui.body)
        model.retry()
        answer()
        controller.listener.onInboxChanged()
        runPosted()
        fail(BurnerFailure("MAIL_UNAVAILABLE", "synthetic"))
        assertEquals("Still on?", view(model).text)
        assertEquals(BurnerBanner.Stale("synthetic"), model.ui.banner)
        model.retry()
        fail(BurnerFailure(BurnerFailure.CODE_INVALID, "mail view: no such entry"))
        assertEquals(BurnerMessageBody.Gone, model.ui.body)
    }

    @Test
    fun whatStandsBesideItIsTheListsToSay() {
        val model = shown()
        assertEquals(BurnerNeighbors(null, null), model.ui.neighbors)
        model.setNeighbors { BurnerNeighbors(newer = "$it-newer", older = null) }
        assertEquals(BurnerNeighbors("$id-newer", null), model.ui.neighbors)
    }

    @Test
    fun aBackgroundKeepsTheMessageAndASignOutOrAnotherPersonDropsIt() {
        val model = shown()
        answer(message(seen = true))
        val first = controller
        model.setHost(SidecarHostState.Paused)
        model.setSidecar(null)
        assertTrue(first.closed)
        assertEquals("Still on?", view(model).text)
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar("a"))
        assertEquals("Still on?", view(model).text)
        model.setSidecar(FakeSidecar("b"))
        assertEquals(BurnerMessageBody.Loading, model.ui.body)
        // what the first person's Sidecar still answers is nobody's
        first.listener.onInboxChanged()
        runPosted()
        answer(message(seen = true, text = "another's"))
        model.setHost(SidecarHostState.NotSignedIn)
        assertTrue(model.ui.body is BurnerMessageBody.Host)
        model.setHost(SidecarHostState.Online)
        model.setSidecar(null)
        assertEquals(BurnerMessageBody.Loading, model.ui.body)
    }

    @Test
    fun aScreenThatIsGoneHoldsNothingAndHearsNothing() {
        val model = shown()
        answer(message(seen = true))
        val first = controller
        model.close()
        assertTrue(first.closed)
        assertEquals(BurnerMessageUi(), model.ui)
        first.listener.onInboxChanged()
        changes.make(BurnerChangeKind.FLAG, message().mail)
        runPosted()
        assertEquals(BurnerMessageUi(), model.ui)
        assertNull((model.ui.body as? BurnerMessageBody.Message))
    }
}
