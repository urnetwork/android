package com.bringyour.network.ui.bot.balance

import com.bringyour.network.ui.kit.kitShown
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The owner's rule, read from the sources: wherever the app shows the transfer balance bar, the compute balance bar is
 * under it and opens Compute balance (T7).
 */
class ComputeBarWiringTest {
    private val root = listOf("", "app/", "app/app/").map { File(it + "src/main/java/com/bringyour/network") }.first { it.isDirectory }

    // without comments, which may name what they explain
    private fun code(path: String): String = File(root, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.replace(Regex("""(^|\s)//.*$"""), "") }

    private fun users(call: String): Set<String> = root.walkTopDown().filter { it.extension == "kt" }
        .map { it.relativeTo(root).path }.filter { Regex("""(?<!fun )\b$call\(""").containsMatchIn(code(it)) }.toSet()

    /** The bar is the transfer bar's own part, so a new place of that one has both: only its tap is the place's. */
    @Test
    fun everyTransferBalanceBarHasIt() {
        val usage = code("ui/components/UsageBar.kt")
        val bar = usage.indexOf("LocalComputeBar.current?.let { ComputeBar(it.ui, onOpen = it.open) }")
        assertTrue(0 <= bar)
        assertTrue(usage.indexOf("R.string.daily_data_balance_label") < bar && bar < usage.indexOf("if (!showReferrals)"))

        val screens = users("UsageBar") - "ui/components/UsageBar.kt"
        assertEquals(
            setOf("ui/account/AccountScreen.kt", "ui/connect/ConnectActions.kt", "ui/introduction/IntroductionUsageBar.kt"), screens,
        )
    }

    /** From the main screens and from the introduction, which it lies over, so that Back leads to where the tap was. */
    @Test
    fun aTapOpensTheComputeBalanceOverItsScreen() {
        val nav = code("ui/MainNavHost.kt")
        val main = nav.substringAfter("val computeBarPlace = ").substringBefore("MainNavContent(")
        assertTrue(main.contains("ComputeBarPlace(bar) { navController.navigate(Route.ComputeBalance) { launchSingleTop = true } }"))
        assertTrue(main.contains("LocalComputeBar provides computeBarPlace"))
        // each T7 of the main screens has Storage to open, and the introduction's has none
        assertEquals(
            2,
            Regex(Regex.escape("BalanceScreen(onBack = { navController.popBackStack() }, openStorage = { navController.navigate(Route.Storage) })"))
                .findAll(nav).count(),
        )

        val introduction = nav.substringAfter("composable<IntroRoute.IntroductionUsageBar>").substringBefore("composable<IntroRoute.IntroductionSettings>")
        assertTrue(introduction.contains("introNavController.navigate(IntroRoute.IntroductionComputeBalance) { launchSingleTop = true }"))
        assertTrue(introduction.contains("planSheets { BalanceScreen(onBack = { introNavController.popBackStack() }) }"))
    }

    @Test
    fun everyWidgetWithTheBalanceHasIt() {
        assertEquals(
            setOf(
                "widgets/render/BalanceBarRenderer.kt", "widgets/DashboardWidget.kt", "widgets/OverviewWidget.kt",
                "ui/components/widgets/QuickConnectAndWidgets.kt",
            ),
            users("BalanceBarRenderer.render") + "widgets/render/BalanceBarRenderer.kt",
        )
        val dashboard = code("widgets/DashboardWidget.kt")
        // both of its layouts that have the one have the other
        assertEquals(1, Regex("""ComputeBalanceBar\(entry, entry\.compute, """).findAll(dashboard).count())
        assertEquals(1, Regex("""entry\.compute\?\.let \{ ComputeBalanceBar\(entry, it, """).findAll(dashboard).count())
        assertTrue(dashboard.contains(".clickable(openApp(context, entry, QuickConnectActivity.ROUTE_COMPUTE_BALANCE))"))
        assertTrue(code("widgets/OverviewWidget.kt").contains("openApp(context, entry, QuickConnectActivity.ROUTE_COMPUTE_BALANCE)"))
        assertTrue(code("ui/components/widgets/QuickConnectAndWidgets.kt").contains("entry.compute?.let { PreviewComputeBar(it) }"))

        val tapped = code("ui/MainNavHost.kt").substringAfter("QuickConnectActivity.ROUTE_COMPUTE_BALANCE) {").substringBefore("return@LaunchedEffect")
        assertTrue(tapped.contains("navController.navigate(Route.ComputeBalance)"))
    }

    /** The storage the plan includes is used before the balance: first in the bar, in its legend, in what is said, in the widgets and on T7. */
    @Test
    fun theIncludedStorageComesFirst() {
        fun inOrder(text: String, vararg parts: String) {
            val at = parts.map { text.indexOf(it) }
            assertTrue("$at", at.all { 0 <= it } && at == at.sorted())
        }
        val bar = code("ui/components/ComputeBar.kt")
        inOrder(
            bar.substringAfter("internal fun ComputeBarParts("),
            "ui.storageUsedPoints to", "ui.storageLeftPoints to", "ui.usedPoints to", "ui.setAsidePoints to", "ui.availablePoints to",
            "R.string.compute_storage_included", "R.string.used_data_key", "R.string.compute_reserved", "R.string.available_data_key",
        )
        inOrder(code("widgets/render/BalanceBarRenderer.kt").substringAfter("compute: WidgetComputeSnapshot"),
            "compute.storageUsedPoints", "compute.storageLeftPoints", "compute.usedPoints", "compute.setAsidePoints", "compute.availablePoints")
        inOrder(code("ui/bot/balance/BalanceScreen.kt").substringAfter("group(\"balance\")"), "BalanceParts(it, openStorage)", "ui.balanceNanoUsd")
        assertTrue(code("widgets/DashboardWidget.kt").contains("computeBarSpoken(context, locale, bar)"))
    }

    /** One controller for the process: a bar asks for nothing by itself. */
    @Test
    fun allBarsDrawOneReading() {
        val opened = root.walkTopDown().filter { it.extension == "kt" && it.readText().contains("openSidecarComputeBarViewController(") }
        assertEquals(listOf("ComputeBarHost.kt"), opened.map { it.name }.toList())
        assertFalse(code("ui/bot/balance/ComputeBarHost.kt").contains("delay("))
    }

    /** The page and its payments open without a Sidecar on this phone, over the account's sign-in. */
    @Test
    fun thePageNeedsNoSidecar() {
        assertTrue(code("ui/bot/balance/BalanceViewModel.kt").contains("api.openSidecarComputeViewController()"))
        assertTrue(code("ui/bot/balance/PlansViewModel.kt").contains("api.openSidecarComputePlansViewController()"))
    }

    @Test
    fun theCreditsRowIsNotForEveryRole() {
        for ((state, shows) in mapOf("loading" to true, "content" to true, "empty" to true, "failed" to true, "not_allowed" to false, "unavailable" to false)) {
            assertEquals(state, shows, hasCredits(kitShown(state, "", false)))
        }
    }
}
