package com.bringyour.network.ui.bot.balance

import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** What is said of a payment, by the sdk's own ids. */
class PlanWordsTest {

    private val errors = listOf(
        Sdk.SidecarComputeErrorOfferChanged, Sdk.SidecarComputeErrorOffline, Sdk.SidecarComputeErrorBusy, Sdk.SidecarComputeErrorMayNotBuy,
        Sdk.SidecarComputeErrorSalesClosed, Sdk.SidecarComputeErrorOtherStore, Sdk.SidecarComputeErrorCurrentPlan,
        Sdk.SidecarComputeErrorBalanceCap, Sdk.SidecarComputeErrorDailyLimit, Sdk.SidecarComputeErrorGuest,
        Sdk.SidecarComputeErrorGuestUnknown, Sdk.SidecarComputeErrorNoBrowser, Sdk.SidecarComputeErrorStore,
        Sdk.SidecarComputeErrorStoreMissing, Sdk.SidecarComputeErrorStorePending, Sdk.SidecarComputeErrorStoreOtherNetwork,
        Sdk.SidecarComputeErrorStoreOtherAccount, Sdk.SidecarComputeErrorStoreTwoPlans, Sdk.SidecarComputeErrorTermsChanged,
        Sdk.SidecarComputeErrorOwnStorage, Sdk.SidecarComputeErrorTierOff, Sdk.SidecarComputeErrorHold,
        Sdk.SidecarComputeErrorPlansClosed, Sdk.SidecarComputeErrorNotKept, Sdk.SidecarComputeErrorPlanPayer, Sdk.SidecarComputeErrorPlanPaid,
    )

    @Test
    fun eachErrorHasItsOwnWords() {
        val words = errors.map { planErrorWords(it, 0) }
        words.forEach { assertNotEquals(0, it) }
        assertEquals(errors.size, words.toSet().size)
        assertEquals(7, planErrorWords("a later build's", 7))
    }

    /** Said before the press as after it: the network's storage is on the person's own devices. */
    @Test
    fun aPlanThatNeedsTheStorageWithUrnetworkSaysSo() {
        assertEquals(R.string.plan_own_storage, planReasonWords(Sdk.SidecarComputeReasonOwnStorage))
        assertEquals(R.string.plan_own_storage, planErrorWords(Sdk.SidecarComputeErrorOwnStorage, 0))
    }

    /** Credit can be on sale while no plan is, so a plan that isn't sold yet has its own words. */
    @Test
    fun aPlanThatNobodyCanBuyYetSaysSo() {
        assertEquals(R.string.compute_plans_closed, planReasonWords(Sdk.SidecarComputeReasonPlansClosed))
        assertEquals(R.string.compute_plans_closed, planErrorWords(Sdk.SidecarComputeErrorPlansClosed, 0))
        assertEquals(
            PlanSays(R.string.compute_pay_not_charged, R.string.compute_plans_closed),
            planSays(PlanPurchase(Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyNo, Sdk.SidecarComputeErrorPlansClosed)),
        )
    }

    /** Pro's own storage counts once it was moved, and a Team's is for each seat. Nothing is said of a plan without any. */
    @Test
    fun aPlansStorageIsSaidAsThatPlanHasIt() {
        val row = PlanRow("mini", "Compute Mini", compute = true, monthNanoUsd = 0, credits = 0, storageByteCount = 10_000_000_000)
        val other = row.copy(compute = false)
        assertEquals(R.string.plan_storage_included, planStorageOf(row))
        assertEquals(R.string.plan_storage_pro, planStorageOf(other.copy(plan = "network_pro")))
        assertEquals(R.string.plan_storage_seat, planStorageOf(other.copy(plan = "team")))
        assertEquals(0, planStorageOf(row.copy(storageByteCount = 0)))
        assertEquals(0, planStorageOf(other.copy(plan = "community")))
    }

