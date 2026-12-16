package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T13's state machine over a fake Programs(): every read is recorded and
 * answered by the test, every answer and every live update reaches the model
 * through the posted queue, as the main thread would run it, and the clock
 * is the test's. Nothing here loads the sdk. The ids are made up.
 */
class ProgramsScreenModelTest {

    private class FakePrograms(val listener: ProgramsListener) : ProgramsController {
        val calls = mutableListOf<String>()
        private val pending = ArrayDeque<(BotRead<ProgramsList>) -> Unit>()
        var listening = false
        var closed = false

        val waiting: Int get() = pending.size

        fun answer(read: BotRead<ProgramsList>) = pending.removeFirst()(read)

        override fun list(answer: (BotRead<ProgramsList>) -> Unit) {
            calls += "list"
            pending.addLast(answer)
        }

        override fun listen(on: Boolean) {
            if (on != listening) calls += "listen:$on"
            listening = on
        }

        override fun close() {
            closed = true
            calls += "close"
        }
    }

    private val migration = "00000000-0000-4000-8000-000000000101"
    private val weekly = "00000000-0000-4000-8000-000000000102"
    private val run = "00000000-0000-4000-8000-000000000401"
    private val now = 1_800_000_000_000L

    private val posted = ArrayDeque<() -> Unit>()
    private val model = ProgramsScreenModel(post = { posted += it }, clock = { now })
    private val opened = mutableListOf<FakePrograms>()
    private val fake: FakePrograms get() = opened.last()

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private fun bind(key: Any = "s1", host: SidecarHostState = SidecarHostState.Online) {
        model.setTarget(host, key) { listener -> FakePrograms(listener).also { opened += it } }
    }

    private fun row(id: String, name: String) = ProgramRow(
        programId = id, name = name, favorite = false, agentsRunning = 1, agentsTotal = 2, places = listOf(),
        spendTodayNanoUsd = null, nextRunMillis = null, schedulePaused = false,
    )

    private fun status(id: String, busy: String = "working", needsYou: Int = 0) = ProgramStatusReport(
        programId = id, version = 1, run = run, runStated = true, runsRunning = 1, busy = busy, lastActiveMillis = now,
        needsYou = needsYou, progress = null,
    )

    private fun list(statuses: Map<String, ProgramStatusRead> = mapOf(), partial: Boolean = false) = ProgramsList(
        sections = listOf(
            ProgramsListSection(ProgramsSection.RUNNING, listOf(row(migration, "Repo migration"))),
            ProgramsListSection(ProgramsSection.FAVORITES, listOf(row(weekly, "Weekly report"))),
        ),
        partial = partial,
        statuses = statuses,
    )

    private fun shownStatus(id: String): ProgramRowStatusInput? =
        (model.ui.list as? ProgramsPart.Ready)?.sections?.flatMap { it.rows }?.firstOrNull { it.row.programId == id }?.status

    @Test
    fun nothingIsReadUntilThePageShowsThenTheListAndItsStatusesAre() {
        bind()
        assertEquals(listOf<String>(), fake.calls)
        assertEquals(ProgramsPart.Loading, model.ui.list)
        model.show()
        assertEquals(listOf("list", "listen:true"), fake.calls)
        fake.answer(BotRead.Ok(list(mapOf(migration to ProgramStatusRead.Known(status(migration)), weekly to ProgramStatusRead.Unavailable))))
        drain()
        val ready = model.ui.list as ProgramsPart.Ready
        assertEquals(listOf(ProgramsSection.RUNNING, ProgramsSection.FAVORITES), ready.sections.map { it.section })
        assertEquals(ProgramRunActivity.Working, (shownStatus(migration) as ProgramRowStatusInput.Active).activity)
        assertEquals(ProgramRowStatusInput.Unavailable, shownStatus(weekly))
        model.hide()
        assertFalse(fake.listening)
    }

    @Test
    fun aRowWithNoStatusReadYetIsLoadingAndALiveStatusFillsIt() {
        bind()
        model.show()
        fake.answer(BotRead.Ok(list()))
        drain()
        assertEquals(ProgramRowStatusInput.Loading, shownStatus(migration))
        fake.listener.onStatus(status(migration, busy = "waiting", needsYou = 1))
        drain()
        val active = shownStatus(migration) as ProgramRowStatusInput.Active
        assertEquals(ProgramRunActivity.Waiting, active.activity)
        assertEquals(1, active.needsYou)
    }

