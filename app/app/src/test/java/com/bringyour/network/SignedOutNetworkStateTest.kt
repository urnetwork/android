package com.bringyour.network

import com.bringyour.network.ui.account.name.NameReturns
import com.bringyour.network.ui.login.BrowserSignInProvider
import com.bringyour.network.ui.login.BrowserSignInStore
import com.bringyour.network.ui.login.PendingBrowserSignIn
import com.bringyour.network.ui.login.PendingSsoOAuth
import com.bringyour.network.ui.login.SSO_OAUTH_PURPOSE_ADD
import com.bringyour.network.ui.login.SSO_OAUTH_PURPOSE_LOGIN
import com.bringyour.network.ui.login.SsoOAuthAttempts
import com.bringyour.network.ui.login.SsoOAuthReturn
import com.bringyour.network.ui.login.SsoOAuthReturnRoute
import com.bringyour.network.ui.login.SsoOAuthStore
import com.bringyour.network.ui.login.SsoProvider
import com.bringyour.network.ui.login.ssoOAuthReturnRoute
import com.bringyour.network.ui.settings.BittensorAddReturn
import com.bringyour.network.ui.settings.BittensorAddSignInReturns
import com.bringyour.network.ui.settings.BrowserAddReturn
import com.bringyour.network.ui.settings.BrowserAddSignInReturns
import com.bringyour.network.ui.settings.SsoAddOutcome
import com.bringyour.network.ui.settings.SsoAddReturn
import com.bringyour.network.ui.settings.SsoAddSignInReturns
import com.bringyour.network.ui.settings.ssoAddOutcome
import com.bringyour.network.ui.shared.viewmodels.PendingSolanaPayment
import com.bringyour.network.ui.shared.viewmodels.PendingSolanaPaymentStore
import com.bringyour.network.ui.wallet.BittensorBridgeReturn
import com.bringyour.network.ui.wallet.BittensorBridgeReturns
import com.bringyour.network.ui.wallet.BittensorProofOutcome
import com.bringyour.network.ui.wallet.BittensorProofSession
import com.bringyour.network.ui.wallet.BittensorWallets
import com.bringyour.network.ui.wallet.SnConsentReturn
import com.bringyour.network.ui.wallet.SnConsentReturns
import com.bringyour.network.ui.wallet.Top200WalletReturns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Each network starts fresh (owner decision 2026-10-05): a sign-out clears
 * what the network signing out left outside the sdk's local state, so a late
 * browser return, a waiting wallet session or a pending payment of network A
 * never reaches network B signed in next. Stores and sessions are in memory;
 * no clock, network or browser.
 */
class SignedOutNetworkStateTest {

    private class MemoryStore : SsoOAuthStore {
        var pending: PendingSsoOAuth? = null
        override fun load(): PendingSsoOAuth? = pending
        override fun save(pending: PendingSsoOAuth) {
            this.pending = pending
        }
        override fun clear() {
            pending = null
        }
    }

    // the sdk's Microsoft or X attempt as the app keeps it, here as opaque text
    private class MemoryBrowserStore : BrowserSignInStore {
        var pending: PendingBrowserSignIn? = null
        override fun load(): PendingBrowserSignIn? = pending
        override fun save(pending: PendingBrowserSignIn) {
            this.pending = pending
        }
        override fun clear() {
            pending = null
        }
    }

    private class MemoryPrefs : PendingSolanaPaymentStore.Prefs {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putStrings(values: Map<String, String?>) {
            values.forEach { (key, value) ->
                if (value == null) this.values.remove(key) else this.values[key] = value
            }
        }
    }

    private class WaitingBridgeSession(override val purpose: String) : BittensorProofSession {
        override val walletId: String = BittensorWallets.WALLET_CONNECT
        override val message: String = "Sign in to URnetwork\nChallenge: synthetic"
        override val transport: String = BittensorWallets.TRANSPORT_BROWSER_BRIDGE
        override fun handleSignature(address: String, signature: String, nowMillis: Long): BittensorProofOutcome =
            BittensorProofOutcome.Refused("wrong_transport")
    }

    private fun attempts(store: MemoryStore): SsoOAuthAttempts {
        var next = 0
        return SsoOAuthAttempts(store, { 5_000L }) {
            next += 1
            "token-$next"
        }
    }

    private fun clear(
        ssoAttempts: List<SsoOAuthAttempts>,
        payments: PendingSolanaPaymentStore,
        bridgeReturns: BittensorBridgeReturns,
        browserSignIns: List<BrowserSignInStore> = listOf(),
    ) = clearSignedOutNetworkState(ssoAttempts, browserSignIns, payments, bridgeReturns)

