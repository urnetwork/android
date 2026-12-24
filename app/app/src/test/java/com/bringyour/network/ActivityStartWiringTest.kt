package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app's own starts that run after a wait, as wired into the app, read
 * from the sources: the activities and the tile need a device, which these
 * JVM tests do not have; what the guard does is ActivityStartTest's. Since
 * the startup restores the device off the main thread (A3c), the quick
 * connect trampoline, the Quick Settings tile and the sign-in screen act once
 * it has, and a connect once its balance is in, by when the user may have
 * left; the system may then refuse the start of the app's own screen. Each
 * start goes through ActivityStart, which takes the refusal for an answer,
 * as the sign-in screen's start from a sign-out does (C14, Play crash-448e7f34).
 */
class ActivityStartWiringTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        private fun source(path: String) = moduleFile(path).readText()

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }

        // the lines of `source` that start a screen themselves, comments aside
        private fun bareStarts(source: String): List<String> =
            source.lines()
                .map { it.trim() }
                .filter { !it.startsWith("//") && !it.startsWith("*") }
                .filter { it.contains("startActivity(") || it.contains("startActivityAndCollapse(") }

        private const val NETWORK = "src/main/java/com/bringyour/network/"

        // the sign-in screen of every flavor (play, github, solana_dapp, ethos_dapp)
        private val LOGIN_ACTIVITIES = listOf("google", "ungoogle", "solana_dapp", "ethos_dapp")
            .map { "src/$it/java/com/bringyour/network/LoginActivity.kt" }
    }

    @Test
    fun theTrampolineHandsTheUserToTheAppOnlyThroughTheGuard() {
        val trampoline = source(NETWORK + "QuickConnectActivity.kt")
        // its two hand-offs, a widget's open and a request that needs the
        // app, started the app bare
        assertEquals("the trampoline starts a screen outside the guard", listOf<String>(), bareStarts(trampoline))

        val open = between(trampoline, "    private fun openApp() {", "\n    }\n")
        assertTrue(open, open.contains("ActivityStart.handOff(\n            this,\n            QuickConnect.launchAppIntent(this),\n"))
        assertTrue(open, open.contains("ActivityStart.logRefusal("))
        val request = between(trampoline, "    private fun handleRequest(app: MainApplication) {", "\n    }\n")
        val widgetOpen = between(request, "        if (action == ACTION_OPEN) {", "\n        }\n")
        assertTrue(widgetOpen, widgetOpen.contains("openApp()\n            return"))
        val onResult = between(request, "        val onResult: (QuickConnect.Result) -> Unit = { result ->", "\n        }\n")
        assertTrue(onResult, onResult.contains("openApp()"))
        // the hand-off finishes the trampoline: no finish of its own before it
        assertTrue(onResult, onResult.contains("} else {\n                finish()\n            }"))
    }

    @Test
    fun theTileOpensTheAppOnlyThroughTheGuard() {
        val tile = source(NETWORK + "QuickConnectTileService.kt")
        val open = between(tile, "    private fun openApp() {", "\n    }\n")
        val guard = open.indexOf("ActivityStart.start(launch, ActivityStart.logRefusal(\"the app's start from the tile\")) { intent ->")
        assertTrue("the tile opens the app outside the guard: $open", 0 <= guard)
        // both of its starts, the pending intent's from API 34 and its own before
        val starts = bareStarts(tile)
        assertEquals(listOf("startActivityAndCollapse(pending)", "startActivityAndCollapse(intent)"), starts)
        for (start in starts) {
            assertTrue("$start is outside the guard", guard < open.indexOf(start))
        }
    }

    @Test
    fun everyFlavorsSignInScreenStartsTheMainScreenOnlyThroughTheGuard() {
        for (path in LOGIN_ACTIVITIES) {
            val login = source(path)
            // after the startup's wait (its link and the signed-in hand-over)
            // or a sign-in's, each of which started the main screen bare
            assertEquals("$path starts a screen outside the guard", listOf<String>(), bareStarts(login))
            val navigate = between(login, "    fun navigateToMain() {", "\n    }\n")
            assertTrue(
                "$path: $navigate",
                navigate.contains("OpenMainScreens.showOrStart(this, Intent(this, MainActivity::class.java), ::mainScreenRefused)"),
            )
            // the wallet connect return, the upgrade's return and the link's
            // start hand off; the welcome's start keeps its transition
            // hand over to the open main screen, or start the first
            val browserReturn = "OpenMainScreens.showOrStart(this@LoginActivity, intent, ::mainScreenRefused, browserReturn = true)"
            for (returned in listOf("forwardWalletConnectToMain(uri: Uri) {", "upgradeSubscriptionSuccessStartMain() {")) {
                val body = between(login, "    private fun $returned", "\n    }\n")
                assertTrue("$path: $body", body.contains(browserReturn))
            }
            val link = between(login, "    private fun setLinksAndStartMain(", "\n    }\n")
            assertTrue("$path: $link", link.contains("OpenMainScreens.showOrStart(this@LoginActivity, intent, ::mainScreenRefused)"))
            assertEquals(path, 0, login.split("ActivityStart.handOff(").size - 1)
            assertEquals(path, 1, login.split("ActivityStart.start(this@LoginActivity, intent, ::mainScreenRefused)").size - 1)
        }
    }

    // the open main screen takes from a link what one just created reads
    // from its start
    @Test
    fun everyFlavorsMainScreenTakesALinkWhileItIsOpen() {
        for (path in LOGIN_ACTIVITIES.map { it.replace("LoginActivity", "MainActivity") }) {
            val main = source(path)
            assertTrue(path, between(main, "    override fun onCreate(", "\n    }\n").contains(
                "OpenMainScreens.opened(this) { handedOver ->\n            takeLink(handedOver)\n            confirmUpgrade(handedOver)\n"))
            assertTrue(path, between(main, "    private fun createWithApplicationState(", "\n    }\n").contains("        takeLink(intent)\n"))
            assertTrue(path, between(main, "    private fun startWithApplicationState(", "\n    }\n").contains("        confirmUpgrade(intent)"))
            val take = between(main, "    private fun takeLink(intent: Intent) {", "\n    }\n")
            assertTrue(path, take.contains("MainLink.from(intent)?.let { link = it }"))
            // a screen made again reads its first start again: nothing in it counts twice
            for (once in listOf("SnWalletConnectExtras.ADDRESS", "SnWalletConnectExtras.ERROR")) {
                assertTrue("$path $once", take.contains("intent.removeExtra($once)"))
            }
            assertTrue(path, between(main, "    private fun confirmUpgrade(intent: Intent) {", "\n    }\n")
                .contains("intent.removeExtra(\"UPGRADE_SUBSCRIPTION_SUCCESS\")"))
        }
    }

    @Test
    fun everyFlavorsLinkShowsTheOpenMainScreen() {
        for (path in LOGIN_ACTIVITIES) {
            val start = between(source(path), "    private fun setLinksAndStartMain(", "\n    }\n")
            val shown = start.indexOf("if (targetUrl == null && defaultLocation == null && OpenMainScreens.show(this)) {\n            return\n")
            assertTrue("$path starts a second main screen: $start", 0 <= shown && shown < start.indexOf("Intent("))
            val main = between(source(path.replace("LoginActivity", "MainActivity")), "    override fun onCreate(", "\n    }\n")
            assertTrue(path, main.contains("super.onCreate(savedInstanceState)\n        OpenMainScreens.opened(this)\n"))
        }
    }

    @Test
    fun theLinkReturnsBringTheMainScreenBackOnlyThroughTheGuard() {
        for ((path, forward) in listOf(
            "src/main/java/com/bringyour/network/ui/settings/AddAuthMethods.kt" to
                "private fun returnToAddSheet(activity: android.app.Activity, mainActivity: Class<*>) {",
            "src/main/java/com/bringyour/network/ui/wallet/Top200SignFlow.kt" to
                "fun forwardTop200SignLink(activity: Activity, bindingParameter: String?, mainActivity: Class<*>) {",
            "src/main/java/com/bringyour/network/ui/wallet/SnConsent.kt" to
                "fun forwardSnConsentReturn(activity: Activity, consentReturn: SnConsentReturn, mainActivity: Class<*>) {",
            "src/main/java/com/bringyour/network/ui/wallet/Top200Wallet.kt" to
                "fun forwardTop200WalletReturn(activity: Activity, walletReturn: SnConsentReturn, mainActivity: Class<*>) {",
        )) {
            val body = between(source(path), forward, "\n}\n")
            assertEquals("$path brings the main screen back outside the guard", listOf<String>(), bareStarts(body))
            assertTrue("$path: $body", body.contains("ActivityStart.handOff("))
            assertTrue("$path: $body", body.contains("ActivityStart.logRefusal("))
        }
    }
}
