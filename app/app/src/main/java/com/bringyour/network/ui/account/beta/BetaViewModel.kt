package com.bringyour.network.ui.account.beta

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What Account › Beta is doing besides showing the card. */
enum class BetaAction {
    // nothing in flight
    IDLE,

    // a request or a leave is on its way
    SENDING,

    // the leave's confirm is open
    CONFIRMING_LEAVE,

    // the server did not take the last call: the busy line, and the button again
    FAILED,
}

/**
 * Account › Beta and the Burner and Bot explainers over [BetaAccess]: the
 * card for this build and account, the explainer for the tabs, and Request
 * beta and Leave with its confirm. [readPlan] is the subscription view
 * model's fetch, which the screen hands in: a taken call reads the plan
 * again, which carries the new state (Q9).
 */
@HiltViewModel
class BetaViewModel @Inject constructor(
    private val access: BetaAccess,
) : ViewModel() {

    val card: StateFlow<BetaCardUi> = access.status
        .map { betaCard(access.testChannel, it.state) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, betaCard(access.testChannel, access.status.value.state))

    val explainer: StateFlow<BetaExplainerUi?> = access.status
        .map { if (it.preview) betaExplainer(it.state) else null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val actionState = MutableStateFlow(BetaAction.IDLE)
    val action: StateFlow<BetaAction> = actionState.asStateFlow()

    /** The card was presented: once per presentation, not per redraw. */
    fun cardShown() {
        if (card.value != BetaCardUi.Hidden) {
            access.cardShown()
        }
    }

    fun request(readPlan: () -> Unit) {
        if (actionState.value == BetaAction.SENDING) {
            return
        }
        actionState.value = BetaAction.SENDING
        if (!access.request { result -> settled(result, readPlan) }) {
            actionState.value = BetaAction.IDLE
        }
    }

    fun askLeave() {
        if (actionState.value != BetaAction.SENDING) {
            actionState.value = BetaAction.CONFIRMING_LEAVE
        }
    }

    fun cancelLeave() {
        if (actionState.value == BetaAction.CONFIRMING_LEAVE) {
            actionState.value = BetaAction.IDLE
        }
    }

    fun leave(readPlan: () -> Unit) {
        if (actionState.value == BetaAction.SENDING) {
            return
        }
        actionState.value = BetaAction.SENDING
        if (!access.leave { result -> settled(result, readPlan) }) {
            actionState.value = BetaAction.IDLE
        }
    }

    fun linkTapped(link: BetaLink) = access.linkTapped(link)

    private fun settled(result: BetaCallResult, readPlan: () -> Unit) {
        actionState.value = when (result) {
            BetaCallResult.TAKEN,
            // the plan read shows the guest state
            BetaCallResult.GUEST -> BetaAction.IDLE
            BetaCallResult.REFUSED,
            BetaCallResult.FAILED -> BetaAction.FAILED
        }
        if (result == BetaCallResult.TAKEN || result == BetaCallResult.GUEST) {
            readPlan()
        }
    }
}
