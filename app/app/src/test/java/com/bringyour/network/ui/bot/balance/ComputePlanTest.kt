package com.bringyour.network.ui.bot.balance

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** TIER-1 through TIER-4, TIER-15, TIER-18, TIER-29 and CACHE-4 on both distributions. */
class ComputePlanTest {
    @Test
    fun aShortfallCanFollowItsEstimateWithoutDismissingAnotherPurchase() {
        val empty = ComputePlanUi()
        val estimate = empty.copy(prompt = ComputePrompt("storage"), busy = true)
        assertTrue(empty.acceptsEvent("storage"))
        assertTrue(estimate.acceptsEvent("storage"))
        assertFalse(estimate.acceptsEvent("model"))
        assertFalse(estimate.acceptsEvent("40000000000"))
        for (active in listOf("invoice", "review", "pending", "request", "credits")) {
            assertFalse(estimate.copy(prompt = ComputePrompt(active)).acceptsEvent("storage"))
        }
    }

    private val direct = "android_direct"
    private val tiers = """
        {"network_plan":"team","sales_open":true,"may_buy":true,"plans":[
          {"plan":"community","name":"Community","month_nano_usd":0},
          {"plan":"network_pro","name":"Pro","month_nano_usd":5000000000},
          {"plan":"mini","tier":"mini","name":"Compute Mini","month_nano_usd":14990000000,"compute_credits":5},
          {"plan":"pro","tier":"pro","name":"Compute Pro","month_nano_usd":29990000000,"compute_credits":15},
          {"plan":"ultra","tier":"ultra","name":"Compute Ultra","month_nano_usd":99990000000,"compute_credits":70},
          {"plan":"team","name":"Team","month_nano_usd":10000000000}],
          "price_list":{"credits":{"step_nano_usd":5000000000,"card_min_nano_usd":5000000000,"card_max_nano_usd":500000000000,
          "crypto_min_nano_usd":5000000000,"crypto_max_nano_usd":100000000000}}}
    """.trimIndent()

    @Test
    fun aRefusalNamesItsReasonAndTheBuildThatAsks() {
        // the core decides what the build may sell (TIER-3), and shows nothing for a refusal with no reason
        assertEquals("""{"action":"model","reason":"balance","distribution":"play"}""", balanceReason("model", "play").encode())
        assertEquals("""{"action":"enclave","reason":"balance","distribution":"android_direct"}""", balanceReason("enclave", direct).encode())
    }

    @Test
    fun aPlanFromAStoreSaysOnWhichDeviceItIsChanged() {
        val message = "change it there."
        val sold = tiers.replace("\"plans\":[", "\"period\":{\"tier\":\"pro\",\"state\":\"active\",\"market\":\"app_store\",\"end_ms\":2,\"store_device\":\"danas-iphone\"},\"plans\":[")
        assertEquals("change it there. · danas-iphone", ComputePlans.decode(sold).period?.storeLine(message))
        assertEquals(message, ComputePaidPeriod("pro", "active", "app_store", 2L).storeLine(message))
    }

    @Test
    fun sixPlansAndDifferentStoreAndRoleUseCurrentRights() {
        val plans = ComputePlans.decode(tiers)
        assertEquals("team", plans.current)
        assertEquals(listOf("community", "network_pro", "mini", "pro", "ultra", "team"), plans.plans.map { it.plan })
        val active = ComputePaidPeriod("mini", "active", "stripe", 1L)
        val mini = plans.copy(period = active)
        assertTrue(mini.subscribe(direct, "pro"))
        assertFalse(mini.subscribe(direct, "mini"))
        assertFalse(mini.subscribe(direct, "team"))
        assertFalse(mini.subscribe("play", "pro"))
        assertFalse(mini.copy(mayBuy = false).subscribe(direct, "pro"))
        assertFalse(mini.copy(period = active.copy(market = "app_store")).subscribe(direct, "pro"))
        assertTrue(runCatching { ComputePlans.decode(tiers.replace("\"plan\":\"team\"", "\"plan\":\"ultra\"")) }.isFailure)
    }

