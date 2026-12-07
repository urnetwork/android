package com.bringyour.network.ui.bot.balance

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ComputeBalanceWiringTest {
    @Test
    fun accountOpensTheBalanceScreenThroughTheSidecarGate() {
        val account = source("account/AccountSidecarRows.kt")
        assertTrue(account.contains("COMPUTE_BALANCE(Route.ComputeBalance, R.string.account_compute_balance,"))
        assertTrue(account.contains("onClick = { navigate(row.route) }"))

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
        assertTrue(screen.contains("SkeletonGroup { ComputeBalanceFigures(amounts = null) }"))
        assertTrue(screen.contains("R.string.load_failed"))
        assertTrue(screen.contains("URButton(onClick = viewModel::retry)"))
        assertTrue(screen.contains("R.string.try_again"))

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
