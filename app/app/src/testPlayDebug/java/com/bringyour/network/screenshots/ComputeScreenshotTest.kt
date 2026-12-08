package com.bringyour.network.screenshots

import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.balance.ComputeAccount
import com.bringyour.network.ui.bot.balance.ComputeAccountState
import com.bringyour.network.ui.bot.balance.ComputeActions
import com.bringyour.network.ui.bot.balance.ComputeFigures
import com.bringyour.network.ui.bot.balance.ComputeFrame
import com.bringyour.network.ui.bot.balance.ComputePack
import com.bringyour.network.ui.bot.balance.ComputePart
import com.bringyour.network.ui.bot.balance.ComputeRowName
import com.bringyour.network.ui.bot.balance.ComputeService
import com.bringyour.network.ui.bot.balance.ComputeSpend
import com.bringyour.network.ui.bot.balance.ComputeSpendLine
import com.bringyour.network.ui.bot.balance.ComputeSpendRow
import com.bringyour.network.ui.bot.balance.ComputeTerms
import com.bringyour.network.ui.bot.balance.ComputeThreshold
import com.bringyour.network.ui.bot.balance.ComputeUi
import com.bringyour.network.ui.bot.balance.ComputeWindow
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The Bot tab's compute balance (T7) at each window size, over a sample as
 * the design draws it: the balance with what is held and the promotional
 * credit apart, auto-renew on, Add credit and Redeem, the 7 days' spend by
 * service with its chart, by agent and by model, and the web search clause
 * for an Owner to accept. The content is drawn from a fixed state in UTC, not
 * the sdk: the view model's Compute() is the ScreenModel tests' to cover.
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

    // the window's bounds show in local time: the samples are drawn in UTC on every machine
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

    private val noActions = object : ComputeActions {
        override fun retry() = Unit
        override fun setWindow(window: ComputeWindow) = Unit
        override fun openAddCredit() = Unit
        override fun setCheckoutThreshold(on: Boolean) = Unit
        override fun checkout(pack: ComputePack) = Unit
        override fun openRedeem() = Unit
        override fun editCode(text: String) = Unit
        override fun redeem() = Unit
        override fun dismissSheet() = Unit
        override fun dismissNotice() = Unit
        override fun setThreshold(on: Boolean) = Unit
        override fun stopMonthly() = Unit
        override fun acceptTerms() = Unit
    }

    private val days = listOf("2026-12-02", "2026-12-03", "2026-12-04", "2026-12-05", "2026-12-06", "2026-12-07", "2026-12-08")

    // each day's amount in cents
    private fun daily(vararg cents: Long) = cents.map { ComputeFigures(amountNanoUsd = it * CENT, count = if (it == 0L) 0 else 1) }

    private val enclaves = ComputeSpendLine(
        service = ComputeService.ENCLAVES,
        total = ComputeFigures(amountNanoUsd = 148 * CENT * 10, count = 168),
        days = daily(21, 21, 21, 21, 21, 21, 21),
        rows = listOf(),
    )

    private val search = ComputeSpendLine(
        service = ComputeService.WEB_SEARCH,
        total = ComputeFigures(amountNanoUsd = 6 * CENT, count = 12, searches = 12),
        // each day's searches at half a cent: the week's 12 make the total's 6 cents
        days = listOf(0L, 2, 4, 0, 0, 4, 2).map { ComputeFigures(amountNanoUsd = it * CENT / 2, count = it, searches = it) },
        rows = listOf(),
    )

    private val byModel = ComputeSpend(
        days = days,
        firstChargeDay = "2026-11-20",
        heldNanoUsd = 0,
        lines = listOf(
            ComputeSpendLine(
                service = ComputeService.INFERENCE,
                total = ComputeFigures(amountNanoUsd = 912 * CENT, refundedNanoUsd = 10 * CENT, count = 412),
                days = daily(40, 85, 120, 60, 0, 145, 92),
                rows = listOf(
                    ComputeSpendRow(
                        ComputeRowName("Qwen 3.8 27B", known = true),
                        "chutes-qwen3.8-27b",
                        ComputeFigures(amountNanoUsd = 690 * CENT, count = 301),
                        daily(30, 60, 90, 40, 0, 110, 70),
                    ),
                    ComputeSpendRow(
                        ComputeRowName("Kimi K3", known = true),
                        "openrouter-kimi-k3",
                        ComputeFigures(amountNanoUsd = 222 * CENT, refundedNanoUsd = 10 * CENT, count = 111),
                        daily(10, 25, 30, 20, 0, 35, 22),
                    ),
                ),
            ),
            enclaves,
            search,
        ),
    )

    private val byAgent = byModel.copy(
        lines = listOf(
            ComputeSpendLine(
                service = ComputeService.INFERENCE,
                total = ComputeFigures(amountNanoUsd = 912 * CENT, count = 412),
                days = daily(40, 85, 120, 60, 0, 145, 92),
                rows = listOf(
                    ComputeSpendRow(ComputeRowName("limiter-fix", known = true), AGENT_LIMITER, null, daily(20, 50, 80, 30, 0, 100, 60)),
                    // an agent this device cannot name
                    ComputeSpendRow(ComputeRowName("", known = false), AGENT_UNNAMED, null, daily(20, 35, 40, 30, 0, 45, 32)),
                ),
            ),
        ),
    )

    private val sample = ComputeUi(
        account = ComputePart.Ready(
            ComputeAccount(
                balanceNanoUsd = 1_240 * CENT,
                availableNanoUsd = 1_190 * CENT,
                heldNanoUsd = 50 * CENT,
                promoNanoUsd = 200 * CENT,
                state = ComputeAccountState.ACTIVE,
                threshold = ComputeThreshold(
                    on = true,
                    belowNanoUsd = 500 * CENT,
                    packCredits = 20,
                    monthLimitNanoUsd = 10_000 * CENT,
                    offReason = "",
                ),
                monthly = null,
                mayBuy = true,
                salesOpen = true,
                atRiskEnclaveCount = 0,
            ),
        ),
        spendByModel = ComputePart.Ready(byModel),
        spendByAgent = ComputePart.Ready(byAgent),
        terms = ComputePart.Ready(
            ComputeTerms(
                clauseVersion = 3,
                clauseText = CLAUSE,
                accepted = listOf(),
                mayAccept = true,
                searchAccepted = false,
                searchCurrent = false,
            ),
        ),
        window = ComputeWindow.WEEK,
    )

    private fun capture(name: String) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                ComputeFrame(ui = sample, actions = noActions, onBack = {})
            }
        }
        compose.captureWindow(name)
    }

    private companion object {
        const val CENT = 10_000_000L
        // the clause as the api publishes it: the network's terms, not the app's words
        const val CLAUSE = "Web search sends each query to the search provider, and nothing else of the conversation. " +
            "The provider keeps queries for up to 30 days. Searches are charged to the network's balance."
        const val AGENT_LIMITER = "019a0000-0000-7000-8000-000000000001"
        const val AGENT_UNNAMED = "019a0000-0000-7000-8000-000000000002"
    }
}
