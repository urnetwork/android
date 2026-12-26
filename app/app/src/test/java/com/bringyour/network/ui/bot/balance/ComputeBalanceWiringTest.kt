package com.bringyour.network.ui.bot.balance

import com.bringyour.network.ui.upgrade.PastDueRenewal
import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComputeBalanceWiringTest {
    @Test
    fun accountOpensTheBalanceScreenThroughTheSidecarGate() {
        val account = source("account/AccountSidecarRows.kt")
        assertTrue(account.contains("Sdk.SidecarAccountRowComputeBalance to page(R.string.account_compute_balance, Icons.Outlined.Toll, Route.ComputeBalance)"))
        assertTrue(account.contains("val open = { navigate(page.routeFor(guest)) }"))

        val nav = source("MainNavHost.kt")
        val balance = nav.substringAfter("composable<Route.ComputeBalance>(", "")
            .substringBefore("composable<Route.Team>(")
        assertTrue(Regex("""if\s*\(sidecarShell\)\s*\{\s*BalanceScreen\(""").containsMatchIn(balance))
        assertTrue(balance.contains("if (currentEntry === entry) navController.popBackStack()"))
    }

    /** Account's row reads the balance itself, for the member it was asked for. */
    @Test
    fun theAccountRowReadsWithTheExistingEnrollment() {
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

    /** Every amount, date and outcome of a refund is the controller's: the page asks with the revision it shows. */
    @Test
    fun aRefundIsTheControllers() {
        val viewModel = source("bot/balance/BalanceViewModel.kt")
        for (act in listOf("openRefund(key)", "sendRefund(revision)", "closeRefund()")) assertTrue(act, viewModel.contains("= act { $act }"))
        val screen = source("bot/balance/BalanceScreen.kt")
        assertTrue(screen.contains("actions.sendRefund(refund.revision)"))
        assertTrue(screen.contains("onDismiss = actions::closeRefund"))
    }

    /** Pay as you go is the plans' controller's: what is sent has the revision on the screen, and no build is told apart here. */
    @Test
    fun payAsYouGoIsTheControllers() {
        val viewModel = source("bot/balance/PlansViewModel.kt")
        assertTrue(viewModel.contains("override fun openPaygo() = ask { openPaygo() }"))
        val acts = listOf("closePaygo()", "askPaygo(kind)", "setPaygoLimit(limitId, text)", "sendPaygo(revision)", "openPaygoWeb()", "openBilling()")
        for (act in acts) assertTrue(act, viewModel.contains("= act { $act }"))
        val page = source("bot/balance/Paygo.kt")
        assertEquals(2, Regex("""actions\.sendPaygo\(ask\.revision\)""").findAll(page).count())
        for (own in listOf("BuildConfig", "Distribution", "http")) assertFalse(own, page.contains(own))
        // an amount that outlives the controller would be shown while the service's own is sent
        assertFalse("an amount is saved", page.contains("rememberSaveable"))
    }

    /** ur.io's subscription page opens signed in, as Account opens it, and no other page gets the code. */
    @Test
    fun onlyTheSubscriptionPageOpensSignedIn() {
        val host = source("bot/balance/PlanHost.kt")
        assertTrue(host.contains("if (url != Sdk.SidecarComputeWebSubscriptionUrl) return openPayment(context, url)"))
        assertEquals(1, Regex("openUpdatePayment").findAll(host).count())
        for (page in listOf(host, source("account/team/TeamPlanScreen.kt"))) {
            assertTrue(page.contains("override fun openPage(url: String): Boolean = openPlanPage(context, balance, url)"))
        }
        assertEquals(PastDueRenewal.MANAGE_SUBSCRIPTION_URL, Sdk.SidecarComputeWebSubscriptionUrl)
    }

    /** "Add credit" at a call that nobody could pay opens the balance, in a session here and in one elsewhere. */
    @Test
    fun aCallThatNobodyCouldPayOpensTheBalance() {
        assertTrue(source("bot/run/BotRunConnected.kt").contains("BotRunRequestCard(it, calls, openKey = routes.key, openBalance = routes.balance)"))
        assertTrue(source("bot/run/BotRunNavigation.kt").contains("balance = { navigate(Route.BotBalance) }"))
        assertTrue(source("bot/sessions/BotSessionsNavigation.kt").contains("openBalance = { navController.navigate(Route.BotBalance) }"))
    }

    private fun source(path: String): String {
        val modulePath = "src/main/java/com/bringyour/network/ui/$path"
        return listOf("", "app/", "app/app/").map { File(it + modulePath) }
            .first { it.isFile }.readText()
    }
}
