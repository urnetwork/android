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
    fun creditsAreBareWhenWhole() {
        assertEquals("5", planCredits(5_000_000_000, Locale.US))
        assertEquals("5.50", planCredits(5_500_000_000, Locale.US))
        assertEquals("5,50", planCredits(5_500_000_000, Locale.GERMANY))
        assertEquals("0.01", planCredits(5_000_000, Locale.US))
    }

    @Test
    fun aDayIsTheLocalesAndOneThatIsNoneStays() {
        assertEquals("Dec 8, 2026", balanceDay("2026-12-08", Locale.US))
        assertEquals("soon", balanceDay("soon", Locale.US))
    }
}
