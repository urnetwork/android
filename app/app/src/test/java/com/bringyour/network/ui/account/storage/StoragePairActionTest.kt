package com.bringyour.network.ui.account.storage

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ST18 takes the current SDK pairing and never derives approval from a name, a candidate or an old session. */
class StoragePairActionTest {
    private val now = TimeUnit.DAYS.toMillis(20)
    private val number = List(3) { "12345 67890 12345 67890" }.joinToString("\n")
    private val island = StorageStatus(mode = StorageMode.ISLAND, holderId = "self", holderThis = true)
    private val row = StoragePairing("comparison", "device", "Phone", "confirming", number, now)
    private val state = StorageState(island, pairingOpen = true, pairingOpenUntilMillis = now + 1000, pairings = listOf(row))
    private val match = StoragePairAction.Compare(row, true)

    @Test
    fun confirmationNeedsTheExactVisibleNumberAndAResumedIsland() {
        assertTrue(state.permits(match, now))
        assertTrue(state.permits(StoragePairAction.Compare(row, false), now))
        assertFalse(state.permits(match, now + 1000))
        for (other in listOf(
            row.copy(number = number.replace("1", "2")),
            row.copy(peerId = "other"),
            row.copy(pairingId = "replacement"),
            row.copy(confirmed = true),
            row.copy(handOffPending = true),
            row.copy(unpairedByPeer = true),
        )) {
            assertFalse(state.copy(pairings = listOf(other)).permits(match, now))
        }
        for (invalid in listOf("", "12345", number.dropLast(1), number.replaceFirst("1", "A"))) {
            assertFalse(row.copy(number = invalid).comparable())
        }
        for (status in listOf(
            null, StorageStatus(null), StorageStatus(StorageMode.HOSTED),
            StorageStatus(StorageMode.NETWORK), island.copy(clearable = true), island.copy(holderThis = false),
        )) {
            val changed = state.copy(status = status)
            assertFalse(changed.permits(match, now))
            assertFalse(changed.copy(pairingOpen = false).permits(StoragePairAction.Open, now))
        }
        for (part in listOf(StoragePart.STATUS, StoragePart.PAIRINGS)) {
            val stale = state.copy(unavailable = listOf(StorageUnavailable(part, "unreadable", "")))
            assertFalse(stale.permits(match, now))
            assertFalse(stale.copy(pairingOpen = false).permits(StoragePairAction.Open, now))
        }
    }

    @Test
    fun incomingOffersNeedAcceptanceAndUnpairingNeedsAStandingDeviceOrPendingNotice() {
        val offer = row.copy(state = "incoming", number = "")
        val incoming = state.copy(pairings = listOf(offer))
        assertTrue(incoming.permits(StoragePairAction.Accept(offer), now))
        assertFalse(incoming.permits(match, now))
        assertFalse(incoming.permits(StoragePairAction.Unpair(offer), now))
        val paired = row.copy(state = "paired", number = "")
        val closed = state.copy(pairingOpen = false, pairings = listOf(paired))
        assertTrue(closed.permits(StoragePairAction.Unpair(paired), now))
        assertFalse(closed.permits(match, now))
        val ended = paired.copy(state = "ended", sinceMillis = now - TimeUnit.DAYS.toMillis(7))
        assertTrue(ended.showAt(now))
        assertFalse(ended.showAt(now + 1))
        assertFalse(ended.copy(sinceMillis = 0).showAt(now))
        assertFalse(closed.copy(pairings = listOf(ended)).permits(StoragePairAction.Unpair(ended), now))
        for (notice in listOf(ended.copy(unpairedByPeer = true), ended.copy(unpairNeedsConfirmation = true))) {
            assertTrue(notice.showAt(now + 1))
            assertTrue(closed.copy(pairings = listOf(notice)).permits(StoragePairAction.Unpair(notice), now))
        }
    }

    @Test
    fun unpairRequiresAnIdentifiedStandingOrEndedPairAndNoPendingHandOff() {
        val paired = row.copy(state = "paired", number = "")
        val ended = paired.copy(state = "ended", unpairedByPeer = true)
        for (allowed in listOf(paired, ended, ended.copy(unpairedByPeer = false, unpairNeedsConfirmation = true))) {
            assertTrue(allowed.canUnpair())
            assertTrue(state.copy(pairings = listOf(allowed)).permits(StoragePairAction.Unpair(allowed), now))
            for (blocked in listOf(
                allowed.copy(handOffPending = true),
                allowed.copy(handOffPending = true, unpairedByPeer = true, unpairNeedsConfirmation = true),
                allowed.copy(pairingId = " "),
                allowed.copy(pairingId = ""),
                allowed.copy(state = "incoming", unpairedByPeer = true),
                allowed.copy(state = "confirming", unpairNeedsConfirmation = true),
                allowed.copy(state = "retired", unpairedByPeer = true),
            )) {
                assertFalse(blocked.canUnpair())
                assertFalse(state.copy(pairings = listOf(blocked)).permits(StoragePairAction.Unpair(blocked), now))
            }
        }
    }

    @Test
    fun sdkCandidatesAreLiveOtherIslandsAndPendingUnpairingBlocksANewOffer() {
        val wire = """
            {
              "status": {"mode":"island","holder_this":true,"holder_id":"self"},
              "pairing_open":true,"pairing_open_until_millis":2000000000,
              "pairings":[{"peer_id":"ended","state":"ended","unpaired_by_peer":true,"hand_off_pending":true,
                           "unpair_needs_confirmation":true,"confirmed":true,"peer_confirmed":true,"receiver":true}],
              "candidates":[
                {"sidecar_id":"self","state":"live"},
                {"sidecar_id":"other","name":"Laptop","state":"live"},
                {"sidecar_id":"unnamed","state":"live"},
                {"sidecar_id":"ended","state":"live"},
                {"sidecar_id":"stale","state":"stale"},
                {"sidecar_id":"worker","state":"live","read_only":true},
                {"sidecar_id":"temporary","state":"live","ephemeral":true}
              ]
            }
        """.trimIndent()
        val snapshot = requireNotNull(decodeStorageState(wire))
        assertEquals(listOf("other", "unnamed"), snapshot.pairCandidates().map { it.peerId })
        val offer = StoragePairAction.Offer(StoragePairCandidate("other", "Laptop"))
        assertTrue(snapshot.permits(offer, now))
        assertFalse(snapshot.copy(candidates = emptyList()).permits(offer, now))
        assertFalse(snapshot.copy(pairingOpen = false).permits(offer, now))
        val ended = snapshot.pairings.single()
        assertTrue(ended.needsUnpair() && ended.handOffPending && ended.unpairNeedsConfirmation)
        assertFalse(snapshot.permits(StoragePairAction.Unpair(ended), now))
        assertTrue(ended.confirmed && ended.peerConfirmed && ended.receiver)
    }
}
