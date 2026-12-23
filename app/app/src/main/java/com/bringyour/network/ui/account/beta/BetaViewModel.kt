package com.bringyour.network.ui.account.beta

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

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
        .map { betaCard(access.testChannel, it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, betaCard(access.testChannel, access.status.value))

    val explainer: StateFlow<BetaExplainerUi?> = access.status
        .map { if (it.view == EarlyAccessView.HIDDEN) null else betaExplainer(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val action: StateFlow<BetaAction> = access.action

    /** The card was presented once for this visit. */
    internal val activeSignIn = access.activeSignIn
    fun cardShown(owner: Any) = access.cardShown(owner)

    fun request(readPlan: () -> Unit) {
        access.request { result -> settled(result, readPlan) }
    }

    fun askLeave() = access.askLeave()

    fun cancelLeave() = access.cancelLeave()

    fun leave(readPlan: () -> Unit) {
        if (action.value == BetaAction.CONFIRMING_LEAVE) {
            access.leave { result -> settled(result, readPlan) }
        }
    }

    fun linkTapped(link: BetaLink) = access.linkTapped(link)

    private fun settled(result: BetaCallResult, readPlan: () -> Unit) {
        if (result == BetaCallResult.TAKEN || result == BetaCallResult.GUEST) {
            readPlan()
        }
    }
}
