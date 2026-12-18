package com.bringyour.network.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner decision 8: no app-side timer on keyed calls, "Still working…" after
 * about 10 s, and leaving a screen neither cancels the call nor drops its
 * late answer. These read the wiring, which the native sdk keeps out of the
 * JVM tests:
 *
 * - a sign-up's created token is saved where the create answers, before any
 *   check that its screen still owns the sign-in (decision 10's store);
 * - the recovery phrase actions and the email change flow are the app's,
 *   not the screen's, so their answers outlive Settings and its sheet;
 * - each keyed call's spinner says it is still working.
 *
 * Reads the module's sources; no device.
 */
class LateAnswerWiringTest {

    private fun source(path: String) = File("src/main/java/com/bringyour/network/$path").readText()

    private fun between(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("missing: $start", 0 <= from)
        val to = source.indexOf(end, from + start.length)
        assertTrue("missing after $start: $end", 0 <= to)
        return source.substring(from, to)
    }

    @Test
    fun aCreatedAccountIsSavedBeforeItsScreenIsAsked() {
        val create = between(
            source("ui/login/LoginCreateNetwork.kt"),
            "request.api.networkCreate(args) { result, err ->",
            "app.dispatchLoginResult(request) {",
        )
        assertTrue(create.contains("app.pendingAccounts.created(byJwt, recoveryPhrase = false)"))

        val instant = between(
            source("ui/login/CreateNetworkInstantViewModel.kt"),
            "api.networkCreate(args) { result, err ->",
            "done(",
        )
        assertTrue(instant.contains(".pendingAccounts?.created(byJwt, recoveryPhrase = true)"))
    }

    @Test
    fun thePhraseAndTheEmailChangeAreTheAppsNotTheScreens() {
        val settings = source("ui/settings/SettingsViewModel.kt")
        assertTrue(settings.contains("(context.applicationContext as MainApplication).seedphraseActions"))
        assertFalse(settings.contains("SeedphraseActions(object"))
        assertFalse(source("ui/settings/AppSeedphraseSession.kt").contains("viewModelScope"))

        val sheet = source("ui/settings/EmailChangeSheet.kt")
        assertTrue(sheet.contains("flows?.open()"))
        assertTrue(sheet.contains("flows?.closed()"))

        val logout = between(source("MainApplication.kt"), "    fun logout() {", "\n    }\n")
        assertTrue(logout.contains("seedphraseActions.reset()"))
        assertTrue(logout.contains("emailChangeFlows.reset()"))
        assertTrue(logout.contains("pendingAccounts.signedOut()"))
    }

    @Test
    fun everyKeyedCallsSpinnerSaysItIsStillWorking() {
        for (path in listOf(
            "ui/login/LoginCreateNetwork.kt",
            "ui/login/CreateNetworkInstant.kt",
            "ui/login/FinishSigningIn.kt",
            "ui/settings/SettingsScreen.kt",
            "ui/settings/EmailChangeSheet.kt",
            "ui/wallet/WalletDisconnect.kt",
            "ui/account/ApiKeysScreen.kt",
        )) {
            assertTrue(path, source(path).contains("StillWorkingText(active = "))
        }
    }
}