    // network A started adding a sign-in method in the browser and signed out
    // before the return came back: the return no longer names an add attempt,
    // so it goes to the login, which refuses it, and the add sheet of network
    // B, signed in next, finds nothing to add
    @Test
    fun aSignOutEndsTheBrowserAttemptsTheNetworkStarted() {
        val appleStore = MemoryStore()
        val googleStore = MemoryStore()
        val apple = attempts(appleStore)
        val google = attempts(googleStore)
        val add = apple.begin(SSO_OAUTH_PURPOSE_ADD)
        val login = google.begin(SSO_OAUTH_PURPOSE_LOGIN)
        assertEquals(SsoOAuthReturnRoute.ADD_SIGN_IN, ssoOAuthReturnRoute(apple, add.state))
        // a Microsoft account being added and an X sign-in under way: the sdk's
        // attempts, each kept with its purpose in its own store
        val microsoft = MemoryBrowserStore()
        microsoft.save(PendingBrowserSignIn(encodedAttempt = "synthetic-microsoft-attempt", purpose = SSO_OAUTH_PURPOSE_ADD))
        val x = MemoryBrowserStore()
        x.save(PendingBrowserSignIn(encodedAttempt = "synthetic-x-attempt", purpose = SSO_OAUTH_PURPOSE_LOGIN))

        clear(listOf(apple, google), PendingSolanaPaymentStore(MemoryPrefs()), BittensorBridgeReturns(), listOf(microsoft, x))

        assertNull(appleStore.pending)
        assertNull(googleStore.pending)
        assertNull(microsoft.load())
        assertNull(x.load())
        assertNull(google.purposeOf(login.state))
        assertEquals(SsoOAuthReturnRoute.LOGIN, ssoOAuthReturnRoute(apple, add.state))
        val lateReturn = SsoOAuthReturn(state = add.state, idToken = "synthetic.id.token", error = null)
        assertEquals(SsoAddOutcome.Stray, ssoAddOutcome(SsoProvider.APPLE, apple, lateReturn) { add.nonce })
    }

    // returns already handed to the add sheet, and the Bittensor wallet session
    // still waiting for its bridge (an add or a payout wallet connect), go too
    @Test
    fun aSignOutDropsTheReturnsAndTheWalletSessionWaitingForTheNetwork() {
        SsoAddSignInReturns.deliver(
            SsoAddReturn(SsoProvider.GOOGLE, SsoOAuthReturn(state = "state-a", idToken = "synthetic", error = null))
        )
        BittensorAddSignInReturns.deliver(BittensorAddReturn.Failed(code = "synthetic", detail = null))
        BrowserAddSignInReturns.deliver(
            BrowserAddReturn(BrowserSignInProvider.X, "ur://oauth/x?state=synthetic&id_token=synthetic")
        )
        NameReturns.deliver("ur://oauth/x-name?state=synthetic")
        val bridgeReturns = BittensorBridgeReturns()
        bridgeReturns.begin(WaitingBridgeSession(BittensorWallets.PURPOSE_CONNECT))
        assertTrue(bridgeReturns.waiting)

        clear(listOf(), PendingSolanaPaymentStore(MemoryPrefs()), bridgeReturns)

        assertNull(SsoAddSignInReturns.take())
        assertNull(BrowserAddSignInReturns.take())
        assertNull(BittensorAddSignInReturns.take())
        assertNull(NameReturns.take())
        assertFalse(bridgeReturns.waiting)
        assertEquals(
            BittensorBridgeReturn.Ignored,
            bridgeReturns.take("ur://bittensor-sign-message?state=late", 6_000L),
        )
    }

    // a payout consent network A signed, its bridge return waiting for the
    // Earnings screen, never reaches network B's screen (CONSENT.md 4)
    @Test
    fun aSignOutDropsTheConsentReturnWaitingForTheEarningsScreen() {
        SnConsentReturns.deliver(SnConsentReturn.Expired)

        clear(listOf(), PendingSolanaPaymentStore(MemoryPrefs()), BittensorBridgeReturns())

        assertNull(SnConsentReturns.take())
    }

    // nor the approval of network A's Top 200 spot
    @Test
    fun aSignOutDropsTheWalletReturnWaitingForTheTop200Screen() {
        Top200WalletReturns.deliver(SnConsentReturn.Expired)

        clear(listOf(), PendingSolanaPaymentStore(MemoryPrefs()), BittensorBridgeReturns())

        assertNull(Top200WalletReturns.take())
    }

    // a Solana payment network A left waiting for its check is not checked, or
    // announced, under network B
    @Test
    fun aSignOutDropsThePendingPayment() {
        val prefs = MemoryPrefs()
        val payments = PendingSolanaPaymentStore(prefs) { 10_000L }
        payments.save(PendingSolanaPayment(reference = "reference-a", plan = "monthly", amountUsd = 5.0, createdAtMillis = 9_000L))
        assertEquals("reference-a", payments.load()?.reference)

        clear(listOf(), payments, BittensorBridgeReturns())

        assertNull(payments.load())
        assertTrue(prefs.values.isEmpty())
    }

    // every sign-out path (the account menu, the account switch, a deleted
    // account, the sdk's auth logout) runs logoutInternal, which clears this
    // ahead of the sdk's local state logout, and resets the plan the start
    // connect gate reads
    @Test
    fun logoutClearsTheNetworksStateBeforeTheLocalLogout() {
        val source = java.io.File("src/main/java/com/bringyour/network/MainApplication.kt").readText()
        val start = source.indexOf("private fun logoutInternal() {")
        assertTrue(start >= 0)
        val body = source.substring(start, source.indexOf("\n    }\n", start))
        val needles = listOf(
            "stop()",
            "uiIsPro = false",
            "uiPollingSubscriptionBalance = false",
            "clearSignedOutNetworkState(",
            "SsoProvider.entries.map { ssoOAuthAttempts(this, it) }",
            "BrowserSignInProvider.entries.map { browserSignInStore(this, it) }",
            "pendingSolanaPaymentStore(this)",
            "BittensorBridgeReturns.shared",
            "asyncLocalState?.localState?.logout()",
            "api?.byJwt = null",
        )
        var from = 0
        for (needle in needles) {
            val at = body.indexOf(needle, from)
            assertTrue("logoutInternal does not run `$needle` in order", at >= 0)
            from = at + needle.length
        }
    }
}
