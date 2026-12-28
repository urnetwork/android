package com.bringyour.network.ui.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each of the sidecar's pages in Settings opens, and only in the five-tab shell. */
class SidecarSettingsWiringTest {
    private fun source(name: String) = listOf("", "app/", "app/app/")
        .map { File(it + "src/main/java/com/bringyour/network/ui/$name") }.first { it.isFile }.readText()

    private val nav = source("MainNavHost.kt")
    // Memory and Default mentor are the programs' own pages
    private val programs = source("bot/programs/ProgramsNavigation.kt")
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
        assertTrue(guest.substringBefore("return@composable").contains("GuestSettings("))
        assertTrue("the plan is read before the guest leaves", settings.indexOf("return@composable") < settings.indexOf("refreshSubscriptionState"))
    }

    @Test
    fun eachOpensItsPage() {
        for (setting in SidecarSetting.entries) {
            val route = Regex("SidecarSetting\\.${setting.name} -> (?:\\{\\s*)?navigate\\((?:if \\(signedIn\\) )?([\\w.]+)").find(open)
            assertTrue("$setting opens nothing", route != null)
            val name = route!!.groupValues[1]
            assertTrue("$setting has no page", nav.contains("composable<$name>(") || programs.contains("programsPage<$name> {"))
        }
    }
}
