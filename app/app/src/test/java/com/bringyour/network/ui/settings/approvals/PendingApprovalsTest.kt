package com.bringyour.network.ui.settings.approvals

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PendingApprovalsTest {
    private val PendingApprovalsModel.detail get() = (page as? ApprovalsPage.Inbox)?.detail
    private val member = "00000000-1111-2222-3333-000000000001"
    private val other = "00000000-1111-2222-3333-000000000002"
    private val admission = PendingApproval("00000000-1111-2222-3333-000000000003", "admission", other, member,
        1u, 2, null, "12345 ".repeat(12).trim(), "", false, 0, "", "", "", listOf("approve", "deny"), null)
    private val fields = ApprovalEventFields("Meeting", "", "", "", false, "", "", emptyList(), emptyList(), "")
    private val event = ApprovalEvent(0, true, "add", "uid", "", "", fields, null, emptyList(), "", "", "", "", emptyList())
    private val batch = ApprovalCalendar("link", "host", "name", "account", "audience", "", emptyList(),
        listOf(event, event.copy(index = 1, uid = "second")))
    private val request = admission.copy(id = "00000000-1111-2222-3333-000000000004", kind = "request", number = null,
        member = null, channel = "device", action = "calendar_write", uses = 1, text = "Signed action", calendar = batch)

    @Test fun changedOrDuplicatePendingIdsDoNotMatchTheShownCard() {
        assertTrue(listOf(admission, request).matches(admission))
        assertFalse(listOf(request).matches(admission))
        assertFalse(listOf(admission, admission.copy(number = null)).matches(admission))
        assertFalse(listOf(request.copy(calendar = batch.copy(flags = listOf("changed")))).matches(request))
        val changedEvent = event.copy(fields = fields.copy(description = "Changed recipient list"))
        assertFalse(listOf(request.copy(calendar = batch.copy(events = listOf(changedEvent)))).matches(request))
    }

    @Test fun selectorUsesCompleteOrderedNativeIndexesAndTheCurrentLink() {
        assertTrue(request.canSelectEvents)
        assertEquals(setOf(0L, 1L), ApprovalReview(request).selected)
        listOf(batch.copy(changed = "link changed"), batch.copy(events = emptyList()),
            batch.copy(events = listOf(event, event)), batch.copy(events = listOf(event.copy(index = 1))),
            batch.copy(events = listOf(event.copy(operation = "change", expected = "v1"))),
            batch.copy(events = listOf(event.copy(operation = "remove"))),
            batch.copy(events = listOf(event.copy(on = false)))).forEach { assertFalse(it.canSelect) }
        assertTrue(batch.copy(events = listOf(event.copy(operation = "change", expected = "v1", before = fields))).canSelect)
        assertFalse(request.copy(channel = "presence").canSelectEvents)
        assertFalse(request.copy(offered = listOf("deny")).canSelectEvents)
    }

    private inner class Source : PendingApprovalsSource {
        var rows: List<PendingApproval>? = listOf(admission, request)
        var readable = true
        var reads = 0
        var live = true
        var epoch = 0
        var currentAtPublication = true
        override fun current() = live
        override fun read(): PendingApprovalSnapshot? {
            reads++
            if (!readable) return null
            val opening = epoch
            return PendingApprovalSnapshot(PendingApprovalInventory(rows, DirectoryCoverage.Unavailable)) {
                opening == epoch && currentAtPublication
            }
        }
    }

    @Test fun calendarSelectionIsOnlyAPreviewAndExitingStopsTheReader() = runTest {
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler))
        val source = Source()
        model.attach(source)
        runCurrent()
        model.open(request)
        model.selectEvent(request, 0)
        assertEquals(setOf(1L), model.detail!!.selected)
        model.selectEvent(request, 1)
        assertTrue(model.detail!!.selected.isEmpty())
        model.clear(ApprovalsPage.Loading)
        model.reload()
        advanceTimeBy(120_000)
        runCurrent()
        assertEquals(1, source.reads)
        assertNull(model.detail)
        assertEquals(ApprovalsPage.Loading, model.page)
    }

    @Test fun unavailableAuthorityIsDistinctFromEmptyAndFromAnUnreadableReview() = runTest {
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler))
        val source = Source()
        model.attach(source)
        runCurrent()
        model.open(admission)
        source.rows = null
        model.reload()
        runCurrent()
        assertNull((model.page as ApprovalsPage.Inbox).inventory.authority)
        assertNull(model.detail)
        source.readable = false
        model.reload()
        runCurrent()
        assertEquals(ApprovalsPage.Unavailable, model.page)
        source.readable = true
        source.rows = emptyList()
        model.reload()
        runCurrent()
        assertEquals(emptyList<PendingApproval>(), (model.page as ApprovalsPage.Inbox).inventory.authority)
        model.clear(ApprovalsPage.Loading)
    }

    @Test fun nativeScopeChangeRetiresAnIdenticalDetailAndLateCard() = runTest {
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler))
        val source = Source()
        model.attach(source)
        runCurrent()
        model.open(admission)
        assertEquals(admission, model.detail!!.item)
        val replacement = admission.copy()
        source.rows = listOf(replacement)
        source.epoch++
        model.reload()
        runCurrent()
        assertNull(model.detail)
        assertTrue(model.changed)
        model.open(admission)
        assertNull(model.detail)
        model.open(replacement)
        assertEquals(replacement, model.detail!!.item)
        source.currentAtPublication = false
        model.reload()
        runCurrent()
        assertEquals(ApprovalsPage.Unavailable, model.page)
        assertNull(model.detail)
        model.clear(ApprovalsPage.Loading)
    }

    @Test fun anOpenDetailRetiresOnTheNextRenderEvenBeforeAnotherPollOrTap() = runTest {
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler))
        val source = Source()
        model.attach(source)
        runCurrent()
        model.open(admission)
        assertEquals(admission, model.detail!!.item)
        source.currentAtPublication = false
        assertEquals(ApprovalsPage.Unavailable, model.page)
        assertNull(model.detail)
        source.currentAtPublication = true
        assertEquals(ApprovalsPage.Unavailable, model.page)
        assertEquals(1, source.reads)
        model.reload()
        runCurrent()
        assertTrue(model.page is ApprovalsPage.Inbox)
        assertNull(model.detail)
        model.clear(ApprovalsPage.Loading)
    }

    @Test fun aRowInvalidatedBetweenPublicationAndOpeningCannotShowItsDetail() = runTest {
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler))
        val source = Source()
        model.attach(source)
        runCurrent()
        source.currentAtPublication = false
        model.open(admission)
        assertNull(model.detail)
        assertEquals(ApprovalsPage.Unavailable, model.page)
        runCurrent()
        assertEquals(2, source.reads)
        model.clear(ApprovalsPage.Loading)
    }

    @Test fun foregroundRefreshCoalescesAndRetirementStopsPolling() = runTest {
        val settings = PendingApprovalSettings(refreshMillis = 100)
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler), settings)
        val source = Source()
        model.attach(source)
        runCurrent()
        repeat(3) { model.reload() }
        runCurrent()
        assertEquals(2, source.reads)
        advanceTimeBy(100)
        runCurrent()
        assertEquals(3, source.reads)
        model.open(admission)
        source.live = false
        assertEquals(ApprovalsPage.Unavailable, model.page)
        model.reload()
        runCurrent()
        assertNull(model.detail)
        val readsAfterRetirement = source.reads
        advanceTimeBy(300)
        runCurrent()
        assertEquals(readsAfterRetirement, source.reads)
        model.clear(ApprovalsPage.Loading)
    }
}
