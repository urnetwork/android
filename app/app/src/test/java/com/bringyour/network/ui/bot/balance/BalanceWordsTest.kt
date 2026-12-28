package com.bringyour.network.ui.bot.balance

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** T7's words for the controller's ids. */
class BalanceWordsTest {
    @Test
    fun aStateThatNeedsThePersonHasWords() {
        val states = listOf("low", "grace", "suspended", "closed").map(::balanceStateWords)
        states.forEach { assertNotEquals(0, it) }
        assertEquals(4, states.toSet().size)
        assertEquals(0, balanceStateWords("active"))
        assertEquals(0, balanceStateWords(""))
    }

    @Test
    fun aServiceThisBuildDoesNotKnowIsOther() {
        assertEquals(R.string.compute_service_inference, balanceServiceWords(Sdk.SidecarComputeServiceInference))
        assertEquals(R.string.compute_service_web_search, balanceServiceWords(Sdk.SidecarComputeServiceSearch))
        assertEquals(R.string.compute_service_other, balanceServiceWords("a later one"))
    }

    @Test
    fun aRefusedCodeSaysWhy() {
        assertEquals(R.string.compute_redeem_code_ended, redeemWords(Sdk.SidecarComputeRedeemEnded))
        assertEquals(R.string.compute_redeem_code_redeemed, redeemWords(Sdk.SidecarComputeRedeemUsed))
        assertEquals(R.string.compute_redeem_paid_lot_required, redeemWords(Sdk.SidecarComputeRedeemPaidNeeded))
        assertEquals(R.string.compute_redeem_daily_limit, redeemWords(Sdk.SidecarComputeErrorDailyLimit))
        assertEquals(R.string.compute_redeem_failed, redeemWords("a later one"))
    }

    @Test
    fun aCreditThatWasNotRefundedSaysWhy() {
        assertEquals(R.string.compute_refund_changed, refundWords(Sdk.SidecarComputeErrorOfferChanged))
        assertEquals(R.string.compute_refund_none, refundWords(Sdk.SidecarComputeErrorNotRefundable))
        assertEquals(R.string.compute_refund_not_allowed, refundWords(Sdk.SidecarComputeErrorMayNotRefund))
        assertEquals(R.string.compute_refund_failed, refundWords("a later one"))
    }

    @Test
    fun payAsYouGoHasARowWhereThereIsSomethingToSayOrDo() {
        for (showsOff in listOf(true, false)) {
            assertEquals(true, paygoRowShows(Sdk.SidecarComputePaygoOn, showsOff))
            assertEquals(true, paygoRowShows(Sdk.SidecarComputePaygoSuspended, showsOff))
            assertEquals(showsOff, paygoRowShows(Sdk.SidecarComputePaygoOff, showsOff))
            assertEquals(false, paygoRowShows("", showsOff))
        }
    }

    @Test
    fun payAsYouGoThatDidNotChangeSaysWhy() {
        for (kind in listOf(Sdk.SidecarComputePaygoOn, Sdk.SidecarComputePaygoOff)) {
            assertEquals(R.string.compute_paygo_changed, paygoErrorWords(kind, Sdk.SidecarComputeErrorOfferChanged))
            assertEquals(R.string.site_compute_paygo_role, paygoErrorWords(kind, Sdk.SidecarComputeErrorMayNotBuy))
            assertEquals(R.string.site_compute_paygo_closed, paygoErrorWords(kind, Sdk.SidecarComputeErrorSalesClosed))
            assertEquals(R.string.site_compute_paygo_failed, paygoErrorWords(kind, Sdk.SidecarComputeErrorInvoiceUnpaid))
            assertEquals(R.string.compute_pay_guest, paygoErrorWords(kind, Sdk.SidecarComputeErrorGuest))
            assertEquals(R.string.api_error_sign_in_again, paygoErrorWords(kind, Sdk.SidecarComputeErrorSignInAgain))
            assertEquals(R.string.site_compute_paygo_refused_card, paygoErrorWords(kind, Sdk.SidecarComputePaygoSetupCard))
            assertEquals(R.string.site_compute_paygo_refused_changed, paygoErrorWords(kind, Sdk.SidecarComputePaygoSetupChanged))
            assertEquals(R.string.compute_pay_offline, paygoErrorWords(kind, Sdk.SidecarComputeErrorOffline))
            assertEquals(R.string.compute_redeem_rate_limited, paygoErrorWords(kind, Sdk.SidecarComputeErrorBusy))
            assertEquals(R.string.compute_manage_failed, paygoErrorWords(kind, Sdk.SidecarComputeErrorNoBrowser))
        }
        assertEquals(R.string.compute_paygo_page_failed, paygoErrorWords(Sdk.SidecarComputePaygoOn, "a later one"))
        assertEquals(R.string.compute_paygo_off_failed, paygoErrorWords(Sdk.SidecarComputePaygoOff, "a later one"))
        assertEquals(R.string.compute_billing_none, paygoPageWords(Sdk.SidecarComputeErrorNoCustomer))
        assertEquals(R.string.compute_manage_failed, paygoPageWords("a later one"))
    }

    @Test
    fun aLimitThatIsNotTakenSaysWhy() {
        val words = listOf(
            Sdk.SidecarComputePaygoLimitAmount to R.string.compute_paygo_limit_amount,
            Sdk.SidecarComputePaygoLimitMax to R.string.compute_paygo_limit_max,
            Sdk.SidecarComputePaygoLimitStep to R.string.site_compute_paygo_blocks,
            Sdk.SidecarComputePaygoLimitAdded to R.string.compute_paygo_limit_added,
            Sdk.SidecarComputePaygoLimitFirst to R.string.site_compute_paygo_first,
        )
        for ((reason, text) in words) assertEquals(reason, text, paygoLimitWords(reason))
        assertEquals(R.string.site_compute_paygo_role, paygoReasonWords(Sdk.SidecarComputeErrorMayNotBuy))
        assertEquals(R.string.site_compute_paygo_closed, paygoReasonWords(Sdk.SidecarComputeErrorSalesClosed))
        assertEquals(0, paygoReasonWords(""))
    }

    @Test
    fun aDayIsTheLocalesAndOneThatIsNoneStays() {
        assertEquals("Dec 8, 2026", balanceDay("2026-12-08", Locale.US))
        assertEquals("soon", balanceDay("soon", Locale.US))
    }
}