    @Test
    fun theIndexersOfferSaysIncludedInComputeMiniOnlyToANetworkOnIt() {
        assertEquals(R.string.compute_tier_indexer, enclaveOfferWords("mini", indexer = true))
        // "" is a plan that was not read
        for (other in listOf("", "community", "network_pro", "pro", "ultra", "team")) {
            assertEquals(R.string.cloud_kind_indexer_enclave, enclaveOfferWords(other, indexer = true))
        }
        assertEquals(R.string.compute_service_enclaves, enclaveOfferWords("mini", indexer = false))
    }

    /** No money moved: what is said is why the sign-in is asked for, and once more where the last one is no longer taken. */
    @Test
    fun theAccountsSignInIsAskedForInItsOwnWords() {
        val asks = PlanPurchase(Sdk.SidecarComputePurchaseAccountSignIn, Sdk.SidecarComputeMoneyNo)
        assertEquals(PlanSays(R.string.compute_buy_sign_in), planSays(asks))
        assertEquals(PlanSays(R.string.compute_buy_sign_in, R.string.api_error_sign_in_again), planSays(asks.copy(errorId = Sdk.SidecarComputeErrorSignInAgain)))
    }

    /** After a charge nothing says that it failed to be read, or that nothing was charged. */
    @Test
    fun aChargeIsSaidFirst() {
        val charged = listOf(
            PlanPurchase(Sdk.SidecarComputePurchaseCrediting, Sdk.SidecarComputeMoneyYes) to R.string.compute_pay_adding,
            PlanPurchase(Sdk.SidecarComputePurchaseCrediting, Sdk.SidecarComputeMoneyYes, Sdk.SidecarComputeErrorOffline) to R.string.compute_pay_adding,
            PlanPurchase(Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyYes, Sdk.SidecarComputeErrorPaidNotAccepted) to
                R.string.compute_pay_paid_not_accepted,
            PlanPurchase(Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyYes, Sdk.SidecarComputeErrorPaidOtherNetwork) to
                R.string.compute_pay_paid_other_network,
            PlanPurchase(Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyUnknown, Sdk.SidecarComputeErrorUnanswered) to
                R.string.compute_pay_unknown,
            PlanPurchase(Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyUnknown, Sdk.SidecarComputeErrorUnanswered, canPayAgain = true) to
                R.string.compute_pay_unknown_still,
        )
        for ((purchase, words) in charged) assertEquals(PlanSays(words), planSays(purchase))
    }

    @Test
    fun aFailedReadIsNotToldAfterACharge() {
        val failed = PlansUi(read = kitShown("failed", "", true))
        assertEquals(true, planReadFails(failed))
        for ((money, told) in listOf(
            Sdk.SidecarComputeMoneyNo to true, Sdk.SidecarComputeMoneyYes to false, Sdk.SidecarComputeMoneyUnknown to false,
        )) assertEquals(money, told, planReadFails(failed.copy(purchase = PlanPurchase(moneyMoved = money))))
        assertEquals(false, planReadFails(PlansUi()))
        assertEquals(false, planReadFails(PlansUi(read = kitShown("content", "", false))))
    }

    /** While a payment that was made, or may have been, is only checked, and once it went through, its sheet has nothing to choose. */
    @Test
    fun nothingIsChosenBesideAPayment() {
        val check = PlanButton(Sdk.SidecarComputeActCheck, Sdk.SidecarComputeButtonReady)
        for (state in listOf(
            Sdk.SidecarComputePurchaseCrediting, Sdk.SidecarComputePurchaseStorePending, Sdk.SidecarComputePurchaseBrowser,
            Sdk.SidecarComputePurchaseFailed,
        )) {
            assertEquals(state, true, planPaymentOnly(PlansUi(button = check, purchase = PlanPurchase(state))))
            assertEquals(state, true, planPaymentOnly(PlansUi(button = check.copy(state = Sdk.SidecarComputeButtonBusy), purchase = PlanPurchase(state))))
        }
        assertEquals(true, planPaymentOnly(PlansUi(purchase = PlanPurchase(Sdk.SidecarComputePurchaseDone))))
        val buy = PlanButton(Sdk.SidecarComputeActPlan, Sdk.SidecarComputeButtonReady)
        for (state in listOf(Sdk.SidecarComputePurchaseNone, Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputePurchaseNotPaid)) {
            assertEquals(state, false, planPaymentOnly(PlansUi(button = buy, purchase = PlanPurchase(state))))
        }
    }

