package com.bringyour.network.ui.bot.harnesses

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T2's remote section over fake controllers: posted work runs explicitly, with no time or threads. */
class RemoteHarnessesScreenModelTest {
    @Test
    fun showingReadsTheListAndRetryReadsItAgainKeepingRowsOnAFailure() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.setSource(SidecarHostState.Online, source)
        // nothing is read until T2 shows
        assertTrue(source.requests.isEmpty())
        assertEquals(RemoteHarnessesStatus.Host(SidecarHostState.Online), model.ui.status)

        model.show()
        assertEquals(RemoteHarnessesStatus.Loading, model.ui.status)
        fixture.answer(source, RemoteHarnessesRead.Loaded(listOf(desktop), enclavesListed = false))
        assertEquals(RemoteHarnessesStatus.Loaded, model.ui.status)
        assertEquals(listOf(desktop), model.ui.rows)
        assertFalse(model.ui.enclavesListed)

        model.retry()
        model.retry()
        assertEquals(1, source.requests.size)
        fixture.answer(source, RemoteHarnessesRead.Failed)
        assertEquals(RemoteHarnessesStatus.Failed, model.ui.status)
        assertEquals(listOf(desktop), model.ui.rows)

        model.retry()
        fixture.answer(source, RemoteHarnessesRead.Loaded(listOf(desktop, laptop), enclavesListed = true))
        assertEquals(listOf(desktop, laptop), model.ui.rows)
        assertTrue(model.ui.enclavesListed)

        model.hide()
        assertEquals(RemoteHarnessesStatus.Host(SidecarHostState.Online), model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
        model.show()
        fixture.answer(source, RemoteHarnessesRead.Loaded(emptyList(), enclavesListed = false))
        assertEquals(RemoteHarnessesStatus.Loaded, model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
    }

    @Test
    fun aRefusalClearsWhatTheLastReadShowed() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.setSource(SidecarHostState.Online, source)
        model.show()
        fixture.answer(source, RemoteHarnessesRead.Loaded(listOf(desktop), enclavesListed = true))

        model.retry()
        fixture.answer(source, RemoteHarnessesRead.Refused)
        assertEquals(RemoteHarnessesStatus.Refused, model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
        assertFalse(model.ui.enclavesListed)
    }

    @Test
    fun aNewControllerForgetsTheLastMembersRowsAndDropsItsAnswers() {
        val fixture = Fixture()
        val model = fixture.model
        val former = Source()
        val replacement = Source()
        model.setSource(SidecarHostState.Online, former)
        model.show()
        fixture.answer(former, RemoteHarnessesRead.Loaded(listOf(desktop), enclavesListed = false))
        model.retry()
        val retired = former.requests.single().request

        model.setSource(SidecarHostState.Online, replacement)
        assertFalse(retired.active)
        assertTrue(model.ui.rows.isEmpty())
        assertEquals(RemoteHarnessesStatus.Loading, model.ui.status)
        fixture.answer(former, RemoteHarnessesRead.Loaded(listOf(desktop), enclavesListed = false))
        assertTrue(model.ui.rows.isEmpty())

        fixture.answer(replacement, RemoteHarnessesRead.Loaded(listOf(laptop), enclavesListed = false))
        assertEquals(listOf(laptop), model.ui.rows)
    }

    @Test
    fun anAnswerAfterItsEnrollmentEndedPublishesNothing() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.setSource(SidecarHostState.Online, source)
        model.show()
        fixture.answer(source, RemoteHarnessesRead.Loaded(listOf(desktop), enclavesListed = false))
        model.retry()

        source.enrollmentCurrent = false
        fixture.answer(source, RemoteHarnessesRead.Loaded(listOf(desktop, laptop), enclavesListed = false))
        assertTrue(model.ui.rows.isEmpty())
        assertEquals(RemoteHarnessesStatus.Host(SidecarHostState.NotSignedIn), model.ui.status)
        assertTrue(source.requests.isEmpty())
    }

    @Test
    fun theHostsWordsStandInWhileTheSidecarDoesNotRun() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.show()
        model.setSource(SidecarHostState.Paused, source)
        assertTrue(source.requests.isEmpty())
        assertEquals(RemoteHarnessesStatus.Host(SidecarHostState.Paused), model.ui.status)

        model.setSource(SidecarHostState.Online, source)
        fixture.answer(source, RemoteHarnessesRead.Loaded(listOf(desktop), enclavesListed = false))
        model.retry()
        val pending = source.requests.single().request
        model.setSource(SidecarHostState.Paused, source)
        assertFalse(pending.active)
        assertEquals(RemoteHarnessesStatus.Host(SidecarHostState.Paused), model.ui.status)
        assertTrue(model.ui.rows.isEmpty())

        // no member signed in: no controller, and nothing is read
        model.setSource(SidecarHostState.NotSignedIn, null)
        assertEquals(RemoteHarnessesStatus.Host(SidecarHostState.NotSignedIn), model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
    }

    private class Fixture {
        private val posts = ArrayDeque<() -> Unit>()
        val model = RemoteHarnessesScreenModel(post = { posts.addLast(it) })

        fun answer(source: Source, answer: RemoteHarnessesRead) {
            source.requests.removeFirst().answer(answer)
            while (posts.isNotEmpty()) posts.removeFirst()()
        }
    }

    private class PendingRead(val request: RemoteHarnessesRequest, val answer: (RemoteHarnessesRead) -> Unit)

    private class Source : RemoteHarnessesController {
        val requests = ArrayDeque<PendingRead>()
        var enrollmentCurrent = true

        override val current: Boolean get() = enrollmentCurrent
        override val runnable: Boolean get() = current

        override fun read(request: RemoteHarnessesRequest, answer: (RemoteHarnessesRead) -> Unit) {
            requests.addLast(PendingRead(request, answer))
        }
    }

    private companion object {
        val desktop = RemoteHarnessRow(
            "device:0190d6b2-0d6f-7000-8000-000000000001", "desk", RemoteHarnessKind.DEVICE, RemoteHarnessState.UNKNOWN,
        )
        val laptop = RemoteHarnessRow(
            "device:0190d6b2-0d6f-7000-8000-000000000002", "", RemoteHarnessKind.DEVICE, RemoteHarnessState.UNKNOWN,
        )
    }
}
