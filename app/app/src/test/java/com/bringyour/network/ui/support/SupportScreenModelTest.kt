package com.bringyour.network.ui.support

import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The state machine behind SupportViewModel (S1 to S3) over a fake
 * controller: when it opens and whose conversation it holds, the service off
 * and out of reach, reading only while the screen shows, the notice before
 * the first message and at each new version, a message and every refusal it
 * can meet, the secret the scan warns on, attachments, replies, deletion, and
 * the races between answers, backgrounds and sign-ins.
 *
 * Every answer is held until the test gives it, and what the model posts runs
 * only when the test runs it: no time and no threads.
 */
class SupportScreenModelTest {

    private val events = mutableListOf<String>()
    private val posted = ArrayDeque<() -> Unit>()
    private val controllers = mutableListOf<FakeController>()
    private val imageReads = mutableListOf<Pair<List<String>, (List<SupportImage?>) -> Unit>>()
    // what waits for time to pass
    private val waits = ArrayDeque<() -> Unit>()
    private var readCount = 0

    private val ready = "support is not available in this release: reach support through the app's form"

    /** One open Sidecar's support, its calls held until the test answers them. */
    private inner class FakeController(
        val name: String,
        override val owner: String,
        val listener: SupportControllerListener,
    ) : SupportController {
        val wakes = ArrayDeque<(SidecarAnswer) -> Unit>()
        val conversations = ArrayDeque<(SupportRead<List<SupportItem>>) -> Unit>()
        val disclosures = ArrayDeque<(SupportRead<SupportDisclosure>) -> Unit>()
        val opens = ArrayDeque<(SidecarAnswer) -> Unit>()
        val acks = ArrayDeque<(SidecarAnswer) -> Unit>()
        val sends = ArrayDeque<Pair<SupportOutgoing, (SupportSendAnswer) -> Unit>>()
        val deletes = ArrayDeque<Pair<String, (SidecarAnswer) -> Unit>>()
        val erases = ArrayDeque<Pair<String, (SupportRead<SupportErasure>) -> Unit>>()
        val looks = ArrayDeque<Pair<String, (SupportRead<SupportErasure>) -> Unit>>()
        val logs = ArrayDeque<(SupportRead<SupportBundle>) -> Unit>()
        val agentReads = ArrayDeque<(SupportRead<SupportAgentSettings>) -> Unit>()
        val agentSets = ArrayDeque<Pair<Pair<SupportAgentSwitch, Boolean>, (SidecarAnswer) -> Unit>>()
        val automaticReads = ArrayDeque<(SupportRead<SupportAutomatic>) -> Unit>()
        val automaticSets = ArrayDeque<Pair<Boolean, (SidecarAnswer) -> Unit>>()
        var closed = false

        override fun wake(answer: (SidecarAnswer) -> Unit) {
            events.add("$name:wake")
            wakes.addLast(answer)
        }

        override fun conversation(answer: (SupportRead<List<SupportItem>>) -> Unit) {
            events.add("$name:conversation")
            conversations.addLast(answer)
        }

        override fun disclosure(answer: (SupportRead<SupportDisclosure>) -> Unit) {
            events.add("$name:disclosure")
            disclosures.addLast(answer)
        }

        override fun openDisclosure(answer: (SidecarAnswer) -> Unit) {
            events.add("$name:open-notice")
            opens.addLast(answer)
        }

        override fun ackDisclosure(answer: (SidecarAnswer) -> Unit) {
            events.add("$name:ack")
            acks.addLast(answer)
        }

        override fun send(message: SupportOutgoing, answer: (SupportSendAnswer) -> Unit) {
            events.add("$name:send:${message.text}")
            sends.addLast(message to answer)
        }

        override fun delete(entry: String, answer: (SidecarAnswer) -> Unit) {
            events.add("$name:delete:$entry")
            deletes.addLast(entry to answer)
        }

        override fun eraseRecord(entry: String, answer: (SupportRead<SupportErasure>) -> Unit) {
            events.add("$name:erase:$entry")
            erases.addLast(entry to answer)
        }

        override fun eraseRecordProgress(erasureId: String, answer: (SupportRead<SupportErasure>) -> Unit) {
            events.add("$name:look:$erasureId")
            looks.addLast(erasureId to answer)
        }

        override fun logs(answer: (SupportRead<SupportBundle>) -> Unit) {
            events.add("$name:logs")
            logs.addLast(answer)
        }

        override fun agents(answer: (SupportRead<SupportAgentSettings>) -> Unit) {
            events.add("$name:agents")
            agentReads.addLast(answer)
        }

        override fun setAgents(moved: SupportAgentSwitch, on: Boolean, answer: (SidecarAnswer) -> Unit) {
            events.add("$name:set-agents")
            agentSets.addLast((moved to on) to answer)
        }

        override fun automatic(answer: (SupportRead<SupportAutomatic>) -> Unit) {
            automaticReads.addLast(answer)
        }

        override fun setAutomatic(on: Boolean, answer: (SidecarAnswer) -> Unit) {
            events.add("$name:set-automatic:$on")
            automaticSets.addLast(on to answer)
        }

        override fun close() {
            closed = true
            events.add("$name:close")
        }
    }

    // a Sidecar, by the name of the sign-in it belongs to
    private class FakeSidecar(val owner: String)

    private val settings = SupportScreenSettings.default()

    private fun model() = SupportScreenModel<FakeSidecar>(
        openController = { sidecar, listener ->
            val name = "${sidecar.owner}#${controllers.size + 1}"
            events.add("$name:open")
            FakeController(name, sidecar.owner, listener).also { controllers.add(it) }
        },
        images = { uris, answer -> imageReads.add(uris to answer) },
        post = { posted.addLast(it) },
        after = { millis, block ->
            assertEquals(settings.eraseProgressMillis, millis)
            waits.addLast(block)
        },
        zone = { ZoneId.of("UTC") },
        settings = settings,
        onRead = { readCount += 1 },
    )

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    private val controller: FakeController get() = controllers.last()

    private fun answerWake(answer: SidecarAnswer = SidecarAnswer.Done("0")) {
        controller.wakes.removeFirst()(answer)
        runPosted()
    }

    private fun answerConversation(vararg items: SupportItem) {
        controller.conversations.removeFirst()(SupportRead.Ok(items.toList()))
        runPosted()
    }

    private fun answerNotice(disclosure: SupportDisclosure = acknowledged) {
        controller.disclosures.removeFirst()(SupportRead.Ok(disclosure))
        runPosted()
    }

    private fun answerSend(answer: SupportSendAnswer): SupportOutgoing {
        val (message, respond) = controller.sends.removeFirst()
        respond(answer)
        runPosted()
        return message
    }

