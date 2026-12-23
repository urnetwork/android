package com.bringyour.network.ui.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each of the sidecar's pages in Settings opens, and only in the five-tab shell. */
class SidecarSettingsWiringTest {
    private val nav = listOf("", "app/", "app/app/")
        .map { File(it + "src/main/java/com/bringyour/network/ui/MainNavHost.kt") }.first { it.isFile }.readText()
    private val open = nav.substringAfter("private fun NavController.openSidecarSetting(").substringBefore("\n}\n")

    @Test
    fun theyAreOfferedInTheFiveTabShellAlone() {
        val links = nav.substringAfter("val sidecarSettings = if (sidecarShell) {").substringBefore("} else {")
        assertTrue(links.contains("SidecarSettingsLinks(shell.settingsRows)"))
    }

    @Test
    fun aGuestsSettingsReadNothingOfAnAccount() {
        val settings = nav.substringAfter("composable<Route.Settings>(").substringBefore("composable<")
        val guest = settings.substringAfter("sidecarSettings != null && accountViewModel.loginMode == LoginMode.Guest) {")
        assertTrue(guest.substringBefore("return@composable").contains("GuestSettingsScreen("))
        assertTrue("the plan is read before the guest leaves", settings.indexOf("return@composable") < settings.indexOf("refreshSubscriptionState"))
    }

    @Test
    fun eachOpensItsPage() {
        for (setting in SidecarSetting.entries) {
            val route = Regex("SidecarSetting\\.${setting.name} -> (?:\\{\\s*)?navigate\\((?:if \\(signedIn\\) )?([\\w.]+)").find(open)
            assertTrue("$setting opens nothing", route != null)
            val page = nav.substringAfter("composable<${route!!.groupValues[1]}>(", "").substringBefore("composable<")
            assertTrue("$setting has no page", page.isNotEmpty())
        }
    }
}
