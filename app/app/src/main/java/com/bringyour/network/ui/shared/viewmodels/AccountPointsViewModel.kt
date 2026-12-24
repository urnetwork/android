package com.bringyour.network.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.openLiveReadings
import com.bringyour.network.ui.shared.models.SectionLoad
import com.bringyour.network.ui.shared.models.accountPointsSectionLoad
import com.bringyour.sdk.AccountPointsSnapshot
import com.bringyour.sdk.AccountPointsSums
import com.bringyour.sdk.AccountPointsViewController
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * One reading of the controller's snapshot, plain values: each field of the
 * sdk's is a call over JNI, read off the main thread (factury crash/android
 * A12). The defaults are a controller's that has read nothing.
 */
private class AccountPointsReading(
    val net: Double = 0.0,
    val payout: Double = 0.0,
    val linkedAccount: Double = 0.0,
    val multiplier: Double = 0.0,
    val reliability: Double = 0.0,
    val loadState: String = Sdk.AccountPointsLoadLoading,
)

private fun readAccountPoints(snapshot: AccountPointsSnapshot) = AccountPointsReading(
    net = snapshot.net,
    payout = snapshot.payout,
    linkedAccount = snapshot.linkedAccount,
    multiplier = snapshot.multiplier,
    reliability = snapshot.reliability,
    loadState = snapshot.loadState,
)

/**
 * The account points the Earnings and Refer screens show, the sdk's
 * AccountPointsViewController's (owner, 2026-12-08, through the coordinator:
 * Android moves onto the controller and makes no points request of its own).
 * The controller reads the points (Refresh: the load, a reload and the
 * retry), sums them by event, and keeps a load state in which a failed reload
 * keeps the points shown; this draws its snapshots. One controller per api:
 * a new device's api opens a new one.
 */
@HiltViewModel
class AccountPointsViewModel
@Inject
constructor(
        deviceManager: DeviceManager,
) : ViewModel() {

    // the sdk's controller, the api it was opened on, and its listener's subscription
    private var controller: AccountPointsViewController? = null
    private var controllerApi: Api? = null
    private var controllerSub: Sub? = null
    // its readings, off the main thread
    private var readings: ConflatedSnapshot<AccountPointsReading>? = null

    private val _totalAccountPoints = MutableStateFlow<Double>(0.0)
    val totalAccountPoints: StateFlow<Double> = _totalAccountPoints.asStateFlow()

    private val _payoutPoints = MutableStateFlow<Double>(0.0)
    val payoutPoints: StateFlow<Double> = _payoutPoints.asStateFlow()

    private val _multiplierPoints = MutableStateFlow<Double>(0.0)
    val multiplierPoints: StateFlow<Double> = _multiplierPoints.asStateFlow()

    private val _referralPoints = MutableStateFlow<Double>(0.0)
    val referralPoints: StateFlow<Double> = _referralPoints.asStateFlow()

    private val _reliabilityPoints = MutableStateFlow<Double>(0.0)
    val reliabilityPoints: StateFlow<Double> = _reliabilityPoints.asStateFlow()

    private val _pointsLoad = MutableStateFlow(SectionLoad.Loading)
    val pointsLoad: StateFlow<SectionLoad> = _pointsLoad.asStateFlow()

    // the first fetch finished (successfully or not), so the account screen can stop its spinner
    private val _pointsLoaded = MutableStateFlow(false)
    val pointsLoaded: StateFlow<Boolean> = _pointsLoaded.asStateFlow()

    // draws a reading of the controller's snapshot
    private fun draw(reading: AccountPointsReading) {
        _totalAccountPoints.value = reading.net
        _payoutPoints.value = reading.payout
        _referralPoints.value = reading.linkedAccount
        _multiplierPoints.value = reading.multiplier
        _reliabilityPoints.value = reading.reliability
        _pointsLoad.value = accountPointsSectionLoad(reading.loadState)
        _pointsLoaded.value = reading.loadState != Sdk.AccountPointsLoadLoading
    }

    // the controller on this api, opened on it when it is a new one
    private fun controllerFor(api: Api): AccountPointsViewController {
        controller?.let { if (controllerApi === api) return it }
        close()
        val opened = api.openAccountPointsViewController()
        controller = opened
        controllerApi = api
        // nothing of another controller's points shows for this one
        draw(AccountPointsReading())
        // a listener hears only later changes: the opening reading is the state now
        readings = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readAccountPoints(opened.snapshot) },
            publish = { draw(it) },
            subscribe = { request -> controllerSub = opened.addSnapshotListener { request() } },
            start = {},
        )
        return opened
    }

    private fun close() {
        readings?.close()
        readings = null
        controllerSub?.close()
        controllerSub = null
        controller?.close()
        controller = null
        controllerApi = null
    }

    val fetchAccountPoints: () -> Unit = fetchAccountPoints@{
        val api = deviceManager.device?.api
        if (api == null) {
            // no device yet: nothing can be read, so no spinner for good
            close()
            _pointsLoad.value = SectionLoad.Failed
            _pointsLoaded.value = true
            return@fetchAccountPoints
        }
        controllerFor(api).refresh()
    }

    // a payment's points by event, the controller's; none for an id that does not parse
    private fun paymentSums(id: String): AccountPointsSums? =
        controller?.let { c -> runCatching { c.getPaymentPoints(Sdk.parseId(id)) }.getOrNull() }

    val getTotalPointsByPaymentId: (String) -> Double = { id ->
        paymentSums(id)?.net ?: 0.0
    }

    val getPayoutEventPointsByPaymentId: (String, AccountPointEvent) -> Double = { id, event ->
        paymentSums(id)?.let(event.points) ?: 0.0
    }

    override fun onCleared() {
        close()
        super.onCleared()
    }

    init {
        fetchAccountPoints()
    }
}

/** The events the server records points for, each with its sum of the sdk's. */
enum class AccountPointEvent(val points: (AccountPointsSums) -> Double) {
    PAYOUT({ it.payout }),
    PAYOUT_LINKED_ACCOUNT({ it.linkedAccount }),
    PAYOUT_MULTIPLIER({ it.multiplier }),
    PAYOUT_RELIABILITY({ it.reliability }),
}
