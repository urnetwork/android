package com.bringyour.network.ui.upgrade

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.sdk.PlanChangeListener
import com.bringyour.sdk.PlanChangeState
import com.bringyour.sdk.PlanChangeViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import com.bringyour.sdk.SubscriptionPrice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The sdk's PlanChangeViewController for one visit of the screen
 * (ChangeToYearlyScreen): opened with it, closed with it. A payment that was
 * sent is not taken back when the screen closes; the balance is read again then.
 */
@HiltViewModel
class PlanChangeViewModel @Inject constructor(
    deviceManager: DeviceManager,
) : ViewModel() {

    private val device = deviceManager.device
    private val controller: PlanChangeViewController? = device?.openPlanChangeViewController()

    private val _state = MutableStateFlow(
        // no device: nothing could be read, and nothing was charged
        if (controller != null) {
            PlanChangeSnapshot(phase = Sdk.PlanChangePhaseLoading)
        } else {
            PlanChangeSnapshot(phase = Sdk.PlanChangePhaseLoadFailed, messageKey = Sdk.PaymentFailedMessageNotStarted)
        }
    )
    val state: StateFlow<PlanChangeSnapshot> = _state.asStateFlow()

    private val sub: Sub? = controller?.addPlanChangeListener(PlanChangeListener {
        // on the thread of the call that changed it, or a Go thread
        viewModelScope.launch(Dispatchers.Main) {
            controller.state?.let { _state.value = planChangeSnapshot(it) }
        }
    })

    init {
        controller?.open()
    }

    /** Reads what is to pay today, again after a failed read. */
    fun open() {
        controller?.open()
    }

    /** Charges the amount shown, once however often it is tapped. */
    fun pay() {
        controller?.pay()
    }

    override fun onCleared() {
        sub?.close()
        controller?.let { device?.closeViewController(it) }
        super.onCleared()
    }
}

private fun planChangeSnapshot(state: PlanChangeState): PlanChangeSnapshot = PlanChangeSnapshot(
    phase = state.phase ?: "",
    amountDue = state.amountDue?.let { planChangeAmount(it) },
    credit = state.credit?.let { planChangeAmount(it) },
    endTimeMillis = state.endTimeMillis,
    renewPrice = state.renewPrice?.let { planChangeAmount(it) },
    confirmUrl = state.confirmUrl ?: "",
    messageKey = state.messageKey ?: "",
)

internal fun planChangeAmount(price: SubscriptionPrice): PlanChangeAmount =
    PlanChangeAmount(amountMicros = price.amountMicros, currency = price.currency ?: "")