    @Test
    fun aListReadNeverReplacesAStatusHeardAfterItWasAsked() {
        bind()
        model.show()
        fake.answer(BotRead.Ok(list()))
        drain()
        model.retry()
        assertEquals(1, fake.waiting)
        // heard live while the second read is out: the read's older status of it must not win
        fake.listener.onStatus(status(migration, busy = "idle"))
        drain()
        fake.answer(BotRead.Ok(list(mapOf(migration to ProgramStatusRead.Known(status(migration, busy = "working")), weekly to ProgramStatusRead.Known(status(weekly))))))
        drain()
        assertEquals(ProgramRunActivity.Idle(activeSecondsAgo = 0), (shownStatus(migration) as ProgramRowStatusInput.Active).activity)
        assertEquals(ProgramRunActivity.Working, (shownStatus(weekly) as ProgramRowStatusInput.Active).activity)
    }

    @Test
    fun theListenersListKeepsEachRowsStatus() {
        bind()
        model.show()
        fake.answer(BotRead.Ok(list(mapOf(migration to ProgramStatusRead.Known(status(migration))))))
        drain()
        val changed = ProgramsList(
            sections = listOf(ProgramsListSection(ProgramsSection.RECENT, listOf(row(migration, "Repo migration, renamed")))),
            partial = true,
            statuses = mapOf(),
        )
        fake.listener.onList(changed)
        drain()
        val ready = model.ui.list as ProgramsPart.Ready
        assertTrue(ready.partial)
        assertEquals("Repo migration, renamed", ready.sections.single().rows.single().row.name)
        assertEquals(ProgramRunActivity.Working, (shownStatus(migration) as ProgramRowStatusInput.Active).activity)
    }

    @Test
    fun aFailedFirstReadIsFailedAndRetryReadsAgain() {
        bind()
        model.show()
        fake.answer(BotRead.Failed(""))
        drain()
        assertEquals(ProgramsPart.Failed, model.ui.list)
        model.retry()
        assertEquals(ProgramsPart.Loading, model.ui.list)
        fake.answer(BotRead.Ok(list()))
        drain()
        assertTrue(model.ui.list is ProgramsPart.Ready)
        // a later failure keeps the list already shown
        model.retry()
        fake.answer(BotRead.Failed(""))
        drain()
        assertTrue(model.ui.list is ProgramsPart.Ready)
    }

    @Test
    fun liveUpdatesThatCouldNotStartMakeEveryStatusUnavailableUntilRetry() {
        bind()
        model.show()
        fake.answer(BotRead.Ok(list(mapOf(migration to ProgramStatusRead.Known(status(migration))))))
        fake.listener.onLiveFailed()
        drain()
        assertEquals(ProgramRowStatusInput.Unavailable, shownStatus(migration))
        assertEquals(ProgramRowStatusInput.Unavailable, shownStatus(weekly))
        assertFalse(fake.listening)
        model.retry()
        assertTrue(fake.listening)
        assertEquals(ProgramRunActivity.Working, (shownStatus(migration) as ProgramRowStatusInput.Active).activity)
    }

    @Test
    fun anotherBindingForgetsEveryProgramAndStatusAtOnceAndDropsTheOldAnswers() {
        bind("s1")
        model.show()
        val first = fake
        first.answer(BotRead.Ok(list(mapOf(migration to ProgramStatusRead.Known(status(migration))))))
        drain()
        model.retry()
        bind("s2")
        assertTrue(first.closed)
        assertEquals(ProgramsPart.Loading, model.ui.list)
        assertNull(shownStatus(migration))
        // the old binding's read and live updates are dropped
        first.answer(BotRead.Ok(list(mapOf(weekly to ProgramStatusRead.Known(status(weekly))))))
        first.listener.onStatus(status(migration))
        first.listener.onList(list())
        drain()
        assertEquals(ProgramsPart.Loading, model.ui.list)
        // the new one reads for itself
        assertEquals(listOf("list", "listen:true"), fake.calls)
        fake.answer(BotRead.Ok(list()))
        drain()
        assertEquals(ProgramRowStatusInput.Loading, shownStatus(migration))
    }

    @Test
    fun aHostThatStopsShowsItsWordsAndForgetsTheList() {
        bind()
        model.show()
        fake.answer(BotRead.Ok(list(mapOf(migration to ProgramStatusRead.Known(status(migration))))))
        drain()
        bind(host = SidecarHostState.Locked)
        assertEquals(SidecarHostState.Locked, model.ui.host)
        assertEquals(ProgramsPart.Loading, model.ui.list)
        assertFalse(fake.listening)
        // a status heard while it stopped is dropped
        fake.listener.onStatus(status(migration))
        drain()
        bind(host = SidecarHostState.Online)
        assertNull(model.ui.host)
        assertEquals(listOf("list", "listen:true", "listen:false", "list", "listen:true"), fake.calls)
        fake.answer(BotRead.Ok(list()))
        drain()
        assertEquals(ProgramRowStatusInput.Loading, shownStatus(migration))
    }

    @Test
    fun noSignInReadsNothing() {
        model.setTarget(SidecarHostState.NotSignedIn, null, null)
        model.show()
        assertEquals(SidecarHostState.NotSignedIn, model.ui.host)
        assertTrue(opened.isEmpty())
    }
}
