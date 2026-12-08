package com.bringyour.network.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.ui.shared.models.SectionLoad
import com.bringyour.network.ui.shared.models.accountPointsSectionLoad
import com.bringyour.sdk.AccountPointsList
import com.bringyour.sdk.AccountPointsSums
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The account points the Earnings and Refer screens show. The points are read
 * here (GET /account/points); their sums by event, the net and a payment's
 * points are the sdk's (AccountPointsSumsOf, AccountPointsPaymentSumsOf), and
 * so is the load rule: a failed reload keeps the points shown, and only a
 * failure with nothing shown is a failure (AccountPointsLoadAfterRead; owner,
 * 2026-12-08, through the coordinator: account points join the earnings work
 * in the sdk). The sdk's AccountPointsViewController holds the same pieces.
 */
@HiltViewModel
class AccountPointsViewModel
@Inject
constructor(
        deviceManager: DeviceManager,
) : ViewModel() {

    // the last answer's points, for a payment's points
    private val _accountPoints = MutableStateFlow<AccountPointsList?>(null)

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

    // the sdk's load state (an Sdk.AccountPointsLoad*), drawn as a SectionLoad
    private var load = Sdk.AccountPointsLoadLoading
    private val _pointsLoad = MutableStateFlow(SectionLoad.Loading)
    val pointsLoad: StateFlow<SectionLoad> = _pointsLoad.asStateFlow()

    // the first fetch finished (successfully or not), so the account screen can stop its spinner
    private val _pointsLoaded = MutableStateFlow(false)
    val pointsLoaded: StateFlow<Boolean> = _pointsLoaded.asStateFlow()

    // a read ended: the sdk's load after it
    private fun settle(answered: Boolean) {
        load = Sdk.accountPointsLoadAfterRead(load, answered)
        _pointsLoad.value = accountPointsSectionLoad(load)
        _pointsLoaded.value = load != Sdk.AccountPointsLoadLoading
    }

    val fetchAccountPoints: () -> Unit = fetchAccountPoints@{
        _pointsLoad.value = SectionLoad.retrying(_pointsLoad.value)
        val api = deviceManager.device?.api
        if (api == null) {
            // no device yet: the spinner used to stay up for good
            settle(answered = false)
            return@fetchAccountPoints
        }
        api.getAccountPoints { result, error ->
            if (error != null || result == null) {
                viewModelScope.launch {
                    settle(answered = false)
                }
                return@getAccountPoints
            }
            val sums = Sdk.accountPointsSumsOf(result.accountPoints)
            viewModelScope.launch {
                _accountPoints.value = result.accountPoints
                _totalAccountPoints.value = sums.net
                _payoutPoints.value = sums.payout
                _referralPoints.value = sums.linkedAccount
                _multiplierPoints.value = sums.multiplier
                _reliabilityPoints.value = sums.reliability
                settle(answered = true)
            }
        }
    }

    // a payment's points by event, the sdk's; none for an id that does not parse
    private fun paymentSums(id: String): AccountPointsSums? =
        runCatching { Sdk.accountPointsPaymentSumsOf(_accountPoints.value, Sdk.parseId(id)) }.getOrNull()

    val getTotalPointsByPaymentId: (String) -> Double = { id ->
        paymentSums(id)?.net ?: 0.0
    }

    val getPayoutEventPointsByPaymentId: (String, AccountPointEvent) -> Double = { id, event ->
        paymentSums(id)?.let(event.points) ?: 0.0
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
