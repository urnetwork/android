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
    fun aDayIsTheLocalesAndOneThatIsNoneStays() {
        assertEquals("Dec 8, 2026", balanceDay("2026-12-08", Locale.US))
        assertEquals("soon", balanceDay("soon", Locale.US))
    }
}
