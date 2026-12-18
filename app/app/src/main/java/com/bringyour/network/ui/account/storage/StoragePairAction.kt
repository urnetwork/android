package com.bringyour.network.ui.account.storage

import java.util.concurrent.TimeUnit

/** A local, explicit choice. An answer belongs to exactly the comparison the person saw. */
internal sealed interface StoragePairAction {
    data object Open : StoragePairAction
    data class Offer(val candidate: StoragePairCandidate) : StoragePairAction
    data class Accept(val offer: StoragePairing) : StoragePairAction
    data class Compare(val shown: StoragePairing, val matches: Boolean) : StoragePairAction
    data class Unpair(val shown: StoragePairing) : StoragePairAction
}

/** A phone can pair only while it is the holder of its own island. */
internal fun StorageState.offersPairing(): Boolean =
    unavailable(StoragePart.STATUS) == null && status?.mode == StorageMode.ISLAND && status.holderThis && !status.clearable

internal fun StorageState.windowOpen(now: Long): Boolean =
    pairingOpen && now < pairingOpenUntilMillis

internal fun StoragePairing.needsUnpair(): Boolean = unpairedByPeer || unpairNeedsConfirmation

/** An incoming notice can coexist with a local hand-off. Wait for that hand-off first. */
internal fun StoragePairing.canUnpair(): Boolean =
    pairingId.isNotBlank() && !handOffPending && (state == "paired" || (state == "ended" && needsUnpair()))

internal fun StoragePairing.showAt(now: Long): Boolean = when {
    needsUnpair() || handOffPending -> true
    state == "ended" -> sinceMillis > 0 && sinceMillis in (now - TimeUnit.DAYS.toMillis(7))..now
    else -> state in setOf("incoming", "offered", "confirming", "paired")
}

/** Core supplies twelve groups, formatted in three lines for §5.6. Never compare a partial number. */
internal fun StoragePairing.comparable(): Boolean {
    if (state != "confirming" || pairingId.isBlank() || confirmed || needsUnpair() || handOffPending) return false
    val lines = number.split('\n')
    return lines.size == 3 && lines.all { line ->
        val groups = line.split(' ')
        groups.size == 4 && groups.all { group -> group.length == 5 && group.all { it in '0'..'9' } }
    }
}

internal fun StorageState.pairCandidates(): List<StoragePairCandidate> {
    val unavailablePeers = pairings.filter { it.state != "ended" || it.needsUnpair() || it.handOffPending }
        .mapTo(mutableSetOf()) { it.peerId }
    val unique = candidates.groupingBy { it.peerId }.eachCount()
    return candidates.filter { peer ->
        peer.peerId.isNotBlank() && peer.peerId != status?.holderId &&
            peer.peerId !in unavailablePeers && unique[peer.peerId] == 1
    }
}

/** Checked at the tap and again against the SDK snapshot just before calling it. */
internal fun StorageState.permits(action: StoragePairAction, now: Long): Boolean {
    if (!offersPairing() || unavailable(StoragePart.PAIRINGS) != null) return false
    fun same(row: StoragePairing): Boolean =
        row.peerId.isNotBlank() && row.peerId != status?.holderId &&
            pairings.singleOrNull { it.peerId == row.peerId } == row

    return when (action) {
        StoragePairAction.Open -> !windowOpen(now)
        is StoragePairAction.Offer -> windowOpen(now) && action.candidate in pairCandidates()
        is StoragePairAction.Accept -> with(action.offer) {
            windowOpen(now) && same(this) && state == "incoming" && pairingId.isNotBlank() &&
                !handOffPending && !needsUnpair()
        }
        is StoragePairAction.Compare -> windowOpen(now) && same(action.shown) && action.shown.comparable()
        is StoragePairAction.Unpair -> same(action.shown) && action.shown.canUnpair()
    }
}
