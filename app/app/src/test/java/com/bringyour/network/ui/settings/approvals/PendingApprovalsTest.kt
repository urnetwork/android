package com.bringyour.network.ui.settings.approvals

import com.bringyour.network.sidecar.SidecarAnswer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PendingApprovalsTest {
    private val member = "00000000-1111-2222-3333-000000000001"
    private val other = "00000000-1111-2222-3333-000000000002"
    private val admission = PendingApproval("00000000-1111-2222-3333-000000000003", "admission", other, member,
        1, 2, null, "12345 ".repeat(12).trim(), "", false, 0, "", "", "", listOf("approve", "deny"), null)
    private val fields = ApprovalEventFields("Meeting", "", "", "", false, "", "", emptyList(), emptyList(), "")
    private val event = ApprovalEvent(0, true, "add", "uid", "", "", fields, null, emptyList(), "", "", "", "", emptyList())
    private val batch = ApprovalCalendar("link", "host", "name", "account", "audience", "", emptyList(),
        listOf(event, event.copy(index = 1, uid = "second")))
    private val request = admission.copy(id = "00000000-1111-2222-3333-000000000004", kind = "request", number = null,
        member = null, channel = "device", action = "calendar_write", uses = 1, text = "Signed action", calendar = batch)

    @Test fun nativePositiveAdmissionWitnessMustIdentifyOneExpectedMember() {
        assertTrue(listOf(admission, request).hasMemberWitness(member))
        assertTrue(listOf(admission.copy(kind = "admission_alarm")).hasMemberWitness(member))
        assertFalse(listOf(request).hasMemberWitness(member))
        assertFalse(listOf(admission.copy(member = other)).hasMemberWitness(member))
        assertFalse(listOf(admission, admission.copy(member = other)).hasMemberWitness(member))
        assertFalse(listOf(admission.copy(offered = listOf("deny"))).hasMemberWitness(member))
        assertFalse(listOf(admission.copy(device = null)).hasMemberWitness(member))
    }

    @Test fun onlyAMemberBoundComparedAdmissionCanBeConfirmed() {
        val compared = ApprovalReview(admission, compared = true)
        assertTrue(compared.canAdmit(member))
        assertFalse(compared.canAdmit(other))
        assertFalse(compared.copy(compared = false).canAdmit(member))
        listOf(admission.copy(kind = "admission_alarm"), request, admission.copy(number = null),
            admission.copy(refusal = "refused"), admission.copy(offered = listOf("deny"))).forEach {
            assertFalse(ApprovalReview(it, compared = true).canAdmit(member))
        }
    }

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
        override val member = this@PendingApprovalsTest.member
        var rows: List<PendingApproval>? = listOf(admission, request)
        var changed: (() -> Unit)? = null
        var closed = 0
        var calls = 0
        var live = true
        var finish: CompletableDeferred<Unit>? = null
        override fun current() = live
        override fun read() = rows
        override fun listen(changed: () -> Unit): () -> Unit {
            this.changed = changed
            return { closed++ }
        }
        override suspend fun admit(review: ApprovalReview, active: () -> Boolean): SidecarAnswer? {
            if (!active() || rows?.matches(review.item) != true) return null
            calls++
            finish?.await()
            return SidecarAnswer.Done("")
        }
    }

    @Test fun selectionIsAPreviewAndNeverDispatchesARecordDecision() = runTest {
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler))
        val source = Source()
        model.attach(source)
        runCurrent()
        model.open(request)
        model.selectEvent(request, 0)
        assertEquals(setOf(1L), model.review!!.selected)
        model.selectEvent(request, 1)
        assertTrue(model.review!!.selected.isEmpty())
        model.ask(model.review!!)
        assertNull(model.confirmation)
        assertEquals(0, source.calls)
        model.clear(ApprovalsPage.Loading)
        runCurrent()
        assertEquals(1, source.closed)
    }

    @Test fun explicitConfirmationIsConsumedOnceAndFreshReadCanRefuse() = runTest {
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler))
        val source = Source()
        model.attach(source)
        runCurrent()
        model.open(admission)
        model.ask(model.review!!)
        assertNull(model.confirmation)
        model.compare(admission, true)
        model.ask(model.review!!)
        val confirmation = model.confirmation!!
        source.rows = listOf(admission.copy(member = other))
        model.confirm(confirmation)
        model.confirm(confirmation)
        runCurrent()
        assertEquals(0, source.calls)
        assertTrue(model.changed)
        model.clear(ApprovalsPage.Loading)
        runCurrent()
    }

    @Test fun listenerInvalidatesConfirmationAndNullIsUnknown() = runTest {
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler))
        val source = Source()
        model.attach(source)
        runCurrent()
        model.open(admission)
        model.compare(admission, true)
        model.ask(model.review!!)
        val old = model.confirmation!!
        source.rows = null
        source.changed!!.invoke()
        runCurrent()
        model.confirm(old)
        assertEquals(ApprovalsPage.Unavailable, model.page)
        assertNull(model.review)
        assertEquals(0, source.calls)
        source.rows = emptyList()
        model.reload()
        runCurrent()
        assertTrue((model.page as ApprovalsPage.Inbox).rows.isEmpty())
        model.clear(ApprovalsPage.Loading)
        runCurrent()
    }

    @Test fun leavingTheDetailOrSessionCannotPublishAnOldReceipt() = runTest {
        val model = PendingApprovalsModel(this, StandardTestDispatcher(testScheduler))
        val source = Source().apply { finish = CompletableDeferred() }
        model.attach(source)
        runCurrent()
        model.open(admission)
        model.compare(admission, true)
        model.ask(model.review!!)
        val confirmed = model.confirmation!!
        model.confirm(confirmed)
        model.confirm(confirmed)
        runCurrent()
        assertEquals(1, source.calls)
        model.back()
        source.finish!!.complete(Unit)
        runCurrent()
        assertNull(model.answer)
        val late = source.changed!!
        model.clear(ApprovalsPage.Loading)
        late()
        runCurrent()
        assertEquals(1, source.closed)
        assertEquals(ApprovalsPage.Loading, model.page)
    }
}