    @Test
    fun aRefusalSaysThatNothingWasChargedAndWhy() {
        for (error in errors) {
            val says = planSays(PlanPurchase(Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyNo, error))
            assertEquals(PlanSays(R.string.compute_pay_not_charged, planErrorWords(error, 0)), says)
        }
        assertEquals(
            PlanSays(R.string.compute_pay_not_charged),
            planSays(PlanPurchase(Sdk.SidecarComputePurchaseNotPaid, Sdk.SidecarComputeMoneyNo)),
        )
    }

    /** What becomes of another store's plan, before the payment: who ends its renewal is never left out. */
    @Test
    fun aPlanOfAnotherStoreIsSaidBeforeThePayment() {
        for ((market, renewal, words) in listOf(
            Triple("google_play", Sdk.SidecarComputeRenewalStopping, R.string.compute_takes_over_google_play),
            Triple("stripe", Sdk.SidecarComputeRenewalStopping, R.string.compute_takes_over_stripe),
            Triple("app_store", Sdk.SidecarComputeRenewalOn, R.string.compute_takes_over_app_store),
            Triple("app_store", Sdk.SidecarComputeRenewalOff, R.string.compute_takes_over_ended),
        )) assertEquals(market + renewal, words, takesOverWords(OtherPlan("Compute Mini", market, renewal, 25)))
    }

    /** A store's build names no place for a plan that a card pays, and opens none (owner decision 1478). */
    @Test
    fun aPlanThatIsPaidElsewhereOpensNothing() {
        val opened = mutableListOf<String>()
        val elsewhere = Sdk.SidecarComputeMarketElsewhere
        assertEquals(R.string.compute_plan_change_there, planMarketWords(elsewhere))
        assertEquals(null, manageOf(elsewhere) { opened += it })
        assertEquals(R.string.compute_takes_over_ended, takesOverWords(OtherPlan("Pro", elsewhere, Sdk.SidecarComputeRenewalOn, 25)))
        manageOf("google_play") { opened += it }?.invoke()
        assertEquals(listOf("google_play"), opened)
    }

    /** A button that is off says why, unless the sheet says it already. */
    @Test
    fun aButtonThatIsOffSaysWhy() {
        val said = listOf(
            Sdk.SidecarComputeReasonNoPlan, Sdk.SidecarComputeReasonMayNotBuy, Sdk.SidecarComputeReasonSalesClosed,
            Sdk.SidecarComputeReasonCurrentPlan, Sdk.SidecarComputeReasonSmallerPlan,
            Sdk.SidecarComputeReasonBetaBuild, Sdk.SidecarComputeReasonNotSoldHere, Sdk.SidecarComputeReasonStoreMissing,
            Sdk.SidecarComputeReasonNameNeeded, Sdk.SidecarComputeReasonChooseSeller, Sdk.SidecarComputeReasonNoSellers,
            Sdk.SidecarComputeReasonNoCredits, Sdk.SidecarComputeReasonPlansClosed,
        )
        said.forEach { assertNotEquals(it, 0, planReasonWords(it)) }
        // the button's own spinner, a payment's words, a request's, and what the sellers' place says
        for (reason in listOf(
            Sdk.SidecarComputeReasonLoading, Sdk.SidecarComputeReasonSent, Sdk.SidecarComputeReasonNoRoom,
        )) assertEquals(reason, 0, planReasonWords(reason))
    }
}
