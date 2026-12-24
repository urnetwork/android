package com.bringyour.network.ui.burner.tools

import com.bringyour.network.sidecar.SidecarCommittedEnrollment
import com.bringyour.network.sidecar.SidecarHostEvent
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarRunningEnrollment
import com.bringyour.network.sidecar.sidecarRunningEnrollmentAfter
import com.bringyour.network.sidecar.verifiedSidecarMemberGeneration
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
    fun thePageKeepsWhatItReadAndOffersRetryWhereThatHelps() {
        val rows = listOf(link)
        fun read(status: CalendarLinksStatus, rows: List<CalendarLinkRow> = emptyList()) = calendarLinksRead(CalendarLinksUi(status, rows))
        assertEquals(KitShown(KitBody.Skeleton), read(CalendarLinksStatus.Loading).shown)
        assertEquals(KitShown(KitBody.Content), read(CalendarLinksStatus.Loading, rows).shown)
        assertEquals(KitShown(KitBody.Content), read(CalendarLinksStatus.Loaded, rows).shown)
        assertEquals(KitShown(KitBody.Empty), read(CalendarLinksStatus.Loaded).shown)
        assertEquals(KitShown(KitBody.NotAllowed), read(CalendarLinksStatus.Refused).shown)
        assertEquals(KitShown(KitBody.Failed, retry = true), read(CalendarLinksStatus.Failed).shown)
        assertEquals(KitShown(KitBody.Content, KitStale.RefreshFailed, retry = true), read(CalendarLinksStatus.Failed, rows).shown)
        // the host on its way, and one that says why not
        assertEquals(KitShown(KitBody.Skeleton), read(CalendarLinksStatus.Host(SidecarHostState.Starting)).shown)
        assertEquals(KitShown(KitBody.Unavailable), read(CalendarLinksStatus.Host(SidecarHostState.Unavailable("offline", "http request attempts exhausted"))).shown)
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
        val retiredRequest = former.requests.single().request

        model.setSource(SidecarHostState.Online, replacement)
        assertFalse(retiredRequest.active)
        assertNotEquals(formerScroll, model.ui.scrollVersion)
        assertTrue(model.ui.rows.isEmpty())
        former.accountSignInNotice = true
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

        source.signInCurrent = false
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        assertEquals(CalendarLinksStatus.Host(SidecarHostState.NotSignedIn), model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
        model.retry()
        assertTrue(source.requests.isEmpty())
    }

    @Test
    fun aQueuedReplyCannotPublishAfterNativeAccountSignInBecomesRequired() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.setSource(SidecarHostState.Online, source)
        model.show()
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        model.retry()
        source.requests.removeFirst().answer(CalendarLinksRead.Loaded(listOf(link.copy(label = "late"))))

        source.accountSignInNotice = true
        assertTrue(source.signInCurrent)
        assertEquals(CalendarLinksStatus.Loading, model.ui.status)
        fixture.posted()
        assertEquals(CalendarLinksStatus.Host(SidecarHostState.NotSignedIn), model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
    }

    @Test
    fun backgroundAndRevocationInvalidateReadsWhileReturnRefreshesTheSameSource() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.setSource(SidecarHostState.Online, source)
        model.show()
        val dismissed = source.requests.single().request

        model.hide()
        assertFalse(dismissed.active)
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

    @Test
    fun oneHandleWaitsForTheNewParentsRunningGenerationAndDropsTheFormerRead() {
        val fixture = Fixture()
        val model = fixture.model
        val online = SidecarHostState.CORE_STATE_ONLINE
        val offline = SidecarHostState.CORE_STATE_OFFLINE
        val opened = SidecarCommittedEnrollment(1, true, "former-parent", 1)
        var committed = opened
        var running: SidecarRunningEnrollment? = null

        fun verified(parent: String): Long? =
            verifiedSidecarMemberGeneration(parent, opened, committed, running, online)

        assertEquals(1L, verified("former-parent"))
        val former = Source()
        model.setSource(SidecarHostState.Online, former)
        model.show()

        assertNull(verified("current-parent"))
        model.setSource(SidecarHostState.Online, null)
        committed = SidecarCommittedEnrollment(1, true, "current-parent", 2)
        assertNull(verified("current-parent"))
        running = sidecarRunningEnrollmentAfter(running, stateEvent(1, online))
        assertNull(verified("current-parent"))
        assertTrue(model.ui.rows.isEmpty())

        running = sidecarRunningEnrollmentAfter(running, stateEvent(2, offline))
        assertEquals(2L, verified("current-parent"))
        running = sidecarRunningEnrollmentAfter(running, stateEvent(1, online))
        assertEquals(2L, verified("current-parent"))
        assertNull(verified("former-parent"))
        val current = Source()
        model.setSource(SidecarHostState.Online, current)

        fixture.answer(former, CalendarLinksRead.Loaded(listOf(link)))
        assertEquals(CalendarLinksStatus.Loading, model.ui.status)
        assertTrue(model.ui.rows.isEmpty())
        val currentLink = link.copy(label = "current")
        fixture.answer(current, CalendarLinksRead.Loaded(listOf(currentLink)))
        assertEquals(listOf(currentLink), model.ui.rows)

        running = sidecarRunningEnrollmentAfter(running, stateEvent(2, SidecarHostState.CORE_STATE_REVOKED))
        assertNull(verified("current-parent"))
    }

    @Test
    fun readDeliveryChecksTheLiveHostBeforeItsPublishedStateChangeArrives() {
        val fixture = Fixture()
        val model = fixture.model
        val source = Source()
        model.setSource(SidecarHostState.Online, source)
        model.show()
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        model.retry()

        source.hostRunning = false
        fixture.answer(source, CalendarLinksRead.Loaded(listOf(link)))
        assertTrue(model.ui.rows.isEmpty())
        model.setSource(SidecarHostState.Paused, source)
        assertEquals(CalendarLinksStatus.Host(SidecarHostState.Paused), model.ui.status)
    }

    @Test
    fun anotherPersonWhoSignsInWhileThePageIsPausedSeesNoRowOfTheLast() {
        // the page hears of it while it is away, or only once the next person's Sidecar runs
        for (heard in listOf(true, false)) {
            val fixture = Fixture()
            val model = fixture.model
            val ana = Source()
            model.setSource(SidecarHostState.Online, ana)
            model.show()
            fixture.answer(ana, CalendarLinksRead.Loaded(listOf(link)))
            assertEquals(listOf(link), model.ui.rows)
            model.setSource(SidecarHostState.Paused, ana)
            assertTrue(model.ui.rows.isEmpty())

            ana.signInCurrent = false
            if (heard) {
                model.setSource(SidecarHostState.Paused, null)
                model.setSource(SidecarHostState.Starting, null)
                assertTrue(model.ui.rows.isEmpty())
            }
            val ben = Source()
            model.setSource(SidecarHostState.Online, ben)
            assertEquals(CalendarLinksStatus.Loading, model.ui.status)
            assertTrue(model.ui.rows.isEmpty())
            // a read that fails keeps the rows it had, and there are none
            fixture.answer(ben, CalendarLinksRead.Failed)
            assertEquals(CalendarLinksStatus.Failed, model.ui.status)
            assertTrue(model.ui.rows.isEmpty())
        }
    }

    private fun stateEvent(generation: Long, state: String): SidecarHostEvent = SidecarHostEvent(
        SidecarHostEvent.KIND_STATE, mapOf(SidecarHostEvent.FIELD_STATE to state), generation,
    )

    private class Fixture {
        private val posts = ArrayDeque<() -> Unit>()
        val model = CalendarLinksScreenModel(post = { posts.addLast(it) })

        fun answer(source: Source, answer: CalendarLinksRead) {
            source.requests.removeFirst().answer(answer)
            posted()
        }

        fun posted() {
            while (posts.isNotEmpty()) posts.removeFirst()()
        }
    }

    private class PendingRead(val request: CalendarLinksRequest, val answer: (CalendarLinksRead) -> Unit)

    private class Source : CalendarLinksController {
        val requests = ArrayDeque<PendingRead>()
        var hostRunning = true
        var signInCurrent = true
        var accountSignInNotice = false

        override val current: Boolean get() = signInCurrent && !accountSignInNotice
        override val runnable: Boolean get() = current && hostRunning

        override fun read(request: CalendarLinksRequest, answer: (CalendarLinksRead) -> Unit) {
            requests.addLast(PendingRead(request, answer))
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
