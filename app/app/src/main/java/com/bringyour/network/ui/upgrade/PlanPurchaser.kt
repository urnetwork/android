package com.bringyour.network.ui.upgrade

import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How this flavor sells a plan: Play Billing on the play flavor, the inline
 * Stripe payment sheet on the other Google-services flavors, the ur.io pay
 * page in a web view on the F-Droid build. Each flavor's `rememberPlanPurchaser`
 * builds one; the shared screens only call [purchase] and [payNow].
 *
 * `store` names the store on the purchase events (EventStore*). `payNow` buys the
 * yearly plan at once, without its free trial (SkipTrialButton); Play has no such
 * button.
 */
class PlanPurchaser(
    val store: String,
    val payNow: (presentation: PlanPresentation) -> Unit = {},
    val purchase: (plan: PlanType, presentation: PlanPresentation) -> Unit,
)

/** The purchaser of a flavor that Stripe bills: [buy] with `skipTrial` leaves the yearly plan's free trial out. */
fun stripePlanPurchaser(buy: (plan: PlanType, presentation: PlanPresentation, skipTrial: Boolean) -> Unit) = PlanPurchaser(
    store = Sdk.EventStoreStripe,
    payNow = { presentation -> buy(PlanType.YEARLY, presentation, true) },
    purchase = { plan, presentation -> buy(plan, presentation, false) },
)

/** What a purchase tap does on the flavors that prepare the purchase on the server. */
enum class PurchaseStart {
    Start,

    /** A purchase is already in flight: the tap is a no-op. */
    InProgress,

    /**
     * No api for the active network space yet (the space is still loading): the
     * purchase could not be prepared or credited. The same tap goes on once the
     * api is there, and the user is told when it does not come
     * ([startPurchaseWhenReady]); never a tap that silently does nothing
     * (UPGRADE.md N5).
     */
    AccountNotReady,
}

fun purchaseStartFor(apiAvailable: Boolean, inProgress: Boolean): PurchaseStart {
    if (inProgress) {
        return PurchaseStart.InProgress
    }
    if (!apiAvailable) {
        return PurchaseStart.AccountNotReady
    }
    return PurchaseStart.Start
}

/** How long a purchase tap waits for the account to come up before the user is told. */
const val ACCOUNT_READY_WAIT_MILLIS = 5_000L
private const val ACCOUNT_READY_CHECK_MILLIS = 100L

/**
 * What a purchase cannot start without ([read]: the api, the device, the local
 * state that names the network), at once when it is there, else as soon as it
 * is; null when it does not come within [ACCOUNT_READY_WAIT_MILLIS].
 */
suspend fun <T : Any> awaitPurchaseAccount(read: () -> T?): T? =
    read() ?: withTimeoutOrNull(ACCOUNT_READY_WAIT_MILLIS) {
        var ready = read()
        while (ready == null) {
            delay(ACCOUNT_READY_CHECK_MILLIS)
            ready = read()
        }
        ready
    }

/**
 * A purchase tap: [start]s with the api at once, or, when the api is not up
 * yet, by itself as soon as it is, showing as in progress meanwhile. [notReady]
 * only when it did not come. A tap during a purchase does nothing.
 */
fun <T : Any> CoroutineScope.startPurchaseWhenReady(
    inProgress: Boolean,
    setInProgress: (Boolean) -> Unit,
    api: () -> T?,
    notReady: () -> Unit,
    start: (T) -> Unit,
) {
    val ready = api()
    when (purchaseStartFor(ready != null, inProgress)) {
        PurchaseStart.InProgress -> Unit
        PurchaseStart.Start -> ready?.let(start)
        PurchaseStart.AccountNotReady -> {
            setInProgress(true)
            // undispatched, so a screen that closes at once still clears the progress
            launch(start = CoroutineStart.UNDISPATCHED) {
                val late = try {
                    awaitPurchaseAccount(api)
                } finally {
                    setInProgress(false)
                }
                if (late == null) notReady() else start(late)
            }
        }
    }
}
