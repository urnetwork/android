package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the person changes of their messages, over a fake controller: each
 * change asked once and in order, the notice and its undo, what a refusal
 * says, and what a background and a sign-out leave.
 *
 * Every answer is held until the test gives it, and what the model posts runs
 * only when the test runs it.
 */
class BurnerChangesModelTest {

    private val posted = ArrayDeque<() -> Unit>()
    private val controllers = mutableListOf<FakeController>()
    private val told = mutableListOf<String>()

    private class FakeController(override val owner: String) : BurnerChangesController {
        val flags = ArrayDeque<Triple<String, BurnerFlags, (SidecarAnswer) -> Unit>>()
        var closed = false

        override fun flag(id: String, flags: BurnerFlags, answer: (SidecarAnswer) -> Unit) {
            this.flags.addLast(Triple(id, flags, answer))
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeSidecar(val owner: String)

    private val watcher = object : BurnerChangesWatcher {
        override fun onUnderway() {
            told.add("underway")
        }

        override fun onEnded(change: BurnerChange, happened: Boolean) {
            told.add("${change.kind} $happened")
        }
    }

    private fun model() = BurnerChangesModel<FakeSidecar>(
        openController = { sidecar -> FakeController(sidecar.owner).also { controllers.add(it) } },
        post = { posted.addLast(it) },
        schedule = { _, _ -> BurnerTimer {} },
        settings = BurnerSessionSettings.default(),
    ).also { it.watch(watcher) }

    private fun openModel(owner: String = "a") = model().also {
        it.setHost(SidecarHostState.Online)
        it.setSidecar(FakeSidecar(owner))
        told.clear()
    }

    private val controller: FakeController get() = controllers.last()

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    private fun answer(answer: SidecarAnswer = SidecarAnswer.Done("""{"ok":true}"""), from: FakeController = controller) {
        from.flags.removeFirst().third(answer)
        runPosted()
    }

    private fun mail(id: String, archived: Boolean = false, verdict: BurnerVerdict = BurnerVerdict.NONE) = BurnerMail(
        id = id, address = "sam@net.example", burnerLabel = "", timeMillis = 0, from = "", subject = "", snippet = "",
        attachmentCount = 0, seen = false, flagged = false, trash = false, archived = archived, sent = false, spam = false,
        spamReason = null, spamScore = 0, verdict = verdict, label = BurnerLabel.NONE, code = "",
    )

    @Test
    fun aChangeIsAskedOnceAndSaysWhatItDidWithAnUndo() {
        val model = openModel()
        model.make(BurnerChangeKind.ARCHIVE, mail("1"))
        assertEquals(listOf("1"), model.ui.underway.map { it.id })
        assertNull(model.ui.notice)
        assertEquals("1" to BurnerFlags(archive = true), controller.flags.single().let { it.first to it.second })
        // the same change again is the one on its way
        model.make(BurnerChangeKind.ARCHIVE, mail("1"))
        assertEquals(1, controller.flags.size)
        answer()
        assertEquals(listOf("underway", "ARCHIVE true"), told)
        assertEquals(listOf<BurnerChange>(), model.ui.underway)
        val notice = model.ui.notice as BurnerNotice.Done
        assertEquals(BurnerChangeKind.ARCHIVE, notice.kind)
        assertEquals(BurnerFlags(archive = false), notice.undo)

        model.undo()
        assertNull(model.ui.notice)
        assertEquals("1" to BurnerFlags(archive = false), controller.flags.single().let { it.first to it.second })
        answer()
        // an undo has nothing to say, and no undo of its own
        assertNull(model.ui.notice)
        model.undo()
        assertEquals(0, controller.flags.size)
    }

    @Test
    fun changesAreAskedInTheOrderThePersonMadeThem() {
        val model = openModel()
        model.make(BurnerChangeKind.SEEN, mail("1"))
        model.make(BurnerChangeKind.FLAG, mail("1"))
        model.make(BurnerChangeKind.TRASH, mail("2"))
        assertEquals(listOf("1", "1", "2"), controller.flags.map { it.first })
        assertEquals(
            listOf(BurnerFlags(seen = true), BurnerFlags(flagged = true), BurnerFlags(trash = true)),
            controller.flags.map { it.second },
        )
        assertEquals(listOf(BurnerChangeKind.SEEN, BurnerChangeKind.FLAG, BurnerChangeKind.TRASH), model.ui.underway.map { it.kind })
    }

    @Test
    fun onlyAMoveHasANotice() {
        val model = openModel()
        for (kind in BurnerChangeKind.entries) {
            model.make(kind, mail("1"))
            answer()
            assertEquals("$kind", kind.moves, model.ui.notice != null)
            model.ui.notice?.let { model.dismiss(it) }
        }
    }

    @Test
    fun aVerdictIsTakenBackToWhatItWas() {
        val model = openModel()
        model.make(BurnerChangeKind.NOT_SPAM, mail("1", verdict = BurnerVerdict.SPAM))
        answer()
        model.undo()
        assertEquals(BurnerFlags(verdict = BurnerVerdict.SPAM), controller.flags.single().second)
    }

    @Test
    fun aVerdictTheFilterCouldNotLearnSaysSo() {
        val model = openModel()
        model.make(BurnerChangeKind.NOT_SPAM, mail("1"))
        answer(SidecarAnswer.Done("""{"ok":true,"teach_failed":1}"""))
        assertTrue((model.ui.notice as BurnerNotice.Done).notLearned)
        model.make(BurnerChangeKind.NOT_SPAM, mail("2"))
        answer(SidecarAnswer.Done("""{"ok":true,"taught":1}"""))
        assertEquals(false, (model.ui.notice as BurnerNotice.Done).notLearned)
    }

    @Test
    fun aRefusalSaysWhyAndNothingChanged() {
        val model = openModel()
        model.make(BurnerChangeKind.TRASH, mail("1"))
        answer(SidecarAnswer.Refused("MAIL_INVALID", "mail view: no such entry"))
        assertEquals("mail view: no such entry", (model.ui.notice as BurnerNotice.Failed).message)
        assertEquals(false, (model.ui.notice as BurnerNotice.Failed).undoes)
        assertEquals("TRASH false", told.last())

        // an undo that did not work says that instead
        model.make(BurnerChangeKind.ARCHIVE, mail("1"))
        answer()
        model.undo()
        answer(SidecarAnswer.Refused("MAIL_REFUSED", "synthetic"))
        assertTrue((model.ui.notice as BurnerNotice.Failed).undoes)

        // an answer the app cannot read is never taken for done
        model.make(BurnerChangeKind.ARCHIVE, mail("2"))
        answer(SidecarAnswer.Refused(SidecarAnswers.CODE_MALFORMED_ANSWER, ""))
        assertTrue(model.ui.notice is BurnerNotice.Failed)
    }

    @Test
    fun aChangeThatWaitsForAnotherDeviceHasNotHappened() {
        val model = openModel()
        model.make(BurnerChangeKind.TRASH, mail("1"))
        answer(SidecarAnswer.ApprovalPending("01"))
        assertTrue(model.ui.notice is BurnerNotice.Waiting)
        assertEquals("TRASH false", told.last())
    }

    @Test
    fun markingAMessageReadSaysNothingEvenWhereItFails() {
        val model = openModel()
        model.make(BurnerChangeKind.SEEN, mail("1"))
        answer(SidecarAnswer.Refused("MAIL_REFUSED", "synthetic"))
        assertNull(model.ui.notice)
        // and it takes no notice away
        model.make(BurnerChangeKind.ARCHIVE, mail("2"))
        answer()
        val notice = model.ui.notice
        model.make(BurnerChangeKind.SEEN, mail("3"))
        answer(SidecarAnswer.Refused("MAIL_REFUSED", "synthetic"))
        assertEquals(notice, model.ui.notice)
    }

    @Test
    fun withNoSidecarOpenAChangeIsRefusedAtOnce() {
        val model = model()
        model.make(BurnerChangeKind.ARCHIVE, mail("1"))
        assertEquals(listOf<BurnerChange>(), model.ui.underway)
        assertTrue(model.ui.notice is BurnerNotice.Failed)
        assertEquals(listOf("underway", "ARCHIVE false"), told)
    }

    @Test
    fun aNoticeIsDismissedAloneAndNeverTheOneAfterIt() {
        val model = openModel()
        model.make(BurnerChangeKind.ARCHIVE, mail("1"))
        answer()
        val first = model.ui.notice!!
        model.make(BurnerChangeKind.TRASH, mail("2"))
        answer()
        model.dismiss(first)
        assertEquals(BurnerChangeKind.TRASH, (model.ui.notice as BurnerNotice.Done).kind)
        model.dismiss(model.ui.notice!!)
        assertNull(model.ui.notice)
    }

    @Test
    fun aChangeUnderWayThroughABackgroundStillSaysWhatBecameOfIt() {
        val model = openModel()
        model.make(BurnerChangeKind.ARCHIVE, mail("1"))
        val first = controller
        model.setHost(SidecarHostState.Paused)
        model.setSidecar(null)
        assertTrue(first.closed)
        assertEquals(listOf("1"), model.ui.underway.map { it.id })
        answer(from = first)
        assertEquals(BurnerChangeKind.ARCHIVE, (model.ui.notice as BurnerNotice.Done).kind)
        // and the same person's next Sidecar takes the undo
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar("a"))
        model.undo()
        assertEquals(BurnerFlags(archive = false), controller.flags.single().second)
    }

