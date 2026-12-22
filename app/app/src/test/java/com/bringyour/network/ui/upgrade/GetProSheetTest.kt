package com.bringyour.network.ui.upgrade

import com.bringyour.network.R
import com.bringyour.network.ui.components.proBenefitsId
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Get Pro surfaces as the owner set them for the next app build
 * (mmm/reports/Converting free users to UR Pro.md, "Next app build"): no
 * "Best value" pill and no "Save 33%" on any plan card; what UR Pro adds on
 * every Get Pro screen, in the Settings popup's words; the plan rows offer Pro
 * as "Get Pro", not "Change"; and the device list's Get Pro, about SOCKS,
 * WireGuard and OpenVPN, reports the proxy_protocol gate. Read from the
 * module's sources; no device.
 */
class GetProSheetTest {

    private val flavors = listOf("google", "ungoogle", "solana_dapp", "ethos_dapp")

    private fun srcRoot(): File {
        val root = listOf("", "app/", "app/app/")
            .map { File(it + "src") }
            .firstOrNull { File(it, "main").isDirectory }
        assertNotNull("src not found", root)
        return root!!
    }

    private fun source(path: String): String {
        val file = File(srcRoot(), path)
        assertTrue("$path not found", file.isFile)
        return file.readText()
    }

    /** The text of [source] from [start] up to the next [end]. */
    private fun between(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("missing $start", 0 <= from)
        val to = source.indexOf(end, from)
        assertTrue("missing after $start: $end", 0 <= to)
        return source.substring(from, to)
    }

    // the app's Kotlin and Java, its test source sets left out
    private fun appSources(): Map<String, String> {
        val sources = mutableMapOf<String, String>()
        srcRoot().listFiles()!!
            .filter { it.isDirectory && !it.name.contains("test", ignoreCase = true) }
            .forEach { set ->
                set.walkTopDown()
                    .filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
                    .forEach { sources[it.relativeTo(srcRoot()).path] = it.readText() }
            }
        return sources
    }

    @Test
    fun noPlanCardCarriesABadgeOrASaving() {
        val sources = appSources()
        assertTrue(sources.keys.any { it.endsWith("ui/upgrade/PlanCards.kt") })
        for ((path, text) in sources) {
            assertFalse(path, text.contains("R.string.plan_save_percent"))
            assertFalse(path, text.contains("R.string.best_value"))
            assertFalse(path, text.contains("BestValuePill"))
        }
        // the yearly card leads with the billed price; the per-month figure is its sub-line
        val cards = source("main/java/com/bringyour/network/ui/upgrade/PlanCards.kt")
        val yearly = between(cards, "private fun YearlyCardLines(", "\n}\n")
        val billed = yearly.indexOf("R.string.plan_price_per_year")
        val perMonth = yearly.indexOf("R.string.plan_monthly_equivalent_line")
        assertTrue(yearly, 0 <= billed && billed < perMonth)
    }

    @Test
    fun everyGetProScreenSaysWhatProAdds() {
        val header = source("main/java/com/bringyour/network/ui/components/UpgradeScreenHeader.kt")
        val benefits = between(header, "if (waitForRefresh == null && showsBenefits) {", "\n        }\n")
        assertTrue(benefits, benefits.contains("proBenefits(),"))
        // the Settings popup says it in the same words
        val settings = source("main/java/com/bringyour/network/ui/settings/SettingsScreen.kt")
        assertTrue(settings.contains("proBenefits(),"))
        assertFalse(settings.contains("R.string.pro_benefits_tooltip"))
        // the sentence of before until the server reports hosted proxies as part of Pro
        assertEquals(R.string.pro_benefits_tooltip, proBenefitsId(hostedProxiesPartOfPro = false))
        assertEquals(R.string.pro_benefits_with_extension, proBenefitsId(hostedProxiesPartOfPro = true))
        assertTrue(header.contains("stringResource(id = proBenefitsId(hostedProxies.partOfPro))"))
        // a blocked connect keeps its out-of-data words
        assertTrue(header.contains("stringResource(id = R.string.out_of_data_free_body)"))

        for (flavor in flavors) {
            val screen = source("$flavor/java/com/bringyour/network/ui/upgrade/UpgradeScreen.kt")
            assertTrue(flavor, screen.contains("UpgradeScreenHeader("))
        }
        // Play: only where Play sells; its notice in place of the plans is as built
        val play = source("google/java/com/bringyour/network/ui/upgrade/UpgradeScreen.kt")
        assertTrue(play.contains("UpgradeScreenHeader(showsBenefits = storePaywall == Sdk.StorePaywallSell)"))
        for (flavor in flavors - "google") {
            val screen = source("$flavor/java/com/bringyour/network/ui/upgrade/UpgradeScreen.kt")
            assertFalse(flavor, screen.contains("showsBenefits = false"))
        }
    }

    @Test
    fun thePlanRowsOfferGetPro() {
        val rows = flavors.map { "$it/java/com/bringyour/network/ui/account/AccountRootSubscription.kt" } +
            "main/java/com/bringyour/network/ui/settings/SettingsScreen.kt"
        for (path in rows) {
            val text = source(path)
            val sells = Regex("""if \(shownPlan\.sellsPro(?: && ![A-Za-z]+)?\) \{\n\s*// the free plan's plan row[^\n]*\n\s*Text\(\n\s*stringResource\(id = R\.string\.get_pro\),""")
            assertEquals(path, 1, sells.findAll(text).count())
            assertFalse(path, text.contains("R.string.change)"))
        }
    }

    @Test
    fun theDeviceListsGetProIsTheProxyProtocolGate() {
        val list = source("main/java/com/bringyour/network/ui/account/ManageDevicesScreen.kt")
        assertTrue(list.contains("navigateToUpgrade(Sdk.PaywallEntryPointFeatureGate, Sdk.PaywallFeatureProxyProtocol)"))
        assertFalse(list.contains("Sdk.PaywallFeatureClientLimit"))
        // its only Get Pro is the Pro features notice's
        assertEquals(1, Regex("""ManageDevicesProFeaturesNotice\(prompt = ui\.proFeaturesPrompt, onUpgrade = onUpgrade\)""").findAll(list).count())
        // the main screen's notices: the device limit and the Pro features
        assertTrue(
            source("main/java/com/bringyour/network/ui/connect/ClientLimitNotice.kt")
                .contains("navigateToUpgrade(Sdk.PaywallEntryPointFeatureGate, Sdk.PaywallFeatureClientLimit)")
        )
        assertTrue(
            source("main/java/com/bringyour/network/ui/connect/ProFeaturesNotice.kt")
                .contains("navigateToUpgrade(Sdk.PaywallEntryPointFeatureGate, Sdk.PaywallFeatureProxyProtocol)")
        )
    }
}
