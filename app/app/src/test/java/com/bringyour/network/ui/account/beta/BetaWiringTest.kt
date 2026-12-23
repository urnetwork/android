package com.bringyour.network.ui.account.beta

import com.bringyour.network.BuildConfig
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beta as wired into the app, read from the sources: the test-channel
 * switch is off unless the release step turns it on, only the Play flavor
 * can, and only BetaChannel reads it (QD-1902; Q15); nothing outside
 * ui/account/beta draws a beta string; the plan read feeds the decision and
 * the gate follows it (Q1); nothing in the beta deletes anything (Q19).
 */
class BetaWiringTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.exists() }
            assertNotNull("$path not found", file)
            return file!!
        }

        private const val SOURCE_DIR = "src/main/java/com/bringyour/network"

        private fun source(path: String) = moduleFile("$SOURCE_DIR/$path").readText()

        private fun mainSources(): List<File> = moduleFile(SOURCE_DIR).walkTopDown()
            .filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
            .toList()

        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }
    }

    @Test
    fun theSwitchIsOffUnlessTheReleaseStepTurnsItOnAndOnlyPlayHasIt() {
        val gradle = moduleFile("build.gradle").readText()
        // absent, the property reads false: every production build as today
        assertTrue(gradle.contains("(project.findProperty('urnetworkBetaTestChannel') ?: 'false').toString()"))
        assertTrue(gradle.contains("if (!(urnetworkBetaTestChannel in ['true', 'false'])) {"))
        val fields = Regex("""buildConfigField "boolean", "URNETWORK_BETA_TEST_CHANNEL", (\S+)""")
            .findAll(gradle).map { it.groupValues[1] }.toList()
        // one per flavor: github, play, solana_dapp, ethos_dapp
        assertEquals(4, fields.size)
        assertEquals(listOf("urnetworkBetaTestChannel"), fields.filter { it != "'false'" })
        val flavors = gradle.substringAfter("productFlavors {")
        val play = between(flavors, "play {", "solana_dapp {")
        assertTrue(play.contains("""buildConfigField "boolean", "URNETWORK_BETA_TEST_CHANNEL", urnetworkBetaTestChannel"""))
    }

    @Test
    fun aBuildOtherThanPlayNeverHasTheSwitch() {
        if (BuildConfig.FLAVOR != "play") {
            assertFalse(BuildConfig.URNETWORK_BETA_TEST_CHANNEL)
        }
    }

    @Test
    fun theDeveloperSwitchCannotBypassBetaAdmission() {
        assertEquals(BuildConfig.DEBUG && !BuildConfig.URNETWORK_BETA_TEST_CHANNEL, BetaChannel.developerShellAllowed)
    }

    @Test
    fun onlyBetaChannelReadsTheSwitch() {
        val readers = mainSources().filter { it.readText().contains("URNETWORK_BETA_TEST_CHANNEL") }
        assertEquals(listOf("BetaAccess.kt"), readers.map { it.name })
        assertTrue(source("ui/account/beta/BetaAccess.kt").contains("get() = BuildConfig.URNETWORK_BETA_TEST_CHANNEL"))
    }

    @Test
    fun theBetasStringsAreDrawnOnlyInItsOwnScreens() {
        val beta = moduleFile("$SOURCE_DIR/ui/account/beta").canonicalFile
        val outside = mainSources()
            .filter { !it.canonicalPath.startsWith(beta.path + File.separator) }
            .filter { Regex("""R\.string\.beta_""").containsMatchIn(it.readText()) }
        assertEquals(emptyList<String>(), outside.map { it.name })
    }

    @Test
    fun thePlanReadFeedsTheDecisionAndTheGateFollowsIt() {
        val balance = source("ui/shared/viewmodels/SubscriptionBalanceViewModel.kt")
        val dispatch = between(balance, "val fetchSubscriptionBalance:", "api.subscriptionBalanceForStorefront(")
        assertTrue(dispatch.contains("val betaRead = betaAccess.beginPlanRead()"))
        assertTrue(balance.contains("if (betaRead != null && device === deviceManager.device)"))
        assertTrue(balance.contains("betaRead(SdkBetaSdk.earlyAccessFromPlan(result,"))
        val nav = source("ui/MainNavViewModel.kt")
        assertTrue(nav.contains("val betaPreview: StateFlow<Boolean> = betaAccess.status"))
        val access = source("ui/account/beta/BetaAccess.kt")
        assertTrue(access.contains("gate.setBetaMember(status.value.member, isCurrent)"))
        // the gate's only beta opener
        val setters = mainSources().filter { it.readText().contains(".setBetaMember(") }
        assertEquals(listOf("BetaAccess.kt"), setters.map { it.name })
    }

    @Test
    fun theHostFencesTheGateBeforeHandingOverTheCurrentAccount() {
        val sdk = source("ui/account/beta/SdkBetaSdk.kt")
        assertTrue(sdk.contains("sidecarHost.betaSignIn.collect { owner ->"))
        assertEquals(3, sdk.split("signIn?.binding?.api()").size - 1)
        assertFalse(sdk.contains("deviceManager.device"))
        val host = source("sidecar/SdkSidecarHost.kt")
        assertTrue(host.contains("teamSignIns.changes.collect { updateAccount() }"))
        assertTrue(host.contains("generation == deviceManager.deviceGeneration"))
        assertTrue(host.contains("current?.device === account.device && account.isSameSignIn(current)"))
        assertTrue(host.contains("if (auth.accountSignInRequired) return null"))
        val update = between(host, "private fun updateAccount() {", "\n    }\n")
        val check = update.indexOf("gate.refreshBetaMember()")
        val gate = update.indexOf("lifecycle.setGateOpen(gate.open.value)")
        val handover = update.indexOf("lifecycle.setAccount(account)")
        assertTrue(0 <= check && check < gate && gate < handover)
    }

    @Test
    fun theTabsAccountRowAndScreensAreWired() {
        val host = source("ui/MainNavHost.kt")
        assertTrue(host.contains("TopLevelTabs.forGate(sidecarShell, betaPreview).forEach { screen ->"))
        val burner = between(host, "composable<Route.BetaBurner>(", "composable<Route.BetaBot>(")
        assertTrue(burner.contains("area = BetaArea.BURNER,"))
        val bot = between(host, "composable<Route.BetaBot>(", "composable<Route.GuestConversion>")
        assertTrue(bot.contains("area = BetaArea.BOT,"))
        val accountGraph = between(host, "navigation<Route.AccountContainer>(", "object NavigationAnimations")
        val screen = between(accountGraph, "composable<Route.Beta>(", "composable<Route.AccountLeaderboard>(")
        assertTrue(screen.contains("BetaScreen("))
        // Send feedback: the existing support channel (spec §6)
        assertTrue(screen.contains("openSupport = openSupport,"))
        assertTrue(host.contains("betaRow = betaCardUi != BetaCardUi.Hidden,"))
        val account = source("ui/account/AccountScreen.kt")
        assertTrue(between(account, "if (betaRow) {", "}").contains("AccountBetaRow("))
        // the preview's Account carries the Leaderboard its bar has no tab for: the sdk's list is that row alone
        assertTrue(host.contains("accountRowsViewModel.shown(preview = !sidecarShell, beta = betaCardUi != BetaCardUi.Hidden)"))
    }

    @Test
    fun theFourEventsGoOutWithSurfaceBuild() {
        val sdk = source("ui/account/beta/SdkBetaSdk.kt")
        assertTrue(sdk.contains("Sdk.newEarlyAccessCardShownEvent(program, Sdk.EarlyAccessSurfaceBuild)"))
        assertTrue(sdk.contains("Sdk.newEarlyAccessRequestedEvent(program, Sdk.EarlyAccessSurfaceBuild)"))
        assertTrue(sdk.contains("Sdk.newEarlyAccessLeftEvent("))
        assertTrue(sdk.contains("Sdk.newEarlyAccessLinkTappedEvent(program, event.platform)"))
        assertEquals(4, Regex("""Sdk\.newEarlyAccess\w+Event\(""").findAll(sdk).count())
    }

    @Test
    fun nothingInTheBetaDeletesAnything() {
        // leaving closes the gate, and the host keeps its state at a close
        // (SidecarLifecycle): no file, key or preference goes (Q19)
        val beta = moduleFile("$SOURCE_DIR/ui/account/beta")
        val deleting = Regex("""\.delete\(|deleteRecursively|deleteDirectory|\.clear\(\)|\.remove\(|wipe|clearState""")
        val found = beta.walkTopDown().filter { it.isFile }.filter { deleting.containsMatchIn(it.readText()) }.toList()
        assertEquals(emptyList<String>(), found.map { it.name })
    }
}
