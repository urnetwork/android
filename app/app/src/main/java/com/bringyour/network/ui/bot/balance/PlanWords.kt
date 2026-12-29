package com.bringyour.network.ui.bot.balance

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.sdk.Sdk

/** What is said of a payment: first whether it took money, then why it stands there. 0 for nothing. */
internal data class PlanSays(@param:StringRes val money: Int = 0, @param:StringRes val why: Int = 0)

/**
 * A payment's words. A charge is never told as a read that failed, and a sheet
 * the person closed is never told as a fault.
 */
internal fun planSays(purchase: PlanPurchase): PlanSays = when (purchase.state) {
    Sdk.SidecarComputePurchaseSignIn -> PlanSays(why = R.string.compute_pay_guest)
    // no money moved: the sign-in comes first, and once more where the last one is no longer taken
    Sdk.SidecarComputePurchaseAccountSignIn ->
        PlanSays(R.string.compute_buy_sign_in, if (purchase.errorId == Sdk.SidecarComputeErrorSignInAgain) R.string.api_error_sign_in_again else 0)
    Sdk.SidecarComputePurchaseBrowser -> PlanSays(why = planErrorWords(purchase.errorId, R.string.compute_pay_in_browser))
    Sdk.SidecarComputePurchaseStorePending -> PlanSays(why = R.string.compute_pay_waiting_store)
    // PlanStatus names what was paid for
    Sdk.SidecarComputePurchaseDone -> PlanSays()
    Sdk.SidecarComputePurchaseCrediting -> when (purchase.errorId) {
        Sdk.SidecarComputeErrorPaidOtherNetwork -> PlanSays(R.string.compute_pay_paid_other_network)
        Sdk.SidecarComputeErrorPaidNotAccepted -> PlanSays(R.string.compute_pay_paid_not_accepted)
        else -> PlanSays(R.string.compute_pay_adding)
    }
    Sdk.SidecarComputePurchaseNotPaid -> PlanSays(R.string.compute_pay_not_charged)
    Sdk.SidecarComputePurchaseFailed -> when (purchase.moneyMoved) {
        Sdk.SidecarComputeMoneyYes -> when (purchase.errorId) {
            Sdk.SidecarComputeErrorPaidOtherNetwork -> PlanSays(R.string.compute_pay_paid_other_network)
            else -> PlanSays(R.string.compute_pay_paid_not_accepted)
        }
        // it is long enough ago to pay again, and still no one can tell
        Sdk.SidecarComputeMoneyUnknown ->
            PlanSays(if (purchase.canPayAgain) R.string.compute_pay_unknown_still else R.string.compute_pay_unknown)
        else -> PlanSays(R.string.compute_pay_not_charged, planErrorWords(purchase.errorId, R.string.compute_pay_failed))
    }
    else -> PlanSays()
}

/** Why a payment, a request or a launch didn't go on. */
@StringRes
internal fun planErrorWords(errorId: String, @StringRes other: Int): Int = when (errorId) {
    Sdk.SidecarComputeErrorOfferChanged -> R.string.compute_pay_offer_changed
    Sdk.SidecarComputeErrorOffline -> R.string.compute_pay_offline
    Sdk.SidecarComputeErrorBusy -> R.string.compute_redeem_rate_limited
    Sdk.SidecarComputeErrorMayNotBuy -> R.string.compute_may_not_buy
    // a plan can be another member's to change, who pays for it
    Sdk.SidecarComputeErrorPlanPayer -> R.string.compute_change_payer
    Sdk.SidecarComputeErrorSalesClosed -> R.string.compute_sales_closed
    Sdk.SidecarComputeErrorPlansClosed -> R.string.compute_plans_closed
    Sdk.SidecarComputeErrorOwnStorage -> R.string.plan_own_storage
    Sdk.SidecarComputeErrorOtherStore -> R.string.compute_plan_change_there
    Sdk.SidecarComputeErrorCurrentPlan -> R.string.compute_plan_yours_already
    Sdk.SidecarComputeErrorBalanceCap -> R.string.compute_redeem_balance_cap
    Sdk.SidecarComputeErrorDailyLimit -> R.string.compute_pay_daily_limit
    Sdk.SidecarComputeErrorGuest -> R.string.compute_pay_guest
    Sdk.SidecarComputeErrorGuestUnknown -> R.string.compute_pay_guest_unknown
    // this phone couldn't write the payment down, so none began
    Sdk.SidecarComputeErrorNotKept -> R.string.compute_pay_not_kept
    // on another device or by another member, a moment ago
    Sdk.SidecarComputeErrorPlanPaid -> R.string.compute_pay_plan_paid
    Sdk.SidecarComputeErrorNoBrowser -> R.string.compute_pay_no_browser
    Sdk.SidecarComputeErrorStore -> R.string.compute_pay_store_failed
    Sdk.SidecarComputeErrorStoreMissing -> R.string.compute_pay_store_missing
    Sdk.SidecarComputeErrorStorePending -> R.string.compute_pay_store_busy
    Sdk.SidecarComputeErrorStoreOtherNetwork -> R.string.compute_pay_store_other_network
    Sdk.SidecarComputeErrorStoreOtherAccount -> R.string.compute_pay_store_other_account
    Sdk.SidecarComputeErrorStoreTwoPlans -> R.string.compute_pay_store_two
    Sdk.SidecarComputeErrorTermsChanged -> R.string.compute_launch_changed
    Sdk.SidecarComputeErrorTierOff -> R.string.model_tiers_enclave_off
    // the service says no reason, and neither does the app
    Sdk.SidecarComputeErrorHold -> R.string.compute_hold_refused
    else -> other
}

