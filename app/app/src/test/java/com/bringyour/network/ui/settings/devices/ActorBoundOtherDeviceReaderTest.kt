package com.bringyour.network.ui.settings.devices

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ActorBoundOtherDeviceReaderTest {
    private val selfId = "00000000-0000-0000-0000-000000000001"
    private val self = MemberDevice(selfId, "Here", true, "live", false, false, 1, 0)
    private val peer = self.copy(id = "00000000-0000-0000-0000-000000000002", name = "Tablet", thisDevice = false)
    private val plan = DevicePreview.Plan("00000000-0000-0000-0000-000000000003", peer.id, peer.name,
        "lost", 0, 0, listOf(RevokeItem("stands", "revocation", "", peer.id.replace("-", ""), 5)), 1, false)

    private class Native(var acting: String?) : OtherDeviceNative {
        var active = true
        var closed = 0
        var ended: (() -> Unit)? = null
        var rows: () -> List<MemberDevice>? = { null }
        var answer: DevicePreview? = null
        val previews = mutableListOf<Triple<OtherDeviceOffer, String, String>>()
        var offers = 0
        override val actingId get() = acting
        override val isActive get() = active
        override fun devices(): OtherDeviceOffer? = rows()?.let { OtherDeviceOffer("inventory ${++offers}", it) }
        override fun preview(offer: OtherDeviceOffer, targetId: String, reason: String, lostAtMillis: Long, sinceN: Long): DevicePreview? {
            previews += Triple(offer, targetId, reason)
            return answer
        }
        override fun onEnded(ended: () -> Unit): AutoCloseable {
            this.ended = ended
            if (!active) ended()
            return AutoCloseable { this.ended = null }
        }
        override fun close() { closed += 1 }
        fun end() {
            active = false
            ended?.invoke()
        }
    }

    private fun adopt(native: Native, owner: () -> Boolean = { true }, verified: () -> Boolean = { true }) =
        ActorBoundOtherDeviceReader.adopt(native, selfId, owner, verified, Dispatchers.Unconfined)

    @Test fun onlyTheExpectedActingDeviceIsAdopted() {
        for (acting in listOf(null, peer.id)) {
            val native = Native(acting)
            assertNull(adopt(native))
            assertEquals(1, native.closed)
        }
        val ended = Native(selfId).apply { active = false }
        assertNull(adopt(ended))
        val unverified = Native(selfId)
        assertNull(adopt(unverified, verified = { false }))
        assertEquals(1, unverified.closed)
        val reader = adopt(Native(selfId))
        assertNotNull(reader)
        assertEquals(selfId, reader!!.thisDeviceId)
        assertTrue(reader.current)
    }

    @Test fun previewsForwardOnlyTheExactOfferedNonSelfRowOfTheLatestInventory() = runBlocking {
        // each read copies its rows, as the native projection does
        val native = Native(selfId).apply {
            rows = { listOf(self.copy(), peer.copy()) }
            answer = plan
        }
        val reader = adopt(native)!!
        val first = reader.devices()!!
        assertNull(reader.preview(peer, DeviceLoss(LossReason.Lost)))
        assertTrue(native.previews.isEmpty())
        val shown = first.single { it.id == peer.id }
        assertNull(reader.preview(self, DeviceLoss(LossReason.Lost)))
        assertNull(reader.preview(shown, DeviceLoss(LossReason.Lost, lostAtMillis = 5)))
        assertSame(plan, reader.preview(shown, DeviceLoss(LossReason.Lost)))
        assertEquals(1, native.previews.size)
        assertEquals("inventory 1", native.previews.single().first.handle)
        assertEquals(peer.id to "lost", native.previews.single().second to native.previews.single().third)
        val second = reader.devices()!!
        assertNull(reader.preview(shown, DeviceLoss(LossReason.Lost)))
        assertSame(plan, reader.preview(second.single { it.id == peer.id }, DeviceLoss(LossReason.Lost)))
        assertEquals("inventory 2", native.previews.last().first.handle)
    }

    @Test fun aChangedSessionEndsTheReaderForGoodBeforeAndAfterWorkerReads() = runBlocking {
        var owned = true
        val native = Native(selfId)
        native.rows = {
            owned = false
            listOf(self, peer)
        }
        val reader = adopt(native, owner = { owned })!!
        assertNull(reader.devices())
        assertFalse(reader.current)
        assertEquals(1, native.closed)
        owned = true
        native.rows = { listOf(self, peer) }
        assertNull(reader.devices())
        assertFalse(reader.sessionCurrent())
    }

    @Test fun theNativeInvalidationPublishesInactiveWhileIdle() = runBlocking {
        val native = Native(selfId).apply { rows = { listOf(self.copy(), peer.copy()) } }
        val reader = adopt(native)!!
        val shown = reader.devices()!!.single { it.id == peer.id }
        native.end()
        assertFalse(reader.active.value)
        assertNull(reader.preview(shown, DeviceLoss(LossReason.Lost)))
        assertNull(reader.devices())
        assertTrue(native.previews.isEmpty())
        assertNull(native.ended)
    }

    @Test fun anAnswerFromAnEndedOpeningIsDropped() = runBlocking {
        var verified = true
        val native = Native(selfId).apply { rows = { listOf(self.copy(), peer.copy()) }; answer = plan }
        val reader = adopt(native, verified = { verified })!!
        val shown = reader.devices()!!.single { it.id == peer.id }
        verified = false
        assertNull(reader.preview(shown, DeviceLoss(LossReason.Lost)))
        assertFalse(reader.current)
    }
}