    @Test
    fun continueCannotMoveToANewNetworkPriceOrPeriod() {
        val period = ComputePaidPeriod("mini", "active", "stripe", 25L, 10L)
        val reviewed = ComputePlans.decode(tiers).copy(period = period, networkId = "chosen")
        assertTrue(reviewed.matchesReview(reviewed, "pro", "chosen"))
        assertFalse(reviewed.matchesReview(reviewed, "pro", "other"))
        for (id in listOf(null, "", " ")) {
            val missing = reviewed.copy(networkId = id)
            assertFalse(missing.matchesReview(missing, "pro", id.orEmpty()))
        }
        assertFalse(reviewed.matchesReview(reviewed, "unknown", "chosen"))
        assertFalse(reviewed.matchesReview(reviewed, "community", "chosen"))
        val reprice = reviewed.plans.map { if (it.plan == "pro") it.copy(monthNanoUsd = it.monthNanoUsd + 1) else it }
        for (fresh in listOf(
            reviewed.copy(mayBuy = false),
            reviewed.copy(salesOpen = false),
            reviewed.copy(networkId = null),
            reviewed.copy(networkId = "other"),
            reviewed.copy(networkPlan = "community"),
            reviewed.copy(period = period.copy(startMs = 11L)),
            reviewed.copy(period = period.copy(market = "app_store")),
            reviewed.copy(plans = reprice),
        )) {
            assertFalse(fresh.matchesReview(reviewed, "pro", "chosen"))
            assertFalse(reviewed.matchesReview(fresh, "pro", "chosen"))
        }
    }

    @Test
    fun cardAndEveryCoinUseTheCatalogAndRefuseWithoutTheCurrentRight() {
        val plans = ComputePlans.decode(tiers)
        assertEquals((5L..500L step 5L).toList(), plans.amounts(direct, "card"))
        for (asset in ComputePlans.assets) {
            assertEquals((5L..100L step 5L).toList(), plans.amounts(direct, asset))
            val receipt = computePurchase(plans, direct, 100, asset) { amount, method ->
                assertEquals(100L, amount)
                assertEquals(asset, method)
                """{"intent_id":"test","asset":"$asset","quantity":20,"uri":"fixture","memo":"memo","network":"test","amount":"0.2","address":"fixture","network_warning":"test","expires_at":"2027-01-01T00:00:00Z"}"""
            }
            assertEquals(asset, receipt.invoice?.asset)
            assertEquals(100L, receipt.invoice?.credits)
            assertEquals("memo", receipt.invoice?.memo)
            assertNull(receipt.url)
        }
        var calls = 0
        for ((distribution, current, amount) in listOf(
            Triple("play", plans, 5L), Triple("unknown", plans, 5L), Triple(direct, plans.copy(mayBuy = false), 5L),
            Triple(direct, plans.copy(salesOpen = false), 5L), Triple(direct, plans, 12L), Triple(direct, plans, 105L),
        )) {
            val refused = runCatching { computePurchase(current, distribution, amount, "btc") { _, _ -> calls++; "" } }
            assertTrue(refused.isFailure)
        }
        assertEquals(0, calls)
        assertTrue(runCatching { computeCheckoutReceipt("http://checkout.example/") }.isFailure)
    }