/** Why the button is off, 0 for a reason that the sheet says already. */
@StringRes
internal fun planReasonWords(reason: String): Int = when (reason) {
    Sdk.SidecarComputeReasonMayNotBuy -> R.string.compute_may_not_buy
    Sdk.SidecarComputeReasonSalesClosed, Sdk.SidecarComputeReasonNoCredits -> R.string.compute_sales_closed
    Sdk.SidecarComputeReasonPlansClosed -> R.string.compute_plans_closed
    Sdk.SidecarComputeReasonOwnStorage -> R.string.plan_own_storage
    Sdk.SidecarComputeReasonCurrentPlan -> R.string.compute_plan_yours_already
    Sdk.SidecarComputeReasonSmallerPlan -> R.string.compute_plan_larger_only
    Sdk.SidecarComputeReasonBetaBuild -> R.string.compute_plan_test_build
    Sdk.SidecarComputeReasonNotSoldHere, Sdk.SidecarComputeReasonNoPlan -> R.string.compute_plan_not_here
    Sdk.SidecarComputeReasonStoreMissing -> R.string.compute_pay_store_missing
    Sdk.SidecarComputeReasonNameNeeded -> R.string.compute_launch_name_needed
    Sdk.SidecarComputeReasonChooseSeller -> R.string.compute_launch_seller
    Sdk.SidecarComputeReasonNoSellers -> R.string.compute_launch_no_sellers
    // loading shows on the button, a purchase or a sent request says its own, and what we can't rent stands in the sellers' place
    else -> 0
}

/** What a plan bought here does to the one another store bills, said before it is paid for. */
@StringRes
internal fun takesOverWords(plan: OtherPlan): Int = when {
    // a plan that is paid for elsewhere gets no store's name, whatever becomes of its renewal
    plan.market == Sdk.SidecarComputeMarketElsewhere -> R.string.compute_takes_over_ended
    plan.renewal == Sdk.SidecarComputeRenewalOff -> R.string.compute_takes_over_ended
    plan.renewal == Sdk.SidecarComputeRenewalOn -> R.string.compute_takes_over_app_store
    plan.market == "google_play" -> R.string.compute_takes_over_google_play
    plan.market == "stripe" -> R.string.compute_takes_over_stripe
    else -> R.string.compute_takes_over_ended
}

/** Where the plan in force is changed or ended, 0 for a market without words. */
@StringRes
internal fun planMarketWords(market: String): Int = when (market) {
    "app_store" -> R.string.compute_monthly_app_store
    "google_play" -> R.string.compute_monthly_google_play
    "stripe" -> R.string.compute_monthly_stripe
    // paid by card, which a store's build names no place for
    Sdk.SidecarComputeMarketElsewhere -> R.string.compute_plan_change_there
    else -> 0
}

/** What opens where a plan of [market] is changed or ended, null for one that this build has no way to. */
internal fun manageOf(market: String, manage: (String) -> Unit): (() -> Unit)? =
    if (market == Sdk.SidecarComputeMarketElsewhere) null else ({ manage(market) })

@StringRes
internal fun proRenewalWords(market: String): Int = when (market) {
    "app_store" -> R.string.delete_account_subscription_app_store
    "google_play" -> R.string.delete_account_subscription_google_play
    else -> R.string.delete_account_subscription_stripe
}

/** Compute Mini includes the indexer's enclave: only a network known to be on it is told so. */
@StringRes
internal fun enclaveOfferWords(currentPlan: String, indexer: Boolean): Int = when {
    !indexer -> R.string.compute_service_enclaves
    currentPlan == "mini" -> R.string.compute_tier_indexer
    else -> R.string.cloud_kind_indexer_enclave
}

/** What is said of a plan's own storage, 0 for a plan without any: Pro's counts once it was moved, and a Team's is for each seat. */
@StringRes
internal fun planStorageOf(row: PlanRow): Int = when {
    row.storageByteCount <= 0 -> 0
    row.compute -> R.string.plan_storage_included
    row.plan == "network_pro" -> R.string.plan_storage_pro
    row.plan == "team" -> R.string.plan_storage_seat
    else -> 0
}

/** What a plan or credits are asked for. */
@StringRes
internal fun planForWords(action: String): Int = when (action) {
    "model" -> R.string.compute_for_models
    "storage" -> R.string.compute_for_storage
    "search" -> R.string.compute_for_web_search
    else -> R.string.compute_for_enclaves
}
