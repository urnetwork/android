package com.bringyour.network.ui.upgrade

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import com.bringyour.sdk.TrialQuestionListener
import com.bringyour.sdk.TrialQuestionState
import com.bringyour.sdk.TrialQuestionViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The sdk's TrialQuestionViewController for the refusal of a card purchase
 * (TrialQuestionHost). It lives with the activity, so the question and a yes that
 * is on its way outlast a rotation.
 */
@HiltViewModel
class TrialQuestionViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel() {

    private var close: () -> Unit = {}
    private var controller: TrialQuestionViewController? = null

    // the refusal that was asked last, and whether it has a question
    private var refusal: StripePurchaseRefusal? = null
    private var asks = false

    private val _state = MutableStateFlow(TrialQuestionSnapshot())
    val state: StateFlow<TrialQuestionSnapshot> = _state.asStateFlow()

    /** Asks the question of [next], once however often it is composed. False: it has none, and its words are shown. */
    fun ask(next: StripePurchaseRefusal): Boolean {
        if (next === refusal) return asks
        end()
        refusal = next
        // the device of the signed-in account, which the refusal belongs to
        val device = deviceManager.device ?: return false
        val report = next.report ?: return false
        val opened = device.openTrialQuestionViewController() ?: return false
        val sub: Sub? = opened.addTrialQuestionListener(TrialQuestionListener {
            // on the thread of the call that changed it, or a Go thread
            viewModelScope.launch(Dispatchers.Main) {
                if (controller === opened) opened.state?.let { _state.value = trialQuestionSnapshot(it) }
            }
        })
        close = {
            sub?.close()
            device.closeViewController(opened)
        }
        controller = opened
        asks = opened.open(report)
        opened.state?.let { _state.value = trialQuestionSnapshot(it) }
        return asks
    }

    /** Charges the amount shown, once however often it is tapped. */
    fun subscribe() {
        controller?.subscribe()
    }

    /** Leaves the account on the free plan. */
    fun notNow() {
        controller?.notNow()
    }

    /** Leaves the question for a new purchase by card (TrialQuestionPhaseCheckout). */
    fun takeOtherWay() {
        controller?.takeOtherWay()
    }

    /** The question is over, and what followed from it is done. */
    fun end() {
        controller = null
        close()
        close = {}
        refusal = null
        asks = false
        _state.value = TrialQuestionSnapshot()
    }

    override fun onCleared() {
        end()
        super.onCleared()
    }
}

private fun trialQuestionSnapshot(state: TrialQuestionState): TrialQuestionSnapshot = TrialQuestionSnapshot(
    phase = state.phase ?: "",
    titleKey = state.titleKey ?: "",
    textKey = state.textKey ?: "",
    termsKey = state.termsKey ?: "",
    amountDue = state.amountDue?.let { planChangeAmount(it) },
    renewPrice = state.renewPrice?.let { planChangeAmount(it) },
    confirmUrl = state.confirmUrl ?: "",
    otherWayKey = state.otherWayKey ?: "",
    skipTrial = state.skipTrial,
)
