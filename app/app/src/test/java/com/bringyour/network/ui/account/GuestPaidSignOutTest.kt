package com.bringyour.network.ui.account

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A sign out that would lose what a guest paid for asks first (owner,
 * 2026-12-22), wherever the user asks for it: the account menu, this session on
 * the Sessions screen, and the switch to another account. Only Sign out anyway
 * signs out. The gate runs on the JVM; the screens' use of it is read from the
 * module's sources.
 */
class GuestPaidSignOutTest {

    private fun code(path: String): String =
        File("src/main/java/com/bringyour/network/$path").readText()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .joinToString("\n") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }

    @Test
    fun aSignOutThatLosesNothingRunsAtOnce() {
        var signedOut = 0
        val gate = GuestPaidSignOutGate(asks = { false })
        gate.signOut { signedOut += 1 }
        assertEquals(1, signedOut)
        assertNull(gate.pending)
    }

    @Test
    fun onlySignOutAnywaySignsOutAGuestThatHasPaid() {
        var signedOut = 0
        var paid = true
        val gate = GuestPaidSignOutGate(asks = { paid })
        gate.signOut { signedOut += 1 }
        assertEquals(0, signedOut)
        assertNotNull(gate.pending)

        // closed: still signed in, and the next sign out asks again
        gate.close()
        assertNull(gate.pending)
        assertEquals(0, signedOut)
        gate.signOut { signedOut += 1 }
        assertNotNull(gate.pending)

        gate.confirm()
        assertEquals(1, signedOut)
        assertNull(gate.pending)
        // once
        gate.confirm()
        assertEquals(1, signedOut)

        // a sign-in was added since
        paid = false
        gate.signOut { signedOut += 1 }
        assertEquals(2, signedOut)
    }

    @Test
    fun everySignOutTheUserAsksForGoesThroughTheGate() {
        val menu = code("ui/components/AccountSwitcher.kt")
        val menuSignOut = menu.substringAfter("onSignOut = {\n                        isOverlayVisible = false")
        assertTrue(menuSignOut.trimStart().startsWith("signOut()"))
        assertTrue(menu.substringAfter("internal fun rememberAppSignOut(").contains("    return {\n        guestPaidGate.signOut {\n"))
        assertTrue(menu.contains("GuestPaidSignOutAlert(guestPaidGate)"))

        val sessions = code("ui/account/SessionsScreen.kt")
        assertTrue(sessions.contains("if (target is SessionsConfirmation.SignOut && target.row.current) {\n                guestPaidGate.signOut(viewModel::confirm)"))
        assertTrue(sessions.contains("GuestPaidSignOutAlert(guestPaidGate, onStay = viewModel::dismissConfirmation)"))
        assertTrue(sessions.contains("confirmation = viewModel.confirmation.takeIf { guestPaidGate.pending == null },"))

        val switch = code("ui/login/SwitchAccountScreen.kt")
        assertTrue(switch.contains("onClick = { guestPaidGate.signOut(onAccept) }"))
        assertTrue(switch.contains("paidWithoutSignIn = result.paidWithoutSignIn"))
        assertTrue(switch.contains("GuestPaidSignOutAlert(guestPaidGate, addSignIn = onDecline)"))
    }

    @Test
    fun theSdkDecidesAndTheFirstButtonOpensTheSignIn() {
        val host = code("ui/MainNavHost.kt")
        val provided = host.substringAfter("GuestPaidSignOut(\n").substringBefore("MainNavContent(")
        assertTrue(provided, provided.contains("asks = subscriptionBalanceViewModel::asksBeforeSignOut,"))
        assertTrue(provided, provided.contains("subscriptionBalanceViewModel.putOffGuestSignIn()"))
        assertTrue(provided, provided.contains("navController.navigate(Route.GuestConversion)"))
        assertTrue(provided, provided.contains("CompositionLocalProvider(LocalGuestPaidSignOut provides guestPaidSignOut,"))
        assertTrue(
            code("ui/shared/viewmodels/SubscriptionBalanceViewModel.kt")
                .contains("fun asksBeforeSignOut(): Boolean = stateTracker?.asksBeforeSignOut() ?: false")
        )
    }

    /** Buying asks for the account's own sign-in, which signs out: a guest who paid is asked there too, and the payout key's question outlives the one before it. */
    @Test
    fun theSignOutBeforeAPaymentAsksTheSame() {
        val host = code("ui/MainNavHost.kt")
        assertTrue(host.contains("CompositionLocalProvider(LocalGuestPaidSignOut provides guestPaidSignOut, LocalReportName provides reportName) { PlanSheetHost("))
        val sheets = code("ui/bot/balance/PlanHost.kt")
        val signOut = sheets.indexOf("\n    val signOut = rememberAppSignOut()\n")
        assertTrue(signOut in 0 until sheets.indexOf("plans.asksAccount?.let {"))
        assertFalse(sheets.substringAfter("plans.asksAccount?.let {").contains("rememberAppSignOut"))
    }
}
