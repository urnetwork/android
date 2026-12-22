package com.bringyour.network.ui.account

import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.settings.AddAuthRefusal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Legacy guest networks (UPGRADE.md A4 and D8). A guest has no login method; the
 * jwt's guest_mode claim is cleared by every token refresh, so the server's
 * subscription-balance `guest` must still mark it. A guest pays first and adds a
 * sign-in after, where the server takes its payment; elsewhere the sign-in comes
 * first. Its conversion adds a sign-in method to the same network instead of
 * signing out.
 */
class GuestAccountTest {

    private class FakeSession : GuestConversionSession<String> {
        val calls = mutableListOf<String>()
        var addAuthError: String? = null

        override fun addAuth(args: String, onSuccess: () -> Unit, onError: (AddAuthRefusal) -> Unit) {
            calls += "addAuth:$args"
            addAuthError?.let { onError(AddAuthRefusal(it)) } ?: onSuccess()
        }

        override fun refreshJwt() { calls += "refreshJwt" }
        override fun logout() { calls += "logout" }
    }

    @Test
    fun refreshedLegacyGuestIsStillAGuest() {
        // the refreshed jwt parses, guest_mode is false, the server reports a guest
        val isGuest = GuestAccount.isGuest(guestModeClaim = false, serverGuest = true)
        assertTrue("refreshed legacy guest not detected", isGuest)
        assertEquals(LoginMode.Guest, GuestAccount.loginMode(jwtParsed = true, isGuest = isGuest))
        assertEquals(UpgradeEntry.AddSignInMethod, GuestAccount.upgradeEntry(isGuest = isGuest, guestCanPay = false))
    }

    @Test
    fun guestClaimStillCountsWithoutServerGuest() {
        val isGuest = GuestAccount.isGuest(guestModeClaim = true, serverGuest = false)
        assertTrue(isGuest)
        assertEquals(LoginMode.Guest, GuestAccount.loginMode(jwtParsed = true, isGuest = isGuest))
    }

    @Test
    fun networkWithALoginMethodReachesCheckout() {
        val isGuest = GuestAccount.isGuest(guestModeClaim = false, serverGuest = false)
        assertFalse(isGuest)
        assertEquals(LoginMode.Authenticated, GuestAccount.loginMode(jwtParsed = true, isGuest = isGuest))
        assertEquals(UpgradeEntry.Checkout, GuestAccount.upgradeEntry(isGuest = isGuest, guestCanPay = false))
    }

    /**
     * Buying never waits for the server to say whether the network is a guest:
     * the plans used to hide behind a spinner until the first balance read, and
     * a read that failed kept them away. An answer that arrives during a
     * purchase does not take the checkout away either.
     */
    @Test
    fun upgradeEntryNeverWaitsForTheGuestStatus() {
        // a refreshed legacy guest, or an account, before its first balance load
        val isGuest = GuestAccount.isGuest(guestModeClaim = false, serverGuest = false)
        assertFalse(GuestAccount.guestStatusKnown(guestModeClaim = false, serverGuestLoaded = false))
        assertEquals("the plans wait for the guest status", UpgradeEntry.Checkout, GuestAccount.upgradeEntry(isGuest = isGuest, guestCanPay = false))
        // the balance loaded: a guest adds a sign-in method, unless it is paying
        assertEquals(UpgradeEntry.AddSignInMethod, GuestAccount.upgradeEntry(isGuest = true, guestCanPay = false))
        assertEquals(UpgradeEntry.Checkout, GuestAccount.upgradeEntry(isGuest = true, guestCanPay = false, purchaseInProgress = true))

        val navHost = java.io.File("src/main/java/com/bringyour/network/ui/MainNavHost.kt").readText()
        val route = navHost.substringAfter("composable<Route.Upgrade>(").substringBefore("composable<Route.")
        assertTrue(route.contains("GuestAccount.upgradeEntry(isGuest = isGuestNetwork, guestCanPay = guestCanPay, purchaseInProgress = planViewModel.inProgress)"))
        assertEquals("only a guest leaves the route before the plans", 1, Regex("return@composable").findAll(route.substringBefore("paywallShown(")).count())
    }

