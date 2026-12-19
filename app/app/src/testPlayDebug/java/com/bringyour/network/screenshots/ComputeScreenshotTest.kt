package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.balance.ComputeAccount
import com.bringyour.network.ui.bot.balance.ComputeAccountState
import com.bringyour.network.ui.bot.balance.ComputeActions
import com.bringyour.network.ui.bot.balance.ComputeAmountField
import com.bringyour.network.ui.bot.balance.ComputeFigures
import com.bringyour.network.ui.bot.balance.ComputeFrame
import com.bringyour.network.ui.bot.balance.ComputeMarket
import com.bringyour.network.ui.bot.balance.ComputeMonthly
import com.bringyour.network.ui.bot.balance.ComputePack
import com.bringyour.network.ui.bot.balance.ComputePart
import com.bringyour.network.ui.bot.balance.ComputeRowName
import com.bringyour.network.ui.bot.balance.ComputeScreenSettings
import com.bringyour.network.ui.bot.balance.ComputeService
import com.bringyour.network.ui.bot.balance.ComputeSheet
import com.bringyour.network.ui.bot.balance.ComputeSheetBody
import com.bringyour.network.ui.bot.balance.ComputeSpend
import com.bringyour.network.ui.bot.balance.ComputeSpendLine
import com.bringyour.network.ui.bot.balance.ComputeSpendRow
import com.bringyour.network.ui.bot.balance.ComputeTerms
import com.bringyour.network.ui.bot.balance.ComputeThreshold
import com.bringyour.network.ui.bot.balance.ComputeUi
import com.bringyour.network.ui.bot.balance.ComputeWindow
import com.bringyour.network.ui.bot.balance.computeThresholdCheck
import com.bringyour.network.ui.theme.SheetBackground
import java.time.LocalDate
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The Bot tab's compute balance (T7) at each window size, over a sample as
 * the design draws it: the balance with what is held and the promotional
 * credit apart, Redeem, and the 30 days of spend by
 * service with its chart, by agent and by model, and the web search clause
 * for an Owner to accept. The content is drawn from a fixed state in UTC, not
 * the sdk: the view model's Compute() is the ScreenModel tests' to cover. At
 * the compact width alone, a low balance with enclaves at risk and a store's
 * monthly plan, and auto-renew's amounts with one outside its range.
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
    fun lowWithEnclavesAtRiskAndAStoresPlan() = capture("compute-low-compact", low)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun autoRenewsAmounts() {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                // the sheet's content as it shows over the screen
                Column(
                    modifier = Modifier.fillMaxSize().background(SheetBackground).padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ComputeSheetBody(amounts, (sample.account as ComputePart.Ready).value, noActions, Locale.US)
                }
            }
        }
        compose.captureWindow("compute-auto-renew-compact")
    }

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
        override fun openAutoRenew(locale: Locale) = Unit
        override fun editAutoRenew(field: ComputeAmountField, text: String) = Unit
        override fun saveAutoRenew() = Unit
        override fun stopMonthly() = Unit
        override fun acceptTerms() = Unit
    }

    private val days = List(30) { LocalDate.of(2026, 11, 9).plusDays(it.toLong()).toString() }

    // The last seven days contain activity. The earlier days still have a slot on the monthly chart.
    private fun month(recent: List<ComputeFigures>) = List(days.size - recent.size) { ComputeFigures() } + recent

    private fun daily(vararg cents: Long) = month(
        cents.map { ComputeFigures(amountNanoUsd = it * CENT, count = if (it == 0L) 0 else 1) },
    )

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
        days = month(
            listOf(0L, 2, 4, 0, 0, 4, 2).map { ComputeFigures(amountNanoUsd = it * CENT / 2, count = it, searches = it) },
        ),
        rows = listOf(),
    )

    private val byModel = ComputeSpend(
        days = days,
        firstChargeDay = "2026-10-20",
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
        window = ComputeWindow.RECENT,
    )

    // the balance near its end: auto-renew turned itself off, two enclaves would stop, and the monthly plan is Play's
    private val low = sample.copy(
        account = ComputePart.Ready(
            (sample.account as ComputePart.Ready).value.copy(
                balanceNanoUsd = 180 * CENT,
                availableNanoUsd = 130 * CENT,
                heldNanoUsd = 50 * CENT,
                promoNanoUsd = 0,
                state = ComputeAccountState.LOW,
                threshold = ComputeThreshold(
                    on = false,
                    belowNanoUsd = 500 * CENT,
                    packCredits = 20,
                    monthLimitNanoUsd = 10_000 * CENT,
                    offReason = "authentication_required",
                ),
                monthly = ComputeMonthly(on = true, credits = 25, market = ComputeMarket.GOOGLE_PLAY),
                atRiskEnclaveCount = 2,
            ),
        ),
    )

    // the amounts being changed: a monthly limit under one top-up, said beside its field
    private val amounts = ComputeSheet.AutoRenew(
        below = "5",
        pack = "20",
        limit = "10",
        turningOn = false,
        check = computeThresholdCheck("5", "20", "10", ComputeScreenSettings.default()),
    )

    private fun capture(name: String, ui: ComputeUi = sample) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                ComputeFrame(ui = ui, actions = noActions, onBack = {})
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
