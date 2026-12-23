package com.bringyour.network.screenshots

import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.balance.BalanceActions
import com.bringyour.network.ui.bot.balance.BalanceFrame
import com.bringyour.network.ui.bot.balance.BalanceUi
import com.bringyour.network.ui.bot.balance.OtherRenewals
import com.bringyour.network.ui.bot.balance.PaygoUi
import com.bringyour.network.ui.bot.balance.PlanRow
import com.bringyour.network.ui.bot.balance.PlansUi
import com.bringyour.network.ui.bot.balance.ProRenewal
import com.bringyour.network.ui.bot.balance.ReserveUi
import com.bringyour.network.ui.bot.balance.SearchTermsUi
import com.bringyour.network.ui.bot.balance.ServiceUi
import com.bringyour.network.ui.bot.balance.SpendDayUi
import com.bringyour.network.ui.bot.balance.SpendRowUi
import com.bringyour.network.ui.bot.balance.SpendUi
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.sdk.Sdk
import java.time.LocalDate
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The compute balance (DESIGN-UI T7) from fixed values in UTC, at every
 * width, and at the compact one a low balance, a read that failed with the
 * way to pay still there, and the first moments of a read.
 */
class ComputeScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = capture("compute-compact")

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidth() = capture("compute-medium")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidth() = capture("compute-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = capture("compute-compact-height")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun lowWithEnclavesAtRiskAndAStoresPlan() = capture(
        "compute-low-compact",
        sample.copy(
            state = "low", balanceNanoUsd = 90 * CENT, availableNanoUsd = 40 * CENT, atRiskEnclaveCount = 2, planMarket = "google_play",
            storageFunded = false, payAct = Sdk.SidecarComputePayCredits,
        ),
    )

    /** Paid for: only now is it said that UR Pro still renews in another store. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun proStillRenewsElsewhere() = capture(
        "compute-pro-renews",
        plans = PlansUi(
            currentPlan = "mini", plans = listOf(PlanRow("mini", "Compute Mini", compute = true, monthNanoUsd = 1_499 * CENT, credits = 5, current = true)),
            proRenewals = listOf(ProRenewal("app_store", 1_799_928_000_000)),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun failedReads() = capture(
        "compute-failed",
        BalanceUi(
            read = kitShown("failed", "", true), spend = SpendUi(read = kitShown("failed", "", true), window = Sdk.SidecarComputeWindowRecent),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun loading() = capture("compute-loading", BalanceUi(spend = SpendUi(window = Sdk.SidecarComputeWindowRecent)))

    // the terms' date shows in local time: the samples are drawn in UTC on every machine
    private var zone: TimeZone? = null

    @Before
    fun drawInUtc() {
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreZone() {
        zone?.let(TimeZone::setDefault)
    }

    private object Actions : BalanceActions {
        override fun refresh() = Unit
        override fun setWindow(window: String) = Unit
        override fun setActivityShown(shown: Boolean) = Unit
        override fun loadOlder() = Unit
        override fun loadNewer() = Unit
        override fun setAtNewest(atNewest: Boolean) = Unit
        override fun redeem(code: String) = Unit
        override fun clearNotices() = Unit
        override fun acceptTerms(version: String) = Unit
        override fun setReserve(reserve: ReserveUi, on: Boolean) = Unit
    }

    private val content = kitShown("content", "", false)

    // a month with charges in its last week
    private val days = List(30) { i ->
        val cents = listOf(61L, 107, 143, 81, 21, 168, 114).getOrElse(i - 23) { 0 }
        SpendDayUi(LocalDate.of(2026, 11, 9).plusDays(i.toLong()).toString(), cents * CENT)
    }

    private val sample = BalanceUi(
        read = content, state = "active", balanceNanoUsd = 1_240 * CENT, availableNanoUsd = 1_190 * CENT, heldNanoUsd = 50 * CENT,
        promoNanoUsd = 200 * CENT, creditExpireMillis = 1_831_464_000_000,
        reserves = listOf(ReserveUi("enclave-a", "7", "mail-indexer", 1_799_928_000_000, 312 * CENT, renew = true)),
        storageKeptNanoUsd = 5 * CENT, storageByteCount = 2_500_000_000, planRead = content, planName = "Compute Mini", planCredits = 5,
        planMarket = "stripe", planRenewMillis = 1_799_928_000_000,
        paygo = PaygoUi("on", 500 * CENT, 500 * CENT, 5_000 * CENT), payAct = Sdk.SidecarComputePayChange,
        spend = SpendUi(
            read = content, window = Sdk.SidecarComputeWindowRecent, dayCount = 30, nanoUsd = 1_066 * CENT, refundedNanoUsd = 10 * CENT,
            savedNanoUsd = 42 * CENT, days = days, agentRead = content,
            services = listOf(
                ServiceUi(Sdk.SidecarComputeServiceInference, 912 * CENT, 10 * CENT, modelCount = 2),
                ServiceUi(Sdk.SidecarComputeServiceEnclaves, 148 * CENT),
                ServiceUi(Sdk.SidecarComputeServiceSearch, 6 * CENT, searchCount = 12),
            ),
            models = listOf(
                SpendRowUi("qwen", "Qwen 3.8 27B", 690 * CENT, cachedBasisPoints = 7_812, cacheWriteTokens = 41_200),
                SpendRowUi("kimi", "Kimi K3", 222 * CENT),
            ),
            agents = listOf(SpendRowUi("agent-a", "limiter-fix", 540 * CENT), SpendRowUi("agent-b", "", 372 * CENT)),
        ),
        terms = SearchTermsUi(
            "3", "Web searches go to a search company without your name or network. Each search is charged to the compute balance.",
            0, accepted = false, current = false,
        ),
    )

    private fun capture(name: String, ui: BalanceUi = sample, plans: PlansUi = PlansUi()) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BalanceFrame(ui, Actions, onBack = {}, openPlans = {}, renewals = { OtherRenewals(plans) {} })
            }
        }
        compose.captureWindow(name)
    }

    private companion object {
        const val CENT = 10_000_000L
    }
}