    /**
     * "Pay first, sign-in after" (owner, 2026-12-22): a guest had to add a
     * sign-in before any payment. With a server that takes a guest's payment the
     * checkout opens, on every way to pay, and the sdk says when to ask for the
     * sign-in, which can be put off but comes back at the next start.
     */
    @Test
    fun aGuestPaysFirstWhereTheServerTakesItsPayment() {
        assertEquals(UpgradeEntry.Checkout, GuestAccount.upgradeEntry(isGuest = true, guestCanPay = true))
        // asked once: by the sdk, not by the rule for older servers as well
        assertFalse(GuestAccount.asksForSignIn(purchased = true, isGuest = true, guestCanPay = true))

        val viewModel = java.io.File("src/main/java/com/bringyour/network/ui/shared/viewmodels/SubscriptionBalanceViewModel.kt").readText()
        assertTrue(viewModel.contains("_guestCanPay.value = answer.guestCanPay"))
        assertTrue(viewModel.contains("private val _guestCanPay = MutableStateFlow(false)"))
        // a refusal as a guest asks for the sign-in, whatever the last balance said
        assertTrue(viewModel.substringAfter("fun guestSignInRequired() {").substringBefore("\n    }\n").contains("_guestCanPay.value = false"))
        assertTrue(viewModel.contains("_guestSignInAsked.value = state?.guestSignIn == Sdk.GuestSignInAfterPayment"))

        val navHost = java.io.File("src/main/java/com/bringyour/network/ui/MainNavHost.kt").readText()
        val ask = navHost.substringAfter("if (guestSignInAsked && !overlayShowing && !displayIntroFunnel) {").substringBefore("\n    }\n")
        assertTrue(ask.contains("navController.navigate(Route.GuestConversion)"))
        assertEquals("both ways out put it off until the next start", 2, Regex("putOffGuestSignIn\\(\\)").findAll(ask).count())
        val alert = java.io.File("src/main/java/com/bringyour/network/ui/account/GuestPaidSignInAlert.kt").readText()
        for (text in listOf("add_a_sign_in_method", "guest_paid_add_sign_in_body", "not_now")) {
            assertTrue(text, alert.contains("R.string.$text)"))
        }
        // an address added without its code opens on the code
        assertTrue(navHost.contains("codeUserAuth = subscriptionBalanceViewModel.guestSignInCodeUserAuth(accountViewModel.sdkNetworkUser())"))
    }

    /**
     * A Play purchase is paid before the server sees it and cannot be refused
     * (support inbox 7334), and nothing can sign back in to a guest network: one
     * that bought before the app knew it is a guest adds its sign-in method
     * right after the payment, whichever of the two is known first.
     */
    @Test
    fun aGuestThatBoughtAddsItsSignInMethodAfterwards() {
        assertTrue(GuestAccount.asksForSignIn(purchased = true, isGuest = true, guestCanPay = false))
        assertFalse(GuestAccount.asksForSignIn(purchased = true, isGuest = false, guestCanPay = false))
        assertFalse(GuestAccount.asksForSignIn(purchased = false, isGuest = true, guestCanPay = false))

        val navHost = java.io.File("src/main/java/com/bringyour/network/ui/MainNavHost.kt").readText()
        val ask = navHost.substringAfter("LaunchedEffect(purchasePaid, isGuestNetworkForIntro) {").substringBefore("\n    }\n")
        assertTrue(ask.contains("GuestAccount.asksForSignIn(purchased = purchasePaid, isGuest = isGuestNetworkForIntro, guestCanPay = guestCanPayAfterPurchase)"))
        assertTrue(ask.contains("navController.navigate(Route.GuestConversion)"))
        // credited, and paid with the credit still on its way
        for (paid in listOf("planViewModel.consumeUpgradeSuccessSequence(sequence)", "planViewModel.consumePurchaseReportDeferredSequence(sequence)")) {
            assertTrue(paid, navHost.substringAfter(paid).substringBefore("\n        }\n").contains("purchasePaid = true"))
        }
    }