    @Test
    fun aSignOutOrAnotherPersonDropsEverything() {
        for (leave in listOf<(BurnerChangesModel<FakeSidecar>) -> Unit>(
            { it.setHost(SidecarHostState.NotSignedIn) },
            { it.setHost(SidecarHostState.Revoked) },
            { it.setSidecar(FakeSidecar("b")) },
            { it.setSidecar(FakeSidecar("")) },
        )) {
            val model = openModel()
            model.make(BurnerChangeKind.ARCHIVE, mail("1"))
            answer()
            model.make(BurnerChangeKind.TRASH, mail("2"))
            val first = controller
            leave(model)
            assertEquals(BurnerChangesUi(), model.ui)
            told.clear()
            // what was on its way says nothing to the next person
            answer(from = first)
            assertEquals(BurnerChangesUi(), model.ui)
            assertEquals(listOf<String>(), told)
            model.undo()
            assertEquals(0, controller.flags.size)
        }
    }

    @Test
    fun aSidecarWithNoIdCouldBeAnyonesSoItsAnswersAfterASignOutSayNothing() {
        val model = openModel(owner = "")
        model.make(BurnerChangeKind.ARCHIVE, mail("1"))
        val first = controller
        model.setHost(SidecarHostState.NotSignedIn)
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar(""))
        told.clear()
        answer(from = first)
        assertEquals(BurnerChangesUi(), model.ui)
        assertEquals(listOf<String>(), told)
    }

    @Test
    fun aScreenThatIsGoneIsToldNothing() {
        val model = openModel()
        model.unwatch(watcher)
        model.make(BurnerChangeKind.ARCHIVE, mail("1"))
        answer()
        assertEquals(listOf<String>(), told)
    }
}
