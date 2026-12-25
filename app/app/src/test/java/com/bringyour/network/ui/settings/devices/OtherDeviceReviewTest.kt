package com.bringyour.network.ui.settings.devices

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class OtherDeviceReviewTest {
    private val self = MemberDevice("00000000-0000-0000-0000-000000000001", "Here", true, "live", false, false, 1, 0)
    private val peer = self.copy(id = "00000000-0000-0000-0000-000000000002", name = "Tablet", thisDevice = false)
    private val lost = DeviceLoss(LossReason.Lost)
    private val ssh = RevokeItem("key", "key", "ssh", "00ee", 9)
    private val token = RevokeItem("key", "key", "presence", "ff00", 10)
    private val stopped = RevokeItem("void", "key", "", "1122", 5)
    private val standing = RevokeItem("stands", "revocation", "", peer.id.replace("-", ""), 5)
    private val plan = DevicePreview.Plan("00000000-0000-0000-0000-000000000003", peer.id, peer.name,
        "lost", 0, 0, listOf(standing, ssh, token), 2, true)

    private inner class Reader : OtherDeviceReader() {
        override val thisDeviceId = self.id
        override val active = MutableStateFlow(true)
        var list: suspend () -> List<MemberDevice>? = { listOf(self, peer) }
        var answer: suspend () -> DevicePreview? = { plan }
        val requests = mutableListOf<Pair<MemberDevice, DeviceLoss>>()
        override suspend fun devices() = list()
        override suspend fun preview(target: MemberDevice, loss: DeviceLoss): DevicePreview? {
            requests.add(target to loss)
            return answer()
        }
    }

    private suspend fun choose(model: OtherDeviceReview, source: Reader): DeviceReviewPage.Choose {
        model.open(source)
        val list = model.page as DeviceReviewPage.Devices
        model.choose(list, list.rows.single())
        return model.page as DeviceReviewPage.Choose
    }

    @Test fun onlyOtherDevicesFromAnInventoryWithExactlyOneMatchingSelfAreOffered() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader()
        model.open(reader)
        val listed = model.page as DeviceReviewPage.Devices
        assertEquals(listOf(peer), listed.rows)
        model.choose(listed, self)
        model.choose(listed, peer.copy())
        assertSame(listed, model.page)
        for (invalid in listOf(emptyList(), listOf(peer), listOf(self, self),
            listOf(self.copy(id = peer.id), self.copy(thisDevice = false)), listOf(self, peer, peer),
            listOf(self, peer.copy(id = "")), listOf(self, peer.copy(state = "unknown")))) {
            reader.list = { invalid }
            model.open(reader)
            assertSame(DeviceReviewPage.Unavailable, model.page)
        }
        reader.list = { listOf(self) }
        model.open(reader)
        assertEquals(emptyList<MemberDevice>(), (model.page as DeviceReviewPage.Devices).rows)
    }

    @Test fun presenceReviewKeepsExactOfferedKeyBytesOrderAndSelection() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader()
        model.preview(choose(model, reader), lost)
        val shown = model.page as DeviceReviewPage.Review
        assertEquals(listOf(peer to lost), reader.requests)
        assertEquals(listOf(standing, ssh, token), shown.plan.items)
        assertEquals(listOf(ssh, token), shown.selectedKeys)
        assertEquals(2, shown.plan.signatures)
        model.setKey(shown, standing, true)
        model.setKey(shown, ssh.copy(), false)
        assertSame(shown, model.page)
        model.setKey(shown, ssh, false)
        val changed = model.page as DeviceReviewPage.Review
        model.reviewSelection(shown)
        assertSame(changed, model.page)
        model.reviewSelection(changed)
        val selected = model.page as DeviceReviewPage.Selected
        assertEquals(listOf(token), selected.review.selectedKeys)
        model.editSelection(selected)
        val editing = model.page as DeviceReviewPage.Review
        model.setKey(editing, token, false)
        model.reviewSelection(model.page as DeviceReviewPage.Review)
        assertTrue((model.page as DeviceReviewPage.Selected).review.selectedKeys.isEmpty())
        assertEquals(1, reader.requests.size)
    }

    @Test fun noPresenceKeepsKeysVisibleAndOffersNoneForRemoval() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader().apply { answer = { plan.copy(presence = false) } }
        model.preview(choose(model, reader), lost)
        val shown = model.page as DeviceReviewPage.Review
        assertEquals(listOf(standing, ssh, token), shown.plan.items)
        assertTrue(shown.selectedKeys.isEmpty())
        model.setKey(shown, ssh, true)
        assertSame(shown, model.page)
        model.reviewSelection(shown)
        assertTrue((model.page as DeviceReviewPage.Selected).review.selectedKeys.isEmpty())
    }

    @Test fun malformedOrRetargetedPlansCannotEnterTheReview() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader()
        for (invalid in listOf(plan.copy(id = ""), plan.copy(deviceId = self.id), plan.copy(deviceName = "Other"),
            plan.copy(reason = "compromise"), plan.copy(sinceN = 4), plan.copy(signatures = 0),
            plan.copy(items = listOf(ssh, ssh.copy(name = "different"))), plan.copy(items = listOf(ssh.copy(idHex = "x"))),
            plan.copy(items = listOf(ssh.copy(kind = "device"))), plan.copy(items = listOf(stopped)),
            plan.copy(items = listOf(standing.copy(idHex = self.id.replace("-", "")))), plan.copy(items = listOf(stopped.copy(effect = "unknown"))))) {
            reader.answer = { invalid }
            model.preview(choose(model, reader), lost)
            assertSame(DeviceReviewPage.Unavailable, model.page)
        }
    }

    // A shared inbox's keys and what the device moved into a repo (DESIGN 11.13.1): shown before the revocation, which
    // no such row stops.
    @Test fun whatGoesWithALostDeviceIsShown() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader()
        val gone = listOf(standing, RevokeItem("lose", "inbox", "nobody", "0d", 0), RevokeItem("lose", "moved", "nobody notes", "0e", 0))
        reader.answer = { plan.copy(items = gone) }
        model.preview(choose(model, reader), lost)
        assertEquals(gone, (model.page as DeviceReviewPage.Review).plan.items)
    }

    @Test fun aCompromisePreviewCannotParkSelfOrOfferToKeepAnAlreadyVoidedKey() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader()
        val loss = DeviceLoss(LossReason.Compromise, 42_000)
        val selfPark = RevokeItem("park", "device", "", self.id.replace("-", ""), 5)
        for (items in listOf(listOf(selfPark), listOf(stopped, ssh.copy(idHex = stopped.idHex)))) {
            reader.answer = { plan.copy(reason = "compromise", sinceN = 3, items = items) }
            model.preview(choose(model, reader), loss)
            assertSame(DeviceReviewPage.Unavailable, model.page)
        }
    }

    @Test fun compromiseUsesExactCutoffAndCanReviewAnEarlierPosition() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader()
        val choice = choose(model, reader)
        for (bad in listOf(DeviceLoss(LossReason.Compromise), DeviceLoss(LossReason.Lost, 12), DeviceLoss(LossReason.Compromise, 12, -1))) {
            model.preview(choice, bad)
        }
        assertTrue(reader.requests.isEmpty())
        val proposed = DeviceLoss(LossReason.Compromise, 42_000)
        val cascade = listOf(stopped, RevokeItem("park", "device", "Tablet", "ac", 15),
            RevokeItem("reseal", "device", "", "01", 0), RevokeItem("stands", "grant", "token", "c7", 13))
        reader.answer = { plan.copy(reason = "compromise", sinceN = 11, sinceMillis = 43_000, items = cascade) }
        model.preview(choice, proposed)
        val shown = model.page as DeviceReviewPage.Review
        assertEquals(cascade, shown.plan.items)
        model.changeReason(shown)
        val edit = model.page as DeviceReviewPage.Choose
        assertEquals(proposed, edit.previous)
        val earlier = proposed.copy(sinceN = 6)
        model.preview(edit, earlier)
        assertSame(DeviceReviewPage.Unavailable, model.page)
        assertEquals(listOf(peer to proposed, peer to earlier), reader.requests)
    }

    @Test fun staleRefusalsAndPlansAfterNavigationNeverReplaceTheCurrentPage() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader()
        val late = CompletableDeferred<DevicePreview>()
        reader.answer = { late.await() }
        val choice = choose(model, reader)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { model.preview(choice, lost) }
        val reopened = choose(model, reader)
        val refusal = DevicePreview.Refusal("REVOKE_PARKS_SELF", "Choose a later time", 45)
        reader.answer = { refusal }
        val compromise = DeviceLoss(LossReason.Compromise, 42_000)
        model.preview(reopened, compromise)
        val rejected = model.page as DeviceReviewPage.Refused
        assertEquals(refusal, rejected.refusal)
        late.complete(plan)
        job.join()
        assertSame(rejected, model.page)
        model.changeReason(rejected)
        assertEquals(compromise, (model.page as DeviceReviewPage.Choose).previous)
    }

    @Test fun closingOrReplacingAReaderDropsItsDelayedListAndReview() = runBlocking {
        val reader = Reader()
        val model = OtherDeviceReview()
        val pending = CompletableDeferred<List<MemberDevice>>()
        reader.list = { pending.await() }
        val first = launch(start = CoroutineStart.UNDISPATCHED) { model.open(reader) }
        model.open(null)
        pending.complete(listOf(self, peer))
        first.join()
        assertSame(DeviceReviewPage.Coming, model.page)
        val second = Reader()
        val delayedPlan = CompletableDeferred<DevicePreview>()
        second.answer = { delayedPlan.await() }
        val chosen = choose(model, second)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { model.preview(chosen, lost) }
        val replacement = Reader()
        val newChoice = choose(model, replacement)
        delayedPlan.complete(plan)
        job.join()
        assertSame(newChoice, model.page)
        model.preview(chosen, lost)
        assertTrue(replacement.requests.isEmpty())
    }

    @Test fun anIdleReviewObservesTerminalInvalidationAndSeparateOpeningsHaveDistinctCompositionKeys() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader()
        val updates = mutableListOf<Boolean>()
        val watching = launch(start = CoroutineStart.UNDISPATCHED) { reader.active.take(2).toList(updates) }
        model.preview(choose(model, reader), lost)
        reader.active.value = false
        watching.join()
        assertEquals(listOf(true, false), updates)
        assertSame(DeviceReviewPage.Unavailable, model.page)
        assertNotSame(reader.scopeKey, Reader().scopeKey)
    }

    @Test fun aLostAdmissionHidesAnAlreadyDisplayedSelectionAndDiscardsAReadInFlight() = runBlocking {
        val model = OtherDeviceReview()
        val reader = Reader()
        model.preview(choose(model, reader), lost)
        val shown = model.page as DeviceReviewPage.Review
        reader.active.value = false
        model.reviewSelection(shown)
        assertSame(DeviceReviewPage.Unavailable, model.page)
        val changed = Reader()
        changed.answer = { changed.active.value = false; plan }
        model.preview(choose(model, changed), lost)
        assertSame(DeviceReviewPage.Unavailable, model.page)
    }
}
