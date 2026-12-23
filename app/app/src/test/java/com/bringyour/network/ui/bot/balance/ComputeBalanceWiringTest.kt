package com.bringyour.network.ui.bot.balance

import com.bringyour.network.R
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComputeBalanceWiringTest {
    @Test
    fun theLabelsFollowTheRecentDaysEachSpendReadReturned() {
        fun read(count: Int): ComputeSpend {
            val last = LocalDate.of(2026, 12, 8)
            val days = (count - 1 downTo 0).joinToString { "\"${last.minusDays(it.toLong())}\"" }
            return (ComputeJson.spend("""{"days":[$days]}""") as ComputeRead.Ok).value
        }
        val month = read(30)
        val week = read(7)
        assertEquals(R.string.compute_window_month, computeRecentWindowLabel(null))
        assertEquals(R.string.compute_window_month, computeRecentWindowLabel(month))
        assertEquals(R.string.compute_window_week, computeRecentWindowLabel(week))
        assertNull(computeAgentWindowLabel(ComputeWindow.RECENT, month, month))
        assertNull(computeAgentWindowLabel(ComputeWindow.RECENT, week, week))
        assertEquals(R.string.compute_by_agent_week, computeAgentWindowLabel(ComputeWindow.RECENT, month, week))
        assertEquals(R.string.compute_by_agent_month, computeAgentWindowLabel(ComputeWindow.RECENT, week, month))
        assertEquals(R.string.compute_by_agent_week, computeAgentWindowLabel(ComputeWindow.ALL, week, week))
        assertEquals(R.string.compute_by_agent_month, computeAgentWindowLabel(ComputeWindow.ALL, month, month))
    }

    @Test
    fun accountOpensTheBalanceScreenThroughTheSidecarGate() {
        val account = source("account/AccountSidecarRows.kt")
        assertTrue(account.contains("Sdk.SidecarAccountRowComputeBalance to page(R.string.account_compute_balance, Icons.Outlined.Toll, Route.ComputeBalance)"))
        assertTrue(account.contains("val open = { navigate(page.routeFor(guest)) }"))

        val nav = source("MainNavHost.kt")
        val balance = nav.substringAfter("composable<Route.ComputeBalance>(", "")
            .substringBefore("composable<Route.Team>(")
        assertTrue(Regex("""if\s*\(sidecarShell\)\s*\{\s*ComputeBalanceScreen\(""").containsMatchIn(balance))
        assertTrue(balance.contains("if (currentEntry === entry) navController.popBackStack()"))
    }

    @Test
    fun visibleScreenLoadsWithTheExistingEnrollmentAndOffersRetry() {
        val screen = source("bot/balance/ComputeBalanceScreen.kt")
        assertTrue(screen.contains("LifecycleResumeEffect(viewModel) {"))
        assertTrue(screen.contains("viewModel.setVisible(true)"))
        assertTrue(screen.contains("onPauseOrDispose { viewModel.setVisible(false) }"))
        // T7's card shows the balance part of its state, with Try again over the reads that failed
        assertTrue(screen.contains("ComputeBalanceCard(computeCardState(ui.account), onRetry = actions::retry, held = ui.account.heldAndPromo())"))
        assertTrue(screen.contains("override fun retry() = model.retry()"))
        val card = screen.substringAfter("private fun ComputeBalanceCard(", "")
            .substringBefore("private fun ComputeBalanceUnavailable(")
        assertTrue(card.contains("R.string.account_compute_balance"))
        assertTrue(card.contains("progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate"))
        assertTrue(card.contains("val hidden = Modifier.alpha(0f).clearAndSetSemantics {}"))
        assertTrue(card.contains("onRetry = onRetry.takeIf { failed }"))
        val failure = screen.substringAfter("private fun ComputeBalanceUnavailable(", "")
            .substringBefore("private fun ComputeBalanceFigures(")
        assertTrue(failure.contains("R.string.sidecar_state_unavailable"))
        assertTrue(failure.contains("enabled = onRetry != null"))
        assertTrue(failure.contains("R.string.try_again"))
        assertTrue(screen.contains("listOf(Long.MIN_VALUE, Long.MAX_VALUE, -1L, 1L)"))
        assertTrue(screen.contains("FlowRow("))
        assertTrue(screen.contains("sizingSamples.forEach { Text(it, style = style) }"))

        val viewModel = source("bot/balance/ComputeBalanceViewModel.kt")
        val worker = viewModel.substringAfter("withContext(Dispatchers.IO) {", "")
            .substringBefore("if (visible && sameTarget())")
        assertTrue(worker.contains("access.memberEnrollment(sidecar)"))
        assertTrue(worker.contains("loadComputeBalance("))
        assertTrue(worker.contains("enrollment.verifiedForRead()"))
        assertTrue(worker.contains("read = { sidecar.compute().balance() }"))
        assertTrue(viewModel.contains("result?.takeIf { it.enrollment.current }?.amounts"))
        assertTrue(viewModel.contains("model.finishRead(request, amounts)"))
    }

    private fun source(path: String): String {
        val modulePath = "src/main/java/com/bringyour/network/ui/$path"
        return listOf("", "app/", "app/app/").map { File(it + modulePath) }
            .first { it.isFile }.readText()
    }
}