    /**
     * Every Play billing launch, a purchase or the error dialog's Try again,
     * sends a network known to be a guest to its sign-in method first. The
     * activity is not constructible in a jvm test, so the source is read as text.
     */
    @Test
    fun playBillingLaunchesPastTheKnownGuestGate() {
        val activity = java.io.File("src/google/java/com/bringyour/network/MainActivity.kt").readText()
        val gate = activity.indexOf("GuestAccount.upgradeEntry(")
        val launch = activity.indexOf("launchBillingFlow(")
        assertTrue("the Play billing launch has no guest gate", 0 <= gate)
        assertTrue("the guest gate is not before the Play billing launch", gate < launch)
        assertFalse("the Play billing launch waits for the guest status", activity.contains("guestStatusKnown"))
    }

    @Test
    fun noJwtIsNotSignedIn() {
        assertEquals(LoginMode.Guest, GuestAccount.loginMode(jwtParsed = false, isGuest = false))
    }

    @Test
    fun conversionAddsASignInMethodAndNeverLogsOut() {
        val session = FakeSession()
        var added = false

        GuestConversion(session).addSignInMethod("user@example.com", { added = true }, { })

        assertTrue(added)
        // re-signed for the same network; never logged out to another one
        assertEquals(listOf("addAuth:user@example.com", "refreshJwt"), session.calls)
    }

    @Test
    fun failedAddAuthStaysOnTheGuestNetwork() {
        val session = FakeSession().apply { addAuthError = "Password must have at least 12 characters" }
        var error: String? = null

        GuestConversion(session).addSignInMethod("user@example.com", { }, { error = it.message })

        assertEquals("Password must have at least 12 characters", error)
        assertEquals(listOf("addAuth:user@example.com"), session.calls)
    }

    /**
     * The intro funnel opens by itself at startup, before the first balance
     * load. A refreshed guest has no guest_mode claim, so until the server's
     * `guest` loads it reads as an account: the funnel must wait for the guest
     * status instead of selling it a plan in that window.
     */
    @Test
    fun introFunnelWaitsForTheGuestStatus() {
        // a refreshed guest before the first balance load: no claim, nothing loaded
        val known = GuestAccount.guestStatusKnown(guestModeClaim = false, serverGuestLoaded = false)
        assertFalse("a jwt without the claim does not settle the guest status", known)
        assertEquals(
            "intro funnel shown before the guest status is known",
            IntroFunnel.Hide,
            GuestAccount.introFunnel(isPro = false, isGuest = false, guestStatusKnown = known, allowPrompt = true),
        )
        // the balance loaded: a guest stays hidden, an account is prompted
        assertEquals(
            IntroFunnel.Hide,
            GuestAccount.introFunnel(isPro = false, isGuest = true, guestStatusKnown = true, allowPrompt = true),
        )
        assertEquals(
            IntroFunnel.Show,
            GuestAccount.introFunnel(isPro = false, isGuest = false, guestStatusKnown = true, allowPrompt = true),
        )
        assertEquals(
            IntroFunnel.Unchanged,
            GuestAccount.introFunnel(isPro = false, isGuest = false, guestStatusKnown = true, allowPrompt = false),
        )
        assertEquals(
            IntroFunnel.Hide,
            GuestAccount.introFunnel(isPro = true, isGuest = false, guestStatusKnown = false, allowPrompt = true),
        )
    }

    @Test
    fun guestClaimSettlesTheGuestStatus() {
        assertTrue(GuestAccount.guestStatusKnown(guestModeClaim = true, serverGuestLoaded = false))
        assertTrue(GuestAccount.guestStatusKnown(guestModeClaim = false, serverGuestLoaded = true))
    }

    /**
     * The server refuses a payment sheet or a Solana payment intent for a guest
     * network with `guest_sign_in_required` (a refreshed guest the app has not
     * read the balance of yet). That leads to the add-sign-in sheet, not to a
     * payment error; every other refusal stays a payment error.
     */
    @Test
    fun guestSignInRequiredRefusalOpensTheAddSignInSheet() {
        assertEquals("guest_sign_in_required", GuestAccount.PURCHASE_ERROR_GUEST_SIGN_IN_REQUIRED)
        assertEquals(PurchaseRefusal.AddSignInMethod, GuestAccount.purchaseRefusal("guest_sign_in_required"))
    }