    @Test
    fun invoiceMatchesTheReviewedStepsAndRequiresTheChainWarning() {
        val plans = ComputePlans.decode(tiers)
        val invoice = """{"intent_id":"test","asset":"btc","quantity":2,"network":"test","amount":"0.2","address":"fixture","network_warning":"test","expires_at":"2027-01-01T00:00:00Z"}"""
        for (body in listOf(
            invoice.replace("\"quantity\":2", "\"quantity\":1"),
            invoice.replace("network_warning", "unknown"),
            invoice.replace("btc", "eth"),
            invoice.dropLast(1) + ""","refund_code":"private"}""",
            invoice.dropLast(1) + ""","status":{"token":"private"}}""",
            invoice.dropLast(1) + ""","status_token":"private"}""",
        )) {
            val failure = runCatching { computePurchase(plans, direct, 10L, "btc") { _, _ -> body } }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException && !failure.message.orEmpty().contains("private"))
        }
    }

    @Test
    fun aSellerMustQuoteTheSignedThirtyDays() {
        val offers = ComputePrices(enclaves = listOf(
            ComputeSeller("cpu-1", "second", 7_000_000, 5_040_000_000),
            ComputeSeller("cpu-1", "first", 6_000_000, 4_320_000_000),
            ComputeSeller("cpu-1", "stale", 6_000_000, 4_320_000_001),
            ComputeSeller("cpu-1", "overflow", Long.MAX_VALUE, 1),
            ComputeSeller("cpu-2", "different", 1, 720),
        ))
        assertEquals(listOf("first", "second"), offers.sellers("cpu-1").map { it.provider })
    }

    @Test
    fun averageMonthNeverSubstitutesForTheThirtyDayReserve() {
        val comparison = """
            "enclaves":[{"shape_id":"cpu-1","provider":"cathedral","hour_nano_usd":6000000,"month_nano_usd":4380000000}],
        """.trimIndent()
        val offers = """
            "enclave_offers":[
                {"shape_id":"cpu-1","provider":"cathedral","hour_nano_usd":6000000,"reserve_nano_usd":4320000000},
                {"shape_id":"cpu-1","provider":"hippius","hour_nano_usd":8000000,"reserve_nano_usd":5760000000}],
        """.trimIndent()
        fun prices(extra: String) = ComputePlans.decode(
            tiers.replace(""""price_list":{""", """"price_list":{$comparison$extra"""),
        ).prices
        assertTrue(prices("").sellers("cpu-1").isEmpty())
        val current = prices(offers)
        assertEquals(4_380_000_000L, current.summary?.single()?.month)
        assertEquals(listOf(4_320_000_000L, 5_760_000_000L), current.sellers("cpu-1").map { it.reserve })
    }

    @Test
    fun onlyAnOutstandingRequestVisibleToTheCurrentPayerCanOpenAPlan() {
        val request = ComputeRequestRow("member", 1_800_000_000_000, "model", "pro")
        val plans = ComputePlans.decode(tiers).copy(requests = listOf(request))
        assertEquals(ComputePrompt("tiers", "pro"), plans.review(request, direct))
        assertNull(plans.copy(mayBuy = false).review(request, direct))
        assertNull(plans.copy(requests = null).review(request, direct))
        assertNull(plans.review(request.copy(requestedMs = request.requestedMs + 1), direct))
        val covered = plans.copy(period = ComputePaidPeriod("pro", "active", "stripe", 1L))
        assertNull(covered.review(request, direct))
        val mini = plans.copy(period = ComputePaidPeriod("mini", "active", "stripe", 1L))
        assertEquals(ComputePrompt("upgrade", "pro"), mini.review(request, direct))
    }

    @Test
    fun onlyACurrentEnrollmentReceivesPrompts() {
        assertEquals("enclave", computeEventAction("compute_needed", "enclave", 2, 2))
        assertNull(computeEventAction("compute_needed", "enclave", 1, 2))
        assertNull(computeEventAction("compute_needed", "model", 0, 0))
        assertNull(computeEventAction("compute_needed", "work", 2, 2))
        assertNull(computeEventAction("storage_estimate", "0", 2, 2))
        assertEquals("40000000000", computeEventAction("storage_estimate", "40000000000", 2, 2))
    }

    @Test
    fun suggestionNeedsUseOrTwoDismissals() {
        val first = ComputeSuggestion.BURNER
        assertEquals(ComputeSuggestion.BOT, first.after(false))
        assertEquals(ComputeSuggestion.COMPUTE, first.after(false).after(false))
        assertEquals(ComputeSuggestion.COMPUTE, first.after(true))
        assertEquals(ComputeSuggestion.DONE, first.after(true).after(false))
        assertEquals(ComputeSuggestion.DONE, ComputeSuggestion.DONE.after(true))
    }

    @Test
    fun cacheShareCombinesTheInputAndCountsLongWritesOnlyOnce() {
        val read = ComputeJson.spend(
            """{"days":["2026-12-01","2026-12-02"],"lines":[{"kind":1,"service":"inference","days":[
                {"units":{"cached_tokens":2,"input_tokens":10,"cache_write_tokens":4,"cache_write_long_tokens":2}},
                {"units":{"cached_tokens":76,"input_tokens":90,"cache_write_tokens":10,"cache_write_long_tokens":7}}]}]}""",
        ) as ComputeRead.Ok
        val figures = read.value.lines.single().days.fold(ComputeFigures(), ComputeFigures::plus)
        assertEquals("78%", computeCacheShare(figures, Locale.US))
        assertEquals(14L, figures.writes)
        assertNull(computeCacheShare(ComputeFigures(), Locale.US))
        assertNull(computeCacheShare(figures.copy(cached = 101), Locale.US))
    }
}
