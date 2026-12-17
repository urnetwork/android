package com.bringyour.network.ui.account.beta

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the signed-in account stands in the beta, for this build: the card's
 * state, whether Burner and Bot are on (a member), and whether the bar shows
 * their tabs with the explainer (a preview).
 */
data class BetaStatus(
    // the last plan read for the signed-in account; HIDDEN in a build without
    // the switch, before the first read, and for another account's read
    val state: EarlyAccessState,
    // Burner and Bot on: the switch, the plan's admitted row and the server's
    // sidecar availability, all three (Q1)
    val member: Boolean,
    // the switch is on, the program is offered and Burner and Bot are off:
    // their tabs draw the explainer
    val preview: Boolean,
) {
    companion object {
        val NONE = BetaStatus(EarlyAccessState.HIDDEN, member = false, preview = false)
    }
}

/**
 * The beta's decision for one process, as a pure machine: the build's switch,
 * the signed-in network, each plan read and each sidecar availability answer
 * in, the [status] out. The account decides, never the build (owner decision
 * Q1): with the switch off nothing here ever turns on (Q15), and with it on
 * Burner and Bot turn on only while the last plan read for this network says
 * admitted and the server's GET /sidecar/availability answers available for
 * it. Admission sends no push (Q9): the next plan read shows it.
 *
 * A read for a network other than the signed-in one is dropped, and a new
 * sign-in starts from nothing, so one account's admission never opens
 * another's. Each admitted plan read refreshes
 * availability, so a change in the server's rollout takes effect even if
 * the account remains admitted. A failed read closes the gate.
 *
 * Main-thread confined; no clock and no thread of its own.
 */
class BetaMembership(
    private val testChannel: Boolean,
) {
    private val statusFlow = MutableStateFlow(BetaStatus.NONE)
    val status: StateFlow<BetaStatus> = statusFlow.asStateFlow()

    // the signed-in network, null signed out
    private var networkId: String? = null
    // its last plan read
    private var plan: EarlyAccessState = EarlyAccessState.HIDDEN
    // its availability while admitted: null not read (or the read failed)
    private var available: Boolean? = null
    // an availability read is out for this network
    private var availabilityInFlight = false

    /** The signed-in network changed (null: signed out): nothing of the last one carries over. */
    fun accountChanged(networkId: String?) {
        if (this.networkId == networkId) {
            return
        }
        this.networkId = networkId
        plan = EarlyAccessState.HIDDEN
        available = null
        availabilityInFlight = false
        publish()
    }

    /**
     * A plan read for [networkId]. Answers whether the caller should read the
     * sidecar availability now (then [availabilityRead] follows, or
     * [availabilityFailed]).
     */
    fun planRead(networkId: String, state: EarlyAccessState): Boolean {
        if (!testChannel || networkId != this.networkId) {
            return false
        }
        plan = state
        if (!state.isAdmitted) {
            available = null
            availabilityInFlight = false
        }
        publish()
        return wantsAvailability()
    }

    /** The account asked or left: the next admission reads availability again. */
    fun membershipChanged() {
        // Stay on Account › Beta for the confirming plan read. Nothing of
        // the old admission (especially its links) can remain on the card.
        plan = EarlyAccessState(EarlyAccessView.REQUEST)
        available = null
        availabilityInFlight = false
        publish()
    }

    /** Marks an availability read as out, if one is wanted; answers whether to send it. */
    fun startAvailabilityRead(): Boolean {
        if (!wantsAvailability()) {
            return false
        }
        availabilityInFlight = true
        return true
    }

    /** The server's availability for [networkId]. */
    fun availabilityRead(networkId: String, available: Boolean) {
        if (networkId != this.networkId) {
            return
        }
        availabilityInFlight = false
        if (!plan.isAdmitted) {
            return
        }
        this.available = available
        publish()
    }

    /** The availability read for [networkId] failed: no answer, Burner and Bot stay off. */
    fun availabilityFailed(networkId: String) {
        if (networkId != this.networkId) {
            return
        }
        availabilityInFlight = false
        available = null
        publish()
    }

    private fun wantsAvailability(): Boolean =
        testChannel && networkId != null && plan.isAdmitted && !availabilityInFlight

    private fun publish() {
        if (!testChannel || networkId == null) {
            statusFlow.value = BetaStatus.NONE
            return
        }
        val member = plan.isAdmitted && available == true
        statusFlow.value = BetaStatus(
            state = plan,
            member = member,
            preview = plan.view != EarlyAccessView.HIDDEN && !member,
        )
    }
}
