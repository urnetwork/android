package com.bringyour.network.ui.bot.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Both variants run the actual catalog reader and the last eligibility check. */
class ComputeCardTest {
    private val tiers = """
        {"may_buy":true,"sales_open":true,"price_list":{"credits":{
            "step_nano_usd":5000000000,"card_min_nano_usd":5000000000,"card_max_nano_usd":500000000000,
            "crypto_min_nano_usd":5000000000,"crypto_max_nano_usd":100000000000
        }}}
    """.trimIndent()

    @Test
    fun directOffersReadTheCatalogAndUseOneTimeCredits() {
        val offers = computeCardOffers("android_direct", tiers) as ComputeRead.Ok
        assertEquals((5L..500L step 5L).map { ComputePack(it, false) }, offers.value)
        val checkout = computeCardPurchase("android_direct", tiers, ComputeCheckoutRequest.Pack(15, false)) { amount, method ->
            assertEquals(15L, amount)
            assertEquals("card", method)
            """{"url":"https://checkout.example/pay"}"""
        }
        assertEquals(ComputeRead.Ok("https://checkout.example/pay"), checkout)
    }

    @Test
    fun storeOrLostRightsOrAnOldRecurringRequestCannotOpenCheckout() {
        val pack = ComputeCheckoutRequest.Pack(10, false)
        for ((distribution, catalog, request) in listOf(
            Triple("play", tiers, pack),
            Triple("unknown", tiers, pack),
            Triple("android_direct", tiers.replace("\"may_buy\":true", "\"may_buy\":false"), pack),
            Triple("android_direct", tiers.replace("\"sales_open\":true", "\"sales_open\":false"), pack),
            Triple("android_direct", tiers.replace("500000000000", Long.MAX_VALUE.toString()), pack),
            Triple("android_direct", tiers, ComputeCheckoutRequest.Pack(10, true)),
            Triple("android_direct", tiers, ComputeCheckoutRequest.Monthly(10)),
            Triple("android_direct", tiers, ComputeCheckoutRequest.Pack(12, false)),
        )) {
            val result = computeCardPurchase(distribution, catalog, request) { _, _ -> error("unexpected checkout") }
            assertTrue(result !is ComputeRead.Ok)
        }
    }
}