    @Test
    fun otherRefusalsArePaymentErrors() {
        // an older server sends no code; a refused plan or a configuration error has none
        assertEquals(PurchaseRefusal.PaymentError, GuestAccount.purchaseRefusal(null))
        assertEquals(PurchaseRefusal.PaymentError, GuestAccount.purchaseRefusal(""))
        // codes are exact, like the other server codes the app maps
        assertEquals(PurchaseRefusal.PaymentError, GuestAccount.purchaseRefusal("GUEST_SIGN_IN_REQUIRED"))
        assertEquals(PurchaseRefusal.PaymentError, GuestAccount.purchaseRefusal("verify_rate_limited"))
    }

    /**
     * Every purchase the server can refuse this way carries the refusal to the
     * guest state instead of the error line: the inline payment sheet (the dapp
     * flavors), the pay page (F-Droid) and the crypto invoice (every coin, on
     * the flavors that sell outside a store). The sdk results are
     * native gomobile classes, so the sources are read as text.
     */
    @Test
    fun everyRefusablePurchaseMapsTheCode() {
        fun read(path: String) = java.io.File("src/$path").readText()

        val sheetRequest = read("main/java/com/bringyour/network/ui/upgrade/StripeSheetRequest.kt")
        assertTrue(sheetRequest.contains("GuestAccount.purchaseRefusal(result.error.code)"))
        // the invoice start's refusal code, mapped the same way (CryptoPaymentTest checks the rule)
        val cryptoStart = read("cryptoPay/java/com/bringyour/network/ui/upgrade/CryptoPayment.kt")
        assertTrue(
            cryptoStart.contains("GuestAccount.purchaseRefusal(code) == PurchaseRefusal.AddSignInMethod -> CryptoStartRefusal.AddSignInMethod")
        )
        val cryptoInvoice = read("cryptoPay/java/com/bringyour/network/ui/upgrade/CryptoPayViewModel.kt")
        assertTrue(cryptoInvoice.contains("CryptoPayment.startRefusal(next.errorCode, next.errorMessage)"))

        for (path in listOf(
            "stripeSheet/java/com/bringyour/network/ui/upgrade/PlanPurchasers.kt",
            "webPay/java/com/bringyour/network/ui/upgrade/PlanPurchasers.kt",
        )) {
            val purchaser = read(path)
            val refused = purchaser.indexOf("if (refusal == PurchaseRefusal.AddSignInMethod) {")
            assertTrue("$path does not branch on the refusal", 0 <= refused)
            val signIn = purchaser.indexOf("subscriptionBalanceViewModel.guestSignInRequired()", refused)
            val error = purchaser.indexOf("planViewModel.setChangePlanError", refused)
            assertTrue("$path does not open the sign-in sheet", refused < signIn)
            assertTrue("$path shows the error for a guest", signIn < error)
        }
        // the invoice's host opens the add-sign-in sheet for it, above whatever surface started it
        val invoiceHost = read("cryptoPay/java/com/bringyour/network/ui/upgrade/PaymentMethodHooks.kt")
        assertTrue(
            invoiceHost.contains("CryptoStartRefusal.AddSignInMethod -> subscriptionBalanceViewModel.guestSignInRequired()")
        )
    }

    /**
     * An instant account is the server's seedphrase path (terms and no login
     * method). The server dropped guest_mode from network create with that
     * path and ignores it, so the app no longer sends guest_mode = true. The
     * sdk args are a native gomobile class, so the source is read as text.
     */
    @Test
    fun instantAccountIsNotCreatedAsAGuest() {
        val source = java.io.File(
            "src/main/java/com/bringyour/network/ui/login/CreateNetworkInstantViewModel.kt"
        ).readText()
        assertTrue("networkCreate call not found", source.contains("api.networkCreate(args)"))
        assertFalse("the instant account still sets guestMode = true", source.contains("guestMode = true"))
    }
}