    private val acknowledged = SupportDisclosure(
        id = SUPPORT_DISCLOSURE_ID, version = 1, revision = 0, locale = "en", summary = "who reads this",
        exposedLines = listOf("e"), privateLines = listOf("p"), acknowledged = 1, changed = false,
    )
    private val unread = acknowledged.copy(acknowledged = 0)

    private fun item(entry: String, status: String = "received", waiting: List<String> = listOf()) = SupportItem(
        entry = entry,
        status = status,
        fixedIn = "",
        updatedMillis = 1_796_083_200_000,
        messages = listOf(SupportMessage(1, "you", "human", "about $entry", 1_796_083_200_000, reply = false)),
        waiting = waiting,
        notSent = listOf(),
        approvalPending = listOf(),
    )

    /** The first reads of a screen that shows on an open Sidecar, all held. */
    private fun shown(owner: String = "a"): SupportScreenModel<FakeSidecar> {
        val model = model()
        model.setVisible(true)
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar(owner))
        return model
    }

    /** A screen that shows with one item, its notice acknowledged and the service answering. */
    private fun openModel(vararg items: SupportItem = arrayOf(item("100171"))): SupportScreenModel<FakeSidecar> {
        val model = shown()
        answerConversation(*items)
        answerNotice()
        answerWake()
        // what the wake brought
        answerConversation(*items)
        events.clear()
        return model
    }

    /** A screen that shows with nothing written and the notice still to read. */
    private fun firstModel(): SupportScreenModel<FakeSidecar> {
        val model = shown()
        answerConversation()
        answerNotice(unread)
        answerWake()
        answerConversation()
        events.clear()
        return model
    }

    private fun composer(model: SupportScreenModel<FakeSidecar>) = model.ui.composer

    private fun notice(model: SupportScreenModel<FakeSidecar>) = model.ui.sheet as SupportSheet.Notice

    private fun attach(model: SupportScreenModel<FakeSidecar>) = model.ui.sheet as SupportSheet.Attach

    // ---- opening, and whose conversation it is

    @Test
    fun itOpensOnlyWhereTheSidecarRunsAndReadsOnlyWhileTheScreenShows() {
        val model = model()
        model.setSidecar(FakeSidecar("a"))
        for (state in listOf(
            SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Paused, SidecarHostState.Starting,
            SidecarHostState.Locked, SidecarHostState.Unenrolled(""), SidecarHostState.Revoked,
            SidecarHostState.Unavailable("not_preview"),
        )) {
            model.setHost(state)
            assertTrue("$state", model.ui.body is SupportBody.Host)
        }
        assertEquals(listOf<String>(), events)

        // hidden, it opens and reads nothing: a read marks the replies read
        model.setHost(SidecarHostState.Online)
        assertEquals(listOf("a#1:open"), events)
        controller.listener.onUpdate()
        controller.listener.onDisclosuresChanged()
        runPosted()
        assertEquals(listOf("a#1:open"), events)

        model.setVisible(true)
        assertEquals(listOf("a#1:open", "a#1:wake", "a#1:conversation", "a#1:disclosure"), events)
        assertEquals(SupportBody.Loading, model.ui.body)
    }

    @Test
    fun eachAppearanceReadsAgainAndAHiddenScreenReadsNothing() {
        val model = openModel()
        model.setVisible(false)
        controller.listener.onUpdate()
        runPosted()
        assertEquals(listOf<String>(), events)
        model.setVisible(true)
        assertEquals(listOf("a#1:wake", "a#1:conversation", "a#1:disclosure"), events)
        assertEquals(2, readCount)
    }

    @Test
    fun updatesReadTheConversationOneReadAtATime() {
        val model = openModel()
        repeat(3) { controller.listener.onUpdate() }
        runPosted()
        // the three cost one read, and one more after it
        assertEquals(listOf("a#1:conversation"), events)
        answerConversation(item("100171"), item("100170"))
        assertEquals(listOf("a#1:conversation", "a#1:conversation"), events)
        answerConversation(item("100172"), item("100171"))
        assertEquals(listOf("a#1:conversation", "a#1:conversation"), events)
        val rows = (model.ui.body as SupportBody.Thread).rows
        assertEquals(listOf("100171", "100172"), rows.filterIsInstance<SupportRow.Item>().map { it.entry })
    }

    @Test
    fun aBackgroundKeepsTheConversationAndTheDraftAndClosesTheController() {
        val model = openModel()
        model.editDraft("half a thought")
        model.setSidecar(null)
        model.setHost(SidecarHostState.Paused)
        assertTrue(controllers[0].closed)
        assertTrue(model.ui.body is SupportBody.Thread)
        assertEquals("half a thought", model.draft)
        // shown and not ready: nothing can be sent, or deleted
        assertEquals(SupportComposer.Open(acknowledged, ready = false), composer(model))
        assertFalse(model.ui.open)
        model.requestDelete("100171")
        assertNull(model.ui.confirm)
        model.send()
        assertEquals(listOf("a#1:close"), events)

        // the same person's Sidecar, opened again
        model.setHost(SidecarHostState.Starting)
        model.setSidecar(FakeSidecar("a"))
        model.setHost(SidecarHostState.Online)
        assertEquals(listOf("a#1:close", "a#2:open", "a#2:wake", "a#2:conversation", "a#2:disclosure"), events)
        assertEquals("half a thought", model.draft)
        assertEquals(SupportComposer.Open(acknowledged, ready = true), composer(model))
    }

    @Test
    fun anotherPersonsSidecarFindsNothingOfTheFirst() {
        val model = openModel()
        model.editDraft("a secret of a's")
        model.replyTo("100171")
        model.requestDelete("100171")
        model.setSidecar(null)
        model.setSidecar(FakeSidecar("b"))
        assertEquals("", model.draft)
        assertEquals("", model.ui.replyTo)
        assertNull(model.ui.confirm)
        assertEquals(SupportBody.Loading, model.ui.body)
        assertEquals(SupportComposer.Hidden, composer(model))
    }

    @Test
    fun aSignOutARemovalAndAnEndedSessionDropWhatIsHeld() {
        for (left in listOf(
            SidecarHostState.NotSignedIn, SidecarHostState.Off, SidecarHostState.Revoked,
            SidecarHostState.Unenrolled("session_ended"),
        )) {
            val model = openModel()
            model.editDraft("mine")
            model.setSidecar(null)
            model.setHost(left)
            assertEquals("$left", "", model.draft)
            assertTrue("$left", model.ui.body is SupportBody.Host)
            // and nothing of it comes back with the next sign-in of the same id
            model.setHost(SidecarHostState.Online)
            model.setSidecar(FakeSidecar("a"))
            assertEquals("$left", SupportBody.Loading, model.ui.body)
            controllers.clear()
        }
    }

    @Test
    fun anAnswerOfAnEarlierSidecarChangesNothing() {
        val model = shown()
        val first = controller
        model.setSidecar(null)
        model.setSidecar(FakeSidecar("b"))
        first.conversations.removeFirst()(SupportRead.Ok(listOf(item("100171"))))
        first.disclosures.removeFirst()(SupportRead.Ok(acknowledged))
        first.wakes.removeFirst()(SidecarAnswer.Done("0"))
        first.listener.onUpdate()
        runPosted()
        assertEquals(SupportBody.Loading, model.ui.body)
        assertEquals(0, readCount)
        assertEquals(1, controller.conversations.size)
    }

    @Test
    fun nothingUpdatesOnceTheScreenIsGone() {
        val model = openModel()
        val last = model.ui
        controller.listener.onUpdate()
        model.close()
        runPosted()
        assertTrue(controller.closed)
        assertSame(last, model.ui)
        model.setHost(SidecarHostState.Offline(""))
        model.setSidecar(FakeSidecar("a"))
        model.setVisible(true)
        assertEquals(listOf("a#1:close"), events)
    }

    // ---- the service off, and out of reach

    @Test
    fun theServiceOffIsNotOpenYetWithTheSdksWordsAndNeverAConversation() {
        val model = shown()
        answerConversation()
        answerNotice(unread)
        // asked, not yet told
        assertEquals(SupportBody.Loading, model.ui.body)
        answerWake(SidecarAnswer.Refused("", ready))
        assertEquals(SupportBody.NotOpen(ready), model.ui.body)
        assertEquals(SupportComposer.Hidden, composer(model))
        model.openFirstNotice()
        model.openAttach()
        model.send()
        assertNull(model.ui.sheet)
        assertEquals(0, controller.sends.size)
    }

    @Test
    fun tryAgainAsksTheServiceAgain() {
        val model = shown()
        answerConversation()
        answerNotice(unread)
        answerWake(SidecarAnswer.Refused("", ready))
        events.clear()
        model.retry()
        assertEquals(SupportBody.Loading, model.ui.body)
        assertEquals(listOf("a#1:wake", "a#1:conversation", "a#1:disclosure"), events)
        // pressed again meanwhile, it asks nothing more
        model.retry()
        assertEquals(3, events.size)
        answerWake()
        assertEquals(SupportBody.Empty, model.ui.body)
    }

    @Test
    fun aServiceThatAnsweredOnceIsOpenThoughItCannotBeReachedNow() {
        val model = firstModel()
        assertEquals(SupportBody.Empty, model.ui.body)
        model.setVisible(false)
        model.setVisible(true)
        answerWake(SidecarAnswer.Refused("", "timed out"))
        assertEquals(SupportBody.Empty, model.ui.body)
        assertEquals(SupportBanner.Unreached("timed out"), model.ui.banner)
    }

    @Test
    fun aConversationThatCannotBeReadSaysWhyAndIsReadAgainOnTryAgain() {
        val model = shown()
        controller.conversations.removeFirst()(SupportRead.Failed("no store"))
        runPosted()
        assertEquals(SupportBody.Failed("no store"), model.ui.body)
        model.retry()
        answerConversation(item("100171"))
        assertTrue(model.ui.body is SupportBody.Thread)
        // a later failure keeps what was read
        controller.listener.onUpdate()
        runPosted()
        controller.conversations.removeFirst()(SupportRead.Failed("no store"))
        runPosted()
        assertTrue(model.ui.body is SupportBody.Thread)
        assertEquals(SupportBanner.Stale("no store"), model.ui.banner)
        assertEquals(1, readCount)
    }

    // ---- the notice

    @Test
    fun theFirstTouchOfTheComposerShowsTheWholeNoticeAndTheAcknowledgmentOpensIt() {
        val model = firstModel()
        assertEquals(SupportComposer.AsksFirst(unread), composer(model))
        model.openFirstNotice()
        assertEquals(SupportSheet.Notice(unread, asks = true), model.ui.sheet)
        assertEquals(listOf("a#1:open-notice"), events)

        model.acknowledge()
        assertTrue(notice(model).acknowledging)
        // a second tap acknowledges nothing twice
        model.acknowledge()
        assertEquals(1, controller.acks.size)
        controller.acks.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        assertNull(model.ui.sheet)
        // asked of the sdk, not assumed: the composer opens on its answer
        assertEquals(SupportComposer.AsksFirst(unread), composer(model))
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        answerNotice(acknowledged)
        assertEquals(SupportComposer.Open(acknowledged, ready = true), composer(model))
        assertEquals(1, model.composerFocus)
    }

    @Test
    fun notNowAcknowledgesNothing() {
        val model = firstModel()
        model.openFirstNotice()
        model.dismissSheet()
        assertNull(model.ui.sheet)
        assertEquals(0, controller.acks.size)
        model.editDraft("hello")
        model.send()
        assertEquals(0, controller.sends.size)
        // the paperclip asks too
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        model.openAttach()
        assertEquals(SupportSheet.Notice(unread, asks = true), model.ui.sheet)
    }

    @Test
    fun theAcknowledgmentTakesTheTextOnTheSheetSoItIsNotReadUnderIt() {
        val model = firstModel()
        model.openFirstNotice()
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        events.clear()
        // the disclosures changed under the open sheet, and the screen came back
        controller.listener.onDisclosuresChanged()
        runPosted()
        model.setVisible(false)
        model.setVisible(true)
        assertFalse(events.contains("a#1:disclosure"))
        // nor while the acknowledgment is under way
        model.acknowledge()
        model.dismissSheet()
        assertFalse(events.contains("a#1:disclosure"))
        controller.acks.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        assertTrue(events.contains("a#1:disclosure"))
    }

    @Test
    fun aReadDeferredByTheSheetRunsWhenItCloses() {
        val model = firstModel()
        model.openFirstNotice()
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        controller.listener.onDisclosuresChanged()
        runPosted()
        assertEquals(0, controller.disclosures.size)
        model.dismissSheet()
        assertEquals(1, controller.disclosures.size)
    }

    @Test
    fun aTouchWhileTheNoticeIsBeingReadShowsTheOneThatComes() {
        val model = firstModel()
        controller.listener.onDisclosuresChanged()
        runPosted()
        model.openFirstNotice()
        assertNull(model.ui.sheet)
        val next = unread.copy(version = 2)
        answerNotice(next)
        assertEquals(SupportSheet.Notice(next, asks = true), model.ui.sheet)
    }

    @Test
    fun aTouchWhileAnEarlierOpeningIsUnderWayIsNotLost() {
        val model = firstModel()
        model.openFirstNotice()
        model.dismissSheet()
        // the first opening has not answered yet
        model.openFirstNotice()
        assertNull(model.ui.sheet)
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        assertEquals(SupportSheet.Notice(unread, asks = true), model.ui.sheet)
        // one let go of for another sheet does not come back over it
        model.dismissSheet()
        model.openFirstNotice()
        model.openAgents()
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        assertTrue(model.ui.sheet is SupportSheet.Agents)
    }

    @Test
    fun aNoticeThatMovedOnUnderTheSheetShowsTheNewTextToBeReadAgain() {
        val model = firstModel()
        model.openFirstNotice()
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        model.acknowledge()
        controller.acks.removeFirst()(SidecarAnswer.Refused("error", "disclosure_changed"))
        runPosted()
        val next = unread.copy(version = 2, summary = "more people read this")
        answerNotice(next)
        // the new text, asking, with no acknowledgment carried over, and
        // opened as the first was
        assertEquals(SupportSheet.Notice(next, asks = true, changed = true), model.ui.sheet)
        assertEquals(0, controller.acks.size)
        assertEquals(1, controller.opens.size)
        // read again by the person, it is acknowledged as any other
        model.acknowledge()
        assertEquals(1, controller.acks.size)
    }

    @Test
    fun anAcknowledgmentThatWasNotTakenSaysWhyAndAsksStill() {
        val model = firstModel()
        model.openFirstNotice()
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        model.acknowledge()
        controller.acks.removeFirst()(SidecarAnswer.Refused("error", "the vault is not writable"))
        runPosted()
        answerNotice(unread)
        assertEquals(
            SupportSheet.Notice(unread, asks = true, error = "the vault is not writable"),
            model.ui.sheet,
        )
        assertTrue(composer(model) is SupportComposer.AsksFirst)
    }

    @Test
    fun aNoticeThatCannotBeReadClosesTheComposer() {
        val model = openModel()
        assertTrue(composer(model) is SupportComposer.Open)
        controller.listener.onDisclosuresChanged()
        runPosted()
        controller.disclosures.removeFirst()(SupportRead.Failed("policy_unavailable"))
        runPosted()
        assertEquals(SupportComposer.NoNotice("policy_unavailable"), composer(model))
        model.editDraft("hello")
        model.send()
        assertEquals(0, controller.sends.size)
    }

    @Test
    fun aNoticeMarkedChangedIsReadAgainOnceItWasOpened() {
        val model = openModel()
        controller.listener.onDisclosuresChanged()
        runPosted()
        val next = acknowledged.copy(version = 2, changed = true)
        answerNotice(next)
        assertEquals(SupportComposer.AsksFirst(next), composer(model))
        model.readNotice()
        // the sdk tells of the opening; the line is read again once the sheet closes
        controller.listener.onDisclosuresChanged()
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        assertEquals(0, controller.disclosures.size)
        model.dismissSheet()
        answerNotice(next.copy(changed = false))
        assertEquals(SupportComposer.AsksFirst(next.copy(changed = false)), composer(model))
    }

    @Test
    fun readMoreShowsTheNoticeWithoutAskingAgain() {
        val model = openModel()
        model.readNotice()
        assertEquals(SupportSheet.Notice(acknowledged, asks = false), model.ui.sheet)
        model.acknowledge()
        assertEquals(0, controller.acks.size)
    }

    // ---- sending

    @Test
    fun aQueuedMessageLeavesTheComposerEmptyAndShowsUntilSupportHasIt() {
        val model = openModel()
        model.editDraft("any news?")
        model.send()
        assertTrue(model.ui.sending)
        // what is on its way is not edited under it
        model.editDraft("something else")
        assertEquals("any news?", model.draft)
        val sent = answerSend(SupportSendAnswer.Queued("ref1"))
        assertEquals(SupportOutgoing("any news?", "", logs = false, images = listOf(), secretConfirmed = false), sent)
        assertFalse(model.ui.sending)
        assertEquals("", model.draft)
        // read again, with the message in the outbox: it shows what was sent
        answerConversation(item("", status = "sending", waiting = listOf("ref1")).copy(messages = listOf()), item("100171"))
        val rows = (model.ui.body as SupportBody.Thread).rows
        assertEquals("any news?", rows.filterIsInstance<SupportRow.Outbox>().single().text)
    }

    @Test
    fun aBlankMessageIsNotSentAndTwoTapsSendOnce() {
        val model = openModel()
        model.editDraft("  \n ")
        model.send()
        assertEquals(0, controller.sends.size)
        model.editDraft("hello")
        model.send()
        model.send()
        assertEquals(1, controller.sends.size)
    }

    @Test
    fun aRefusalKeepsTheDraftAndSaysWhyUntilItIsEdited() {
        val model = openModel()
        model.editDraft("too much")
        model.send()
        answerSend(SupportSendAnswer.Refused("too_long", "too_long"))
        assertEquals("too much", model.draft)
        assertEquals(SupportNotice.Refused(R.string.support_refused_long, ""), model.ui.notice)
        model.editDraft("less")
        assertNull(model.ui.notice)
    }

    @Test
    fun aSecretTheScanFoundIsSentOnlyAsTheMessageItReadAndOnlyOnTheWord() {
        val model = openModel()
        model.editDraft("my key is ghp_x")
        model.send()
        answerSend(SupportSendAnswer.Refused("secret_warned", "secret_warned: github_token at byte 10 of the text"))
        val asked = model.ui.confirm as SupportConfirm.Secret
        assertEquals("secret_warned: github_token at byte 10 of the text", asked.detail)
        assertEquals("my key is ghp_x", model.draft)
        assertEquals(0, controller.sends.size)

        // Keep editing: nothing goes
        model.dismissConfirm()
        assertNull(model.ui.confirm)
        assertEquals(0, controller.sends.size)

        model.send()
        answerSend(SupportSendAnswer.Refused("secret_warned", "x"))
        // a draft that changed behind the dialog is not what goes
        model.editDraft("my key is ghp_x and more")
        model.sendAnyway()
        val sent = answerSend(SupportSendAnswer.Queued("ref1"))
        assertEquals(SupportOutgoing("my key is ghp_x", "", logs = false, images = listOf(), secretConfirmed = true), sent)
        // a confirmation is one message's
        model.editDraft("my key is ghp_x")
        model.send()
        assertFalse(controller.sends.single().first.secretConfirmed)
    }

    @Test
    fun aMessageRefusedForWantOfTheNoticeShowsTheNoticeAndKeepsTheDraft() {
        val model = openModel()
        model.editDraft("hello")
        model.send()
        answerSend(SupportSendAnswer.Refused("disclosure_required", "disclosure_required: support:urnetwork"))
        assertEquals("hello", model.draft)
        assertEquals(SupportComposer.Waiting, composer(model))
        val next = acknowledged.copy(version = 2, acknowledged = 1)
        answerNotice(next)
        assertEquals(SupportSheet.Notice(next, asks = true), model.ui.sheet)
        // nothing is sent by the acknowledgment itself
        controller.opens.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        model.acknowledge()
        controller.acks.removeFirst()(SidecarAnswer.Done(""))
        runPosted()
        answerNotice(next.copy(acknowledged = 2))
        assertEquals(0, controller.sends.size)
        assertEquals("hello", model.draft)
    }

    @Test
    fun aNoticeTheSdkCallsMissingThoughItReadsAsAcknowledgedShowsTheSdksWords() {
        val model = openModel()
        model.editDraft("hello")
        model.send()
        answerSend(SupportSendAnswer.Refused("disclosure_required", "disclosure_required: support:urnetwork"))
        answerNotice(acknowledged)
        assertNull(model.ui.sheet)
        assertEquals(
            SupportNotice.Refused(R.string.support_refused, "disclosure_required: support:urnetwork"),
            model.ui.notice,
        )
    }

    @Test
    fun anErrorInPlaceOfAnAnswerClosesTheComposerUntilTheServiceAnswers() {
        val model = openModel()
        model.editDraft("hello")
        model.send()
        answerSend(SupportSendAnswer.Failed(ready))
        assertEquals("hello", model.draft)
        assertEquals(SupportComposer.Closed(ready), composer(model))
        model.send()
        assertEquals(0, controller.sends.size)
        answerWake(SidecarAnswer.Refused("", ready))
        assertEquals(SupportComposer.Closed(ready), composer(model))
        model.retry()
        answerWake()
        assertEquals(SupportComposer.Open(acknowledged, ready = true), composer(model))
        assertEquals("hello", model.draft)
    }

    @Test
    fun anAnswerThatCannotBeReadSendsNothingAgainByItself() {
        val model = openModel()
        model.editDraft("hello")
        model.send()
        answerSend(SupportSendAnswer.Unreadable)
        assertEquals(SupportNotice.Unreadable, model.ui.notice)
        assertEquals("hello", model.draft)
        // the conversation says whether it went
        assertEquals(1, controller.conversations.size)
        assertEquals(0, controller.sends.size)
    }

    @Test
    fun anAnswerThatComesAfterABackgroundStillSettlesTheMessage() {
        val model = openModel()
        model.editDraft("hello")
        model.send()
        val first = controller
        model.setSidecar(null)
        model.setHost(SidecarHostState.Paused)
        assertTrue(model.ui.sending)
        first.sends.removeFirst().second(SupportSendAnswer.Queued("ref1"))
        runPosted()
        assertFalse(model.ui.sending)
        assertEquals("", model.draft)
        // and one that comes after another person signed in settles nothing of theirs
        val other = openModel()
        other.editDraft("mine")
        other.send()
        val sender = controller
        other.setSidecar(null)
        other.setSidecar(FakeSidecar("b"))
        other.editDraft("theirs")
        sender.sends.removeFirst().second(SupportSendAnswer.Queued("ref2"))
        runPosted()
        assertEquals("theirs", other.draft)
    }

    @Test
    fun aMessageThatWaitsForAnApprovalIsOnItsWayToo() {
        val model = openModel()
        model.editDraft("hello")
        model.send()
        answerSend(SupportSendAnswer.ApprovalPending("ref1"))
        assertEquals("", model.draft)
        assertNull(model.ui.notice)
    }

    @Test
    fun theTextsKeptForTheOutboxAreBounded() {
        val model = openModel()
        repeat(settings.sentTextMaxCount + 1) { index ->
            model.editDraft("message $index")
            model.send()
            answerSend(SupportSendAnswer.Queued("ref$index"))
            while (controller.conversations.isNotEmpty()) {
                answerConversation()
            }
        }
        controller.listener.onUpdate()
        runPosted()
        answerConversation(
            item("", status = "sending", waiting = listOf("ref0", "ref1")).copy(messages = listOf()),
        )
        val rows = (model.ui.body as SupportBody.Thread).rows.filterIsInstance<SupportRow.Outbox>()
        assertEquals(mapOf("outbox:ref0" to null, "outbox:ref1" to "message 1"), rows.associate { it.key to it.text })
    }

    // ---- attachments

    private fun image(name: String = "screenshot-1.png") = SupportImage(name, byteArrayOf(1))

    private fun chosen(model: SupportScreenModel<FakeSidecar>, vararg images: SupportImage?) {
        model.chooseImages(images.indices.map { "content://$it" })
        imageReads.removeFirst().second(images.toList())
        runPosted()
    }

    @Test
    fun nothingIsAttachedUnlessItIsCheckedAndAdded() {
        val model = openModel()
        model.openAttach()
        assertEquals(SupportAttachments(), attach(model).selection)
        chosen(model, image())
        model.setBundleChecked(true)
        // closed without Add: nothing goes
        model.dismissSheet()
        assertEquals(SupportAttachments(), model.ui.attachments)

        model.openAttach()
        chosen(model, image())
        model.setImagesChecked(false)
        model.addSelection()
        assertEquals(listOf<SupportImage>(), model.ui.attachments.sentImages)
        model.editDraft("hello")
        model.send()
        val sent = answerSend(SupportSendAnswer.Queued("ref1"))
        assertEquals(listOf<SupportImage>(), sent.images)
        assertFalse(sent.logs)
    }

    @Test
    fun whatIsCheckedGoesWithOneMessageAndTheNextStartsWithNone() {
        val model = openModel()
        model.openAttach()
        val picture = image()
        chosen(model, picture)
        model.setBundleChecked(true)
        assertEquals(2, attach(model).selection.checkedCount)
        model.addSelection()
        assertNull(model.ui.sheet)
        model.editDraft("look")
        model.send()
        val sent = answerSend(SupportSendAnswer.Queued("ref1"))
        assertSame(picture, sent.images.single())
        assertTrue(sent.logs)
        assertEquals(SupportAttachments(), model.ui.attachments)
        // a chip's remove takes it off again
        model.openAttach()
        chosen(model, image())
        model.setBundleChecked(true)
        model.addSelection()
        model.removeImages()
        assertEquals(listOf<SupportImage>(), model.ui.attachments.sentImages)
        model.removeBundle()
        assertEquals(0, model.ui.attachments.checkedCount)
    }

    @Test
    fun imagesAreBoundedAndOneThatCannotBeUsedIsSaid() {
        val model = openModel()
        model.openAttach()
        // a fourth is not even read
        model.chooseImages(listOf("content://1", "content://2", "content://3", "content://4"))
        assertTrue(attach(model).readingImages)
        val (uris, answer) = imageReads.removeFirst()
        assertEquals(listOf("content://1", "content://2", "content://3"), uris)
        // Add waits for them, and a second pick does too
        model.addSelection()
        assertNotNull(model.ui.sheet)
        model.chooseImages(listOf("content://5"))
        assertEquals(0, imageReads.size)
        answer(listOf(image("screenshot-1.png"), null, image("screenshot-2.png")))
        runPosted()
        assertEquals(2, attach(model).selection.images.size)
        assertEquals(SupportNotice.ImageRefused, attach(model).notice)

        chosen(model, image("screenshot-3.png"))
        assertEquals(3, attach(model).selection.images.size)
        model.chooseImages(listOf("content://6"))
        assertEquals(0, imageReads.size)
        assertEquals(SupportNotice.ImageLimit(3), attach(model).notice)
        // one taken off makes room
        model.removeSelectedImage(1)
        assertEquals(listOf("screenshot-1.png", "screenshot-3.png"), attach(model).selection.images.map { it.name })
        // backing out of the picker changes nothing
        model.chooseImages(listOf())
        assertEquals(2, attach(model).selection.images.size)
    }

    @Test
    fun aFailedPickCannotCheckAnEarlierScreenshotAgain() {
        val model = openModel()
        model.openAttach()
        val earlier = image()
        chosen(model, earlier)
        model.setImagesChecked(false)
        model.addSelection()

        model.openAttach()
        chosen(model, null)
        assertEquals(SupportNotice.ImageRefused, attach(model).notice)
        assertSame(earlier, attach(model).selection.images.single())
        model.addSelection()
        model.editDraft("synthetic")
        model.send()
        val message = answerSend(SupportSendAnswer.Queued("ref"))
        assertFalse(SupportJson.sendRequest(message).contains("\"files\""))
        assertTrue(message.images.isEmpty())
    }

    @Test
    fun aFailedPickLeavesTheCheckedPreviewAndBundleAlone() {
        val model = openModel()
        model.openAttach()
        val earlier = image()
        chosen(model, earlier)
        model.setBundleChecked(true)
        chosen(model, null)
        assertEquals(SupportNotice.ImageRefused, attach(model).notice)
        assertEquals(2, attach(model).selection.checkedCount)
        model.addSelection()
        model.editDraft("synthetic")
        model.send()
        val sent = answerSend(SupportSendAnswer.Queued("ref"))
        assertSame(earlier, sent.images.single())
        assertTrue(sent.logs)
    }

    @Test
    fun confirmingAWarningSendsTheSamePreviewAndThenReleasesTheSelection() {
        val model = openModel()
        model.openAttach()
        val preview = image()
        chosen(model, preview)
        model.addSelection()
        model.editDraft("synthetic")
        model.send()
        val warning = answerSend(SupportSendAnswer.Refused("secret_warned", "synthetic"))
        val first = SupportJson.sendRequest(warning)
        assertSame(preview, warning.images.single())
        assertFalse(first.contains("content://"))
        assertEquals(0, imageReads.size)
        model.sendAnyway()
        val confirmed = answerSend(SupportSendAnswer.Queued("ref"))
        assertTrue(confirmed.secretConfirmed)
        assertEquals(first, SupportJson.sendRequest(confirmed.copy(secretConfirmed = false)))
        assertSame(preview, confirmed.images.single())
        assertEquals(0, imageReads.size)
        assertEquals(SupportAttachments(), model.ui.attachments)
    }

    @Test
    fun aPendingPreviewCannotMoveToAnotherSignIn() {
        val model = openModel()
        model.openAttach()
        model.chooseImages(listOf("content://synthetic"))
        model.setSidecar(FakeSidecar("other"))
        answerConversation()
        answerNotice()
        answerWake()
        answerConversation()
        model.openAttach()
        imageReads.removeFirst().second(listOf(image()))
        runPosted()
        assertTrue(attach(model).selection.images.isEmpty())
        assertEquals(SupportAttachments(), model.ui.attachments)
    }

    @Test
    fun imagesReadForASheetThatClosedAreDropped() {
        val model = openModel()
        model.openAttach()
        model.chooseImages(listOf("content://1"))
        model.dismissSheet()
        model.openAttach()
        imageReads.removeFirst().second(listOf(image()))
        runPosted()
        assertEquals(listOf<SupportImage>(), attach(model).selection.images)
    }

    @Test
    fun thePhotoPickersBackgroundKeepsTheSheetAndTheDraft() {
        val model = openModel()
        model.editDraft("look at this")
        model.openAttach()
        // the picker covers the app, whose host closes the Sidecar (AN-45)
        model.setVisible(false)
        model.setSidecar(null)
        model.setHost(SidecarHostState.Paused)
        chosen(model, image())
        model.setHost(SidecarHostState.Starting)
        model.setVisible(true)
        assertEquals(1, attach(model).selection.images.size)
        model.addSelection()
        assertEquals("look at this", model.draft)
        model.send()
        assertEquals(0, controller.sends.size)
        model.setSidecar(FakeSidecar("a"))
        model.setHost(SidecarHostState.Online)
        model.send()
        assertEquals(1, controller.sends.single().first.images.size)
    }

    @Test
    fun theBundleIsPreviewedWholeAndAFailureSaysWhy() {
        val model = openModel()
        model.openAttach()
        model.previewBundle()
        assertEquals(SupportBundlePreview.Loading, attach(model).preview)
        // asked once
        model.previewBundle()
        assertEquals(1, controller.logs.size)
        controller.logs.removeFirst()(SupportRead.Failed("no support log runs in this app"))
        runPosted()
        assertEquals(SupportBundlePreview.Failed("no support log runs in this app"), attach(model).preview)
        model.previewBundle()
        val bundle = SupportBundle(listOf("os" to "android"), 1, 2, 0, listOf())
        controller.logs.removeFirst()(SupportRead.Ok(bundle))
        runPosted()
        assertEquals(SupportBundlePreview.Shown(bundle), attach(model).preview)
        // a preview checks nothing
        assertFalse(attach(model).selection.bundleChecked)
        model.closePreview()
        assertNull(attach(model).preview)
        // one closed before its answer stays closed
        model.previewBundle()
        model.closePreview()
        controller.logs.removeFirst()(SupportRead.Ok(bundle))
        runPosted()
        assertNull(attach(model).preview)
    }

    // ---- an item: reply and delete

    @Test
    fun aReplyContinuesItsItemWithoutTheBundleNobodyCouldPreview() {
        val model = openModel()
        model.openAttach()
        model.setBundleChecked(true)
        model.addSelection()
        model.replyTo("100171")
        assertEquals("100171", model.ui.replyTo)
        assertEquals(1, model.composerFocus)
        assertFalse(model.ui.attachments.bundleChecked)
        // the sheet does not offer it there
        model.openAttach()
        assertTrue(attach(model).followUp)
        model.setBundleChecked(true)
        assertFalse(attach(model).selection.bundleChecked)
        model.previewBundle()
        assertEquals(0, controller.logs.size)
        model.dismissSheet()

        model.editDraft("any news?")
        model.send()
        val sent = answerSend(SupportSendAnswer.Queued("ref1"))
        assertEquals("100171", sent.entry)
        assertFalse(sent.logs)
        assertEquals("", model.ui.replyTo)
    }

    @Test
    fun onlyAnItemSupportHoldsIsContinuedOrDeleted() {
        val model = openModel(item("100171"), item("100172", status = "sending", waiting = listOf("ref1")))
        model.replyTo("100172")
        assertEquals("", model.ui.replyTo)
        model.requestDelete("100172")
        model.requestDelete("")
        model.requestDelete("100199")
        assertNull(model.ui.confirm)
        // one that goes while it is being answered is let go of
        model.replyTo("100171")
        controller.listener.onUpdate()
        runPosted()
        answerConversation()
        assertEquals("", model.ui.replyTo)
        model.replyTo("100171")
        assertEquals("", model.ui.replyTo)
    }

    @Test
    fun aReplyCanBeLetGoOf() {
        val model = openModel()
        model.replyTo("100171")
        model.clearReply()
        model.editDraft("new")
        model.send()
        assertEquals("", controller.sends.single().first.entry)
    }

    @Test
    fun deletingAsksFirstAndTakesTheItemOffOnceTheServiceDid() {
        val model = openModel(item("100171"), item("100172"))
        model.requestDelete("100171")
        assertEquals(SupportConfirm.Delete("100171"), model.ui.confirm)
        model.dismissConfirm()
        assertEquals(0, controller.deletes.size)

        model.requestDelete("100171")
        model.confirmDelete()
        assertEquals(setOf("100171"), model.ui.deleting)
        // asked once while it runs
        model.requestDelete("100171")
        assertNull(model.ui.confirm)
        controller.deletes.removeFirst().second(SidecarAnswer.Done(""))
        runPosted()
        assertEquals(setOf<String>(), model.ui.deleting)
        val rows = (model.ui.body as SupportBody.Thread).rows
        assertEquals(listOf("100172"), rows.filterIsInstance<SupportRow.Item>().map { it.entry })
        assertEquals(1, controller.conversations.size)
    }

    @Test
    fun aDeleteThatFailedKeepsTheItemAndSaysWhy() {
        val model = openModel()
        model.requestDelete("100171")
        model.confirmDelete()
        controller.deletes.removeFirst().second(SidecarAnswer.Refused("error", "no_host"))
        runPosted()
        assertEquals(SupportNotice.DeleteFailed("100171", "no_host"), model.ui.notice)
        assertEquals(setOf<String>(), model.ui.deleting)
        assertTrue(model.ui.body is SupportBody.Thread)
    }

    // ---- the person's own record of an item they deleted

    private fun erasure(state: SupportErasureState, erased: Int = 0, error: String = "") = SupportErasure(
        erasureId = "e1", state = state, entryCount = 3, erasedCount = erased, unreadCount = 0, teamKeepsRow = true, error = error,
    )

    private fun passTime() {
        waits.removeFirst()()
        runPosted()
    }

    /** A screen whose item the service deleted, the conversation read again. */
    private fun deletedModel(): SupportScreenModel<FakeSidecar> {
        val model = openModel(item("100171"))
        model.requestDelete("100171")
        model.confirmDelete()
        controller.deletes.removeFirst().second(SidecarAnswer.Done(""))
        runPosted()
        answerConversation()
        events.clear()
        return model
    }

    private fun step(model: SupportScreenModel<FakeSidecar>) = model.ui.records.single().step

    @Test
    fun aDeleteOffersTheRecordNextAndErasesNothingOfItByItself() {
        val model = deletedModel()
        assertEquals(listOf(SupportRecordCard("100171", SupportRecordStep.Offered())), model.ui.records)
        // the conversation is empty now, and the offer stands over it
        assertEquals(SupportBody.Empty, model.ui.body)
        assertNull(model.ui.confirm)
        assertEquals(listOf<String>(), events)

        // asked for, and left at its own question
        model.requestRecordErase("100171")
        assertEquals(SupportConfirm.EraseRecord("100171"), model.ui.confirm)
        model.confirmDelete()
        model.sendAnyway()
        assertEquals(SupportConfirm.EraseRecord("100171"), model.ui.confirm)
        model.dismissConfirm()
        model.confirmRecordErase()
        assertEquals(listOf<String>(), events)

        model.dismissRecord("100171")
        assertEquals(listOf<SupportRecordCard>(), model.ui.records)
        model.requestRecordErase("100171")
        assertNull(model.ui.confirm)
    }

    @Test
    fun aDeleteThatFailedOffersNoErasure() {
        val model = openModel()
        model.requestDelete("100171")
        model.confirmDelete()
        controller.deletes.removeFirst().second(SidecarAnswer.Refused("error", "no_host"))
        runPosted()
        assertEquals(listOf<SupportRecordCard>(), model.ui.records)
        // the record of an item support still holds is not the person's to erase here
        model.requestRecordErase("100171")
        assertNull(model.ui.confirm)
    }

    @Test
    fun aConfirmedErasureShowsItsProgressUntilItEnds() {
        val model = deletedModel()
        model.requestRecordErase("100171")
        model.confirmRecordErase()
        assertEquals(SupportRecordStep.Asking, step(model))
        // asked once while it runs, and its card stays
        model.requestRecordErase("100171")
        assertNull(model.ui.confirm)
        model.dismissRecord("100171")
        assertEquals(listOf("a#1:erase:100171"), events)

        controller.erases.removeFirst().second(SupportRead.Ok(erasure(SupportErasureState.Waiting, erased = 1, error = "no route")))
        runPosted()
        assertEquals(SupportRecordStep.Answered(erasure(SupportErasureState.Waiting, erased = 1, error = "no route")), step(model))
        assertEquals(listOf("a#1:erase:100171"), events)
        passTime()
        assertEquals(listOf("a#1:erase:100171", "a#1:look:e1"), events)
        // a look that did not read says so and is taken again
        controller.looks.removeFirst().second(SupportRead.Failed("busy"))
        runPosted()
        assertEquals(SupportRecordStep.Answered(erasure(SupportErasureState.Waiting, erased = 1, error = "no route"), "busy"), step(model))
        passTime()
        controller.looks.removeFirst().second(SupportRead.Ok(erasure(SupportErasureState.Done, erased = 3)))
        runPosted()
        assertEquals(SupportRecordStep.Answered(erasure(SupportErasureState.Done, erased = 3)), step(model))
        assertEquals(0, waits.size)
        assertFalse(model.ui.records.single().offers)
        model.dismissRecord("100171")
        assertEquals(listOf<SupportRecordCard>(), model.ui.records)
    }

    @Test
    fun anErasureThatWasRefusedOrStoppedIsAskedForAgain() {
        val model = deletedModel()
        model.requestRecordErase("100171")
        model.confirmRecordErase()
        controller.erases.removeFirst().second(SupportRead.Failed("the record holds entries not yet sent"))
        runPosted()
        assertEquals(SupportRecordStep.Offered("the record holds entries not yet sent"), step(model))

        model.requestRecordErase("100171")
        model.confirmRecordErase()
        controller.erases.removeFirst().second(SupportRead.Ok(erasure(SupportErasureState.Failed, erased = 2)))
        runPosted()
        assertEquals(SupportRecordStep.Answered(erasure(SupportErasureState.Failed, erased = 2)), step(model))
        assertEquals(0, waits.size)
        // it takes the rest, after its own question again
        model.requestRecordErase("100171")
        assertEquals(SupportConfirm.EraseRecord("100171"), model.ui.confirm)
        model.confirmRecordErase()
        assertEquals(listOf("a#1:erase:100171", "a#1:erase:100171", "a#1:erase:100171"), events)
    }

    @Test
    fun aHiddenScreenLooksAtNoErasureAndItsNextAppearanceDoes() {
        val model = deletedModel()
        model.requestRecordErase("100171")
        model.confirmRecordErase()
        // the answer of a call that outlived the controller still counts
        val first = controller
        model.setVisible(false)
        model.setSidecar(null)
        first.erases.removeFirst().second(SupportRead.Ok(erasure(SupportErasureState.Erasing)))
        runPosted()
        assertEquals(SupportRecordStep.Answered(erasure(SupportErasureState.Erasing)), step(model))
        events.clear()
        passTime()
        assertEquals(listOf<String>(), events)
        assertEquals(0, waits.size)

        model.setSidecar(FakeSidecar("a"))
        assertEquals(listOf("a#2:open"), events)
        model.setVisible(true)
        assertEquals(1, controller.looks.size)
        // one look at a time
        model.retry()
        assertEquals(1, controller.looks.size)
    }

    @Test
    fun anotherPersonSeesNoCardOfTheFirst() {
        val model = deletedModel()
        model.requestRecordErase("100171")
        model.confirmRecordErase()
        val first = controller
        model.setSidecar(FakeSidecar("b"))
        assertEquals(listOf<SupportRecordCard>(), model.ui.records)
        first.erases.removeFirst().second(SupportRead.Ok(erasure(SupportErasureState.Waiting)))
        runPosted()
        assertEquals(listOf<SupportRecordCard>(), model.ui.records)
        assertEquals(0, waits.size)
    }

    // ---- what the person's agents may do

    @Test
    fun theAgentsSettingsAreReadAndWhatIsSetIsReadBack() {
        val model = openModel()
        model.openAgents()
        assertEquals(SupportSheet.Agents(settings = null), model.ui.sheet)
        // not set before they are read
        model.setAgents(SupportAgentSwitch.Agents, false)
        assertEquals(0, controller.agentSets.size)
        val on = SupportAgentSettings(agents = true, agentLogs = true)
        controller.agentReads.removeFirst()(SupportRead.Ok(on))
        runPosted()
        assertEquals(SupportSheet.Agents(on), model.ui.sheet)

        val off = on.copy(agents = false)
        model.setAgents(SupportAgentSwitch.Agents, false)
        assertTrue((model.ui.sheet as SupportSheet.Agents).saving)
        // the switch moves only on what the sdk holds
        assertEquals(on, (model.ui.sheet as SupportSheet.Agents).settings)
        val (set, answer) = controller.agentSets.removeFirst()
        assertEquals(SupportAgentSwitch.Agents to false, set)
        answer(SidecarAnswer.Done(""))
        runPosted()
        controller.agentReads.removeFirst()(SupportRead.Ok(off))
        runPosted()
        assertEquals(SupportSheet.Agents(off), model.ui.sheet)
    }

    @Test
    fun agentsSettingsThatCouldNotBeSavedStayAsTheyWere() {
        val model = openModel()
        model.openAgents()
        val on = SupportAgentSettings(agents = true, agentLogs = true)
        controller.agentReads.removeFirst()(SupportRead.Ok(on))
        runPosted()
        model.setAgents(SupportAgentSwitch.Agents, false)
        controller.agentSets.removeFirst().second(SidecarAnswer.Refused("error", "no store"))
        runPosted()
        assertEquals(SupportSheet.Agents(on, error = "no store"), model.ui.sheet)
    }

    @Test
    fun automaticReportsMoveOnlyWithWhatTheSdkHolds() {
        val model = openModel()
        model.openAgents()
        // not set before it is read
        model.setAutomatic(true)
        assertEquals(0, controller.automaticSets.size)
        val agents = SupportAgentSettings(agents = true, agentLogs = false)
        controller.agentReads.removeFirst()(SupportRead.Ok(agents))
        runPosted()
        val off = SupportAutomatic(on = false, untilMillis = 0, days = 30, allowed = true)
        controller.automaticReads.removeFirst()(SupportRead.Ok(off))
        runPosted()
        assertEquals(SupportSheet.Agents(agents, off), model.ui.sheet)

        model.setAutomatic(true)
        assertEquals(SupportSheet.Agents(agents, off, saving = true), model.ui.sheet)
        // one act at a time on the sheet
        model.setAutomatic(true)
        model.setAgents(SupportAgentSwitch.Agents, false)
        assertEquals(1, controller.automaticSets.size)
        assertEquals(0, controller.agentSets.size)
        val (set, answer) = controller.automaticSets.removeFirst()
        assertTrue(set)
        answer(SidecarAnswer.Done(""))
        runPosted()
        assertTrue((model.ui.sheet as SupportSheet.Agents).saving)
        val on = off.copy(on = true, untilMillis = 1_800_000_000_000)
        controller.automaticReads.removeFirst()(SupportRead.Ok(on))
        runPosted()
        assertEquals(SupportSheet.Agents(agents, on), model.ui.sheet)

        model.setAutomatic(false)
        controller.automaticSets.removeFirst().second(SidecarAnswer.Refused("error", "no store"))
        runPosted()
        assertEquals(SupportSheet.Agents(agents, on, error = "no store"), model.ui.sheet)
    }

    @Test
    fun aDeviceThatKeepsNoGrantShowsNoSwitchForIt() {
        val model = openModel()
        model.openAgents()
        val agents = SupportAgentSettings(agents = true, agentLogs = false)
        controller.agentReads.removeFirst()(SupportRead.Ok(agents))
        runPosted()
        controller.automaticReads.removeFirst()(SupportRead.Failed("no vault"))
        runPosted()
        assertEquals(SupportSheet.Agents(agents), model.ui.sheet)
        model.setAutomatic(true)
        assertEquals(0, controller.automaticSets.size)
    }
}
