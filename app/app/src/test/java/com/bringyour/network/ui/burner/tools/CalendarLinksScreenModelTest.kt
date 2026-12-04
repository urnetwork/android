package com.bringyour.network.ui.burner.tools

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarLinksScreenModelTest {
    @Test
    fun entryAndRetryReadTheCurrentListAndKeepKnownRowsOnARecoverableFailure() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.setSource(SidecarHostState.Online, source)
        assertTrue(source.requests.isEmpty())

        model.show()
        assertEquals(CalendarLinksStatus.Loading, model.ui.status)
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        assertEquals(CalendarLinksStatus.Loaded, model.ui.status)
        assertEquals(listOf(link), model.ui.rows)

        model.retry()
        model.retry()
        assertEquals(1, source.requests.size)
        assertEquals(CalendarLinksStatus.Loading, model.ui.status)
        assertEquals(listOf(link), model.ui.rows)
        fixture.answer(source, CalendarLinksRead.Failed)
        assertEquals(CalendarLinksStatus.Failed, model.ui.status)
        assertEquals(listOf(link), model.ui.rows)

        model.retry()
        fixture.answer(source, CalendarLinksRead.Refused)
        assertEquals(CalendarLinksStatus.Refused, model.ui.status)
        assertTrue(model.ui.rows.isEmpty())

        model.hide()
        model.show()
        fixture.answer(source, CalendarLinksRead.Loaded(emptyList()))
        assertEquals(CalendarLinksStatus.Loaded, model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
    }

    @Test
    fun aNewSourceClearsRowsAndOnlyItsOwnAnswerCanCompleteItsRequest() {
        val fixture = Fixture()
        val model = fixture.model
        val former = Source()
        val replacement = Source()
        model.setSource(SidecarHostState.Online, former)
        model.show()
        fixture.answer(former, CalendarLinksRead.Loaded(listOf(link)))
        val formerScroll = model.ui.scrollVersion
        model.retry()

        model.setSource(SidecarHostState.Online, replacement)
        assertNotEquals(formerScroll, model.ui.scrollVersion)
        assertTrue(model.ui.rows.isEmpty())
        fixture.answer(former, CalendarLinksRead.Loaded(listOf(link)))
        assertEquals(CalendarLinksStatus.Loading, model.ui.status)
        assertTrue(model.ui.rows.isEmpty())

        val currentLink = link.copy(label = "current")
        fixture.answer(replacement, CalendarLinksRead.Loaded(listOf(currentLink)))
        assertEquals(listOf(currentLink), model.ui.rows)
    }

    @Test
    fun aReplyCannotPublishAfterItsSignInEndsBeforeTheHostNotification() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.setSource(SidecarHostState.Online, source)
        model.show()
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        model.retry()

        source.current = false
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        assertEquals(CalendarLinksStatus.Host(SidecarHostState.NotSignedIn), model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
        model.retry()
        assertTrue(source.requests.isEmpty())
    }

    @Test
    fun backgroundAndRevocationInvalidateReadsWhileReturnRefreshesTheSameSource() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.setSource(SidecarHostState.Online, source)
        model.show()

        model.hide()
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        assertTrue(model.ui.rows.isEmpty())
        model.show()
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        val scrollVersion = model.ui.scrollVersion

        val offline = SidecarHostState.Offline("")
        model.setSource(offline, source)
        assertEquals(CalendarLinksStatus.Loading, model.ui.status)
        assertEquals(scrollVersion, model.ui.scrollVersion)
        assertEquals(listOf(link), model.ui.rows)
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))

        model.retry()
        model.setSource(SidecarHostState.Revoked, source)
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        assertEquals(CalendarLinksStatus.Host(SidecarHostState.Revoked), model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
        assertNotEquals(scrollVersion, model.ui.scrollVersion)
    }

    private class Fixture {
        private val posts = ArrayDeque<() -> Unit>()
        val model = CalendarLinksScreenModel(post = { posts.addLast(it) })

        fun answer(source: Source, answer: CalendarLinksRead) {
            source.requests.removeFirst()(answer)
            while (posts.isNotEmpty()) posts.removeFirst()()
        }
    }

    private class Source(override var current: Boolean = true) : CalendarLinksController {
        val requests = ArrayDeque<(CalendarLinksRead) -> Unit>()

        override fun read(answer: (CalendarLinksRead) -> Unit) {
            requests.addLast(answer)
        }
    }

    private companion object {
        val link = CalendarLinkRow(
            repoId = "10000000-0000-4000-8000-000000000009",
            label = "holidays",
            calendar = null,
            host = "ics.calendar.example",
            writable = false,
            isDefault = false,
        )
    }
}
