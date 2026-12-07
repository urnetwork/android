package com.bringyour.network.ui.settings

import com.bringyour.network.BuildConfig
import com.bringyour.network.ui.login.GOOGLE_OAUTH_WEB_CLIENT_ID
import com.bringyour.network.ui.login.SSO_OAUTH_PURPOSE_ADD
import com.bringyour.network.ui.login.SSO_OAUTH_PURPOSE_LOGIN
import com.bringyour.network.ui.login.SsoOAuthAttempts
import com.bringyour.network.ui.login.SsoOAuthReturnRoute
import com.bringyour.network.ui.login.SsoOAuthStore
import com.bringyour.network.ui.login.SsoOAuthTake
import com.bringyour.network.ui.login.PendingSsoOAuth
import com.bringyour.network.ui.login.SsoLoginOutcome
import com.bringyour.network.ui.login.SsoOAuthReturn
import com.bringyour.network.ui.login.SsoProvider
import com.bringyour.network.ui.login.SsoSignInMethod
import com.bringyour.network.ui.login.googleOAuthAuthorizeUrl
import com.bringyour.network.ui.login.ssoBuildSignInMethods
import com.bringyour.network.ui.login.ssoLoginOutcome
import com.bringyour.network.ui.login.ssoSignInMethods
import com.bringyour.network.ui.login.ssoOAuthReturnProvider
import com.bringyour.network.ui.login.ssoOAuthReturnRoute
import com.bringyour.network.ui.wallet.BittensorBridgeReturns
import com.bringyour.network.ui.wallet.BittensorProof
import com.bringyour.network.ui.wallet.BittensorProofFlow
import com.bringyour.network.ui.wallet.BittensorProofOutcome
import com.bringyour.network.ui.wallet.BittensorProofRoute
import com.bringyour.network.ui.wallet.BittensorProofSession
import com.bringyour.network.ui.wallet.BittensorReturnAction
import com.bringyour.network.ui.wallet.BittensorWallets
import com.bringyour.network.ui.wallet.bittensorReturnAction
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The add sign-in method sheet offers the same options on every app (ur.io
 * AddSignInSheet, apple AddAuthSheetMethods): the sign-in screen's single
 * sign-on stack, Google, Apple, Microsoft and X in that order, then a Solana or
 * Bittensor wallet, and an email or phone. Android offered Google, a Solana
 * wallet and email only, and the github build (no Play services) neither
 * Apple nor Google, on its login or in the sheet; it now signs in with both
 * through the browser, and every build with Microsoft and X through the sdk's
 * browser flow. A provider shows only when the api completes it: on
 * 2026-12-06 the sheet offered Microsoft while the api had no Microsoft
 * client. Adding must never sign in: an Apple or Google return started by the
 * sheet is not taken by the login, and a Bittensor proof signed to add is
 * never a sign-in proof. Stores, clocks and tokens are injected.
 */
class AddSignInOptionsTest {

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

    private class Tokens {
        var next = 0
        fun token(): String {
            next += 1
            return "token-$next"
        }
    }

    private fun attempts(store: MemoryStore, nowMillis: Long = 5_000L): SsoOAuthAttempts {
        val tokens = Tokens()
        return SsoOAuthAttempts(store, { nowMillis }, tokens::token)
    }

    private val alice = "5GrwvaEF5zXb26Fz9rcQpDWS57CtERHpNehXCPcNoHGKutQY"
    private val message = "Sign in to URnetwork\nChallenge: abc\nTimestamp: 1757340000"
    private val signature = "0x" + "ab".repeat(64)

    private fun proof(purpose: String) = BittensorProof(BittensorWallets.TALISMAN, purpose, alice, message, signature)

    @Test
    fun theSheetOffersTheStackInItsOrderThenAWalletAndAnEmail() {
        assertEquals(
            listOf(AddAuthMethod.GOOGLE, AddAuthMethod.APPLE, AddAuthMethod.MICROSOFT, AddAuthMethod.X, AddAuthMethod.WALLET, AddAuthMethod.EMAIL),
            addAuthMethods(listOf(SsoSignInMethod.GOOGLE, SsoSignInMethod.APPLE, SsoSignInMethod.MICROSOFT, SsoSignInMethod.X)),
        )
        // a build that offers no single sign-on
        assertEquals(listOf(AddAuthMethod.WALLET, AddAuthMethod.EMAIL), addAuthMethods(listOf()))
    }

    // the api's list gates the sheet as it gates the sign-in screen: the
    // default list (before the api answers, when it cannot be read, and from
    // an api that predates the list) has no Microsoft and no X
    @Test
    fun theSheetHidesMicrosoftAndXWhenTheApiDoesNotListThem() {
        val defaultStack = ssoSignInMethods(listOf(Sdk.SignInMethodGoogle, Sdk.SignInMethodApple))
        assertEquals(
            listOf(AddAuthMethod.GOOGLE, AddAuthMethod.APPLE, AddAuthMethod.WALLET, AddAuthMethod.EMAIL),
            addAuthMethods(defaultStack),
        )
        // an api with an X client and no Microsoft one
        assertEquals(
            listOf(AddAuthMethod.GOOGLE, AddAuthMethod.APPLE, AddAuthMethod.X, AddAuthMethod.WALLET, AddAuthMethod.EMAIL),
            addAuthMethods(ssoSignInMethods(listOf(Sdk.SignInMethodGoogle, Sdk.SignInMethodApple, Sdk.SignInMethodX))),
        )
        // an api with Microsoft and without X
        assertEquals(
            listOf(AddAuthMethod.GOOGLE, AddAuthMethod.APPLE, AddAuthMethod.MICROSOFT, AddAuthMethod.WALLET, AddAuthMethod.EMAIL),
            addAuthMethods(ssoSignInMethods(listOf(Sdk.SignInMethodGoogle, Sdk.SignInMethodApple, Sdk.SignInMethodMicrosoft))),
        )
    }

    // runs per flavor (testGithubDebugUnitTest is the build without Play
    // services): every build runs the four providers (SignInStack's build
    // list), so only the api's list hides one, on the sign-in screen and in the
    // sheet alike
    @Test
    fun thisBuildRunsEverySingleSignOnProviderInTheStacksOrder() {
        assertEquals(
            listOf(Sdk.SignInMethodGoogle, Sdk.SignInMethodApple, Sdk.SignInMethodMicrosoft, Sdk.SignInMethodX),
            ssoBuildSignInMethods(BuildConfig.BRINGYOUR_BUNDLE_SSO_GOOGLE),
        )
        assertEquals(listOf<String>(), ssoBuildSignInMethods(false))
    }

    @Test
    fun xAddsWithoutACodeLikeTheOtherProviders() {
        assertFalse(AddedSignInMethod.X.needsVerification)
        assertFalse(AddedSignInMethod.MICROSOFT.needsVerification)
    }

    @Test
    fun googleSignsInThroughTheApiCallbackWithTheWebClient() {
        val url = googleOAuthAuthorizeUrl("https://api.example/", "state-1", "nonce-1")
        assertTrue(url, url.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"))
        // the web client the server accepts as an audience (no Android client, no Play services)
        assertTrue(url, url.contains("client_id=$GOOGLE_OAUTH_WEB_CLIENT_ID&"))
        assertTrue(url, url.contains("redirect_uri=https%3A%2F%2Fapi.example%2Fauth%2Fgoogle%2Fcallback&"))
        // the code flow: the callback exchanges the code for the identity token
        assertTrue(url, url.contains("&response_type=code&"))
        assertTrue(url, url.contains("&scope=openid%20email%20profile&"))
        assertTrue(url, url.contains("&state=state-1&"))
        assertTrue(url, url.contains("&nonce=nonce-1&"))
    }

    @Test
    fun theCallbackReturnsAreToldApartByPath() {
        assertEquals(SsoProvider.GOOGLE, ssoOAuthReturnProvider("ur", "oauth", "/google"))
        assertEquals(SsoProvider.APPLE, ssoOAuthReturnProvider("ur", "oauth", "/apple"))
        assertNull(ssoOAuthReturnProvider("ur", "oauth", "/other"))
        assertNull(ssoOAuthReturnProvider("ur", "bittensor-sign-message", "/google"))
        assertNull(ssoOAuthReturnProvider("https", "oauth", "/google"))
    }

    @Test
    fun anAddStartedGoogleReturnIsAddedAndNeverSignsIn() {
        val store = MemoryStore()
        val attempts = attempts(store)
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_ADD)
        val googleReturn = SsoOAuthReturn(pending.state, "google-id-token", null)

        assertEquals(SsoOAuthReturnRoute.ADD_SIGN_IN, ssoOAuthReturnRoute(attempts, pending.state))
        // the login refuses it and leaves it for the sheet
        assertEquals(SsoLoginOutcome.NoAttempt, ssoLoginOutcome(SsoProvider.GOOGLE, attempts, googleReturn) { pending.nonce })
        assertNotNull(store.pending)

        assertEquals(
            SsoAddOutcome.Add(AddSsoAuth("google-id-token", "google")),
            ssoAddOutcome(SsoProvider.GOOGLE, attempts, googleReturn) { pending.nonce },
        )
        assertNull(store.pending)
    }

    @Test
    fun aLoginGoogleReturnSignsInAndIsNotTheSheets() {
        val store = MemoryStore()
        val attempts = attempts(store)
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_LOGIN)
        val googleReturn = SsoOAuthReturn(pending.state, "google-id-token", null)

        assertEquals(SsoOAuthReturnRoute.LOGIN, ssoOAuthReturnRoute(attempts, pending.state))
        assertEquals(SsoAddOutcome.Stray, ssoAddOutcome(SsoProvider.GOOGLE, attempts, googleReturn) { pending.nonce })
        assertEquals(
            SsoLoginOutcome.SignIn("google-id-token", "google"),
            ssoLoginOutcome(SsoProvider.GOOGLE, attempts, googleReturn) { pending.nonce },
        )
        // consumed once: a replayed return signs no one in
        assertEquals(SsoLoginOutcome.NoAttempt, ssoLoginOutcome(SsoProvider.GOOGLE, attempts, googleReturn) { pending.nonce })
    }

    @Test
    fun aGoogleLoginReturnMustCarryTheAttemptsNonce() {
        val store = MemoryStore()
        val attempts = attempts(store)
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_LOGIN)
        assertEquals(
            SsoLoginOutcome.Failed(null),
            ssoLoginOutcome(SsoProvider.GOOGLE, attempts, SsoOAuthReturn(pending.state, "other-token", null)) { "other-nonce" },
        )
        val cancelled = attempts.begin(SSO_OAUTH_PURPOSE_LOGIN)
        assertEquals(
            SsoLoginOutcome.Failed("access_denied"),
            ssoLoginOutcome(SsoProvider.GOOGLE, attempts, SsoOAuthReturn(cancelled.state, null, "access_denied")) { cancelled.nonce },
        )
    }

    @Test
    fun theWalletOptionOffersSolanaAndBittensor() {
        assertEquals(listOf(AddAuthWalletChain.SOLANA, AddAuthWalletChain.BITTENSOR), addAuthWalletChains)
    }

    @Test
    fun aBittensorProofSignedToAddIsAddedAsATaoWallet() {
        assertEquals("add", BittensorWallets.PURPOSE_ADD)
        val auth = bittensorAddWalletAuth(proof(BittensorWallets.PURPOSE_ADD))
        assertEquals(AddWalletAuth(blockchain = "TAO", publicKey = alice, message = message, signature = signature), auth)
    }

    @Test
    fun aSignInOrConnectProofIsNeverAdded() {
        for (purpose in listOf(BittensorWallets.PURPOSE_LOGIN, BittensorWallets.PURPOSE_CREATE, BittensorWallets.PURPOSE_CONNECT)) {
            assertNull(purpose, bittensorAddWalletAuth(proof(purpose)))
        }
    }

    @Test
    fun anAddStartedAppleReturnIsNotTakenByTheLogin() {
        val store = MemoryStore()
        val attempts = attempts(store)
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_ADD)

        assertEquals(SsoOAuthReturnRoute.ADD_SIGN_IN, ssoOAuthReturnRoute(attempts, pending.state))
        // the login refuses it and leaves it for the sheet
        assertEquals(SsoOAuthTake.NotThisAttempt, attempts.take(pending.state, SSO_OAUTH_PURPOSE_LOGIN))
        assertNotNull(store.pending)

        val outcome = ssoAddOutcome(SsoProvider.APPLE, attempts, SsoOAuthReturn(pending.state, "apple-id-token", null)) { pending.nonce }
        assertEquals(SsoAddOutcome.Add(AddSsoAuth("apple-id-token", "apple")), outcome)
        // consumed once
        assertNull(store.pending)
        assertEquals(
            SsoAddOutcome.Stray,
            ssoAddOutcome(SsoProvider.APPLE, attempts, SsoOAuthReturn(pending.state, "apple-id-token", null)) { pending.nonce },
        )
    }

    @Test
    fun aLoginAppleReturnIsNotTakenByTheSheet() {
        val store = MemoryStore()
        val attempts = attempts(store)
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_LOGIN)

        assertEquals(SsoOAuthReturnRoute.LOGIN, ssoOAuthReturnRoute(attempts, pending.state))
        assertEquals(
            SsoAddOutcome.Stray,
            ssoAddOutcome(SsoProvider.APPLE, attempts, SsoOAuthReturn(pending.state, "apple-id-token", null)) { pending.nonce },
        )
        // still the login's
        assertEquals(pending.nonce, (attempts.take(pending.state, SSO_OAUTH_PURPOSE_LOGIN) as SsoOAuthTake.Taken).pending.nonce)
    }

    @Test
    fun anAppleAddReturnMustCarryTheAttemptsNonce() {
        val store = MemoryStore()
        val attempts = attempts(store)
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_ADD)
        assertEquals(
            SsoAddOutcome.Failed(null),
            ssoAddOutcome(SsoProvider.APPLE, attempts, SsoOAuthReturn(pending.state, "other-token", null)) { "other-nonce" },
        )

        val cancelled = attempts.begin(SSO_OAUTH_PURPOSE_ADD)
        assertEquals(
            SsoAddOutcome.Failed("user_cancelled_authorize"),
            ssoAddOutcome(SsoProvider.APPLE, attempts, SsoOAuthReturn(cancelled.state, null, "user_cancelled_authorize")) { cancelled.nonce },
        )
    }

    @Test
    fun anUnknownStateRoutesToTheLoginWhichRefusesIt() {
        val store = MemoryStore()
        val attempts = attempts(store)
        attempts.begin(SSO_OAUTH_PURPOSE_ADD)
        assertEquals(SsoOAuthReturnRoute.LOGIN, ssoOAuthReturnRoute(attempts, "forged-state"))
        assertEquals(SsoOAuthReturnRoute.LOGIN, ssoOAuthReturnRoute(attempts, null))
    }

    @Test
    fun appleAddsWithoutACodeAndNeverVerifies() {
        assertFalse(AddedSignInMethod.APPLE.needsVerification)
        val calls = mutableListOf<String>()
        val flow = AddSignInFlow(object : AddSignInSession<String> {
            override fun addAuth(args: String, onSuccess: () -> Unit, onError: (AddAuthRefusal) -> Unit) {
                calls += "addAuth:$args"
                onSuccess()
            }
            override fun sendCode(userAuth: String, done: (Boolean, com.bringyour.network.ui.login.VerifySendError?) -> Unit) {
                calls += "sendCode"
            }
            // authVerify returns a jwt; it is the only call that could replace the session's
            override fun verifyCode(userAuth: String, code: String, done: (String?) -> Unit) {
                calls += "verifyCode"
            }
        }) { 0L }
        var added = 0
        flow.add(AddedSignInMethod.APPLE, "apple-args", "", { added += 1 }, {})
        assertEquals(1, added)
        assertEquals(AddSignInStep.ADDED, flow.step)
        assertEquals(listOf("addAuth:apple-args"), calls)
        assertTrue(calls.none { it == "verifyCode" })
    }

    // a WalletConnect bridge session with one scripted return
    private class BridgeSession(override val purpose: String, private val outcome: BittensorProofOutcome) : BittensorProofSession {
        override val walletId: String = BittensorWallets.WALLET_CONNECT
        override val message: String = "Sign in to URnetwork\nChallenge: abc\nTimestamp: 1757340000"
        override val transport: String = BittensorWallets.TRANSPORT_BROWSER_BRIDGE
        override fun handleSignature(address: String, signature: String, nowMillis: Long): BittensorProofOutcome =
            BittensorProofOutcome.Refused("wrong_transport")
        override fun handleBridgeReturn(uri: String, nowMillis: Long): BittensorProofOutcome = outcome
    }

    @Test
    fun aWalletConnectAddReturnGoesToTheSheetNotTheLogin() {
        val bridgeReturns = BittensorBridgeReturns()
        bridgeReturns.begin(BridgeSession(BittensorWallets.PURPOSE_ADD, BittensorProofOutcome.Proven(proof(BittensorWallets.PURPOSE_ADD))))
        val action = bittensorReturnAction("ur://bittensor-sign-message?purpose=add", 0L, bridgeReturns)
        assertEquals(BittensorReturnAction.Proven(BittensorProofRoute.ADD_SIGN_IN, proof(BittensorWallets.PURPOSE_ADD)), action)
        assertEquals(BittensorAddReturn.Proven(proof(BittensorWallets.PURPOSE_ADD)), bittensorAddReturn(action))

        val refused = BittensorBridgeReturns()
        refused.begin(BridgeSession(BittensorWallets.PURPOSE_ADD, BittensorProofOutcome.Refused(BittensorWallets.ERROR_WALLET, "Rejected")))
        assertEquals(
            BittensorAddReturn.Failed(BittensorWallets.ERROR_WALLET, "Rejected", null, BittensorWallets.WALLET_CONNECT),
            bittensorAddReturn(bittensorReturnAction("ur://bittensor-sign-message?purpose=add", 0L, refused)),
        )

        // the bridge page's code reaches the sheet with the session's wallet
        val coded = BittensorBridgeReturns()
        coded.begin(BridgeSession(BittensorWallets.PURPOSE_ADD, BittensorProofOutcome.Refused(BittensorWallets.ERROR_WALLET, "User rejected.", "user_rejected")))
        assertEquals(
            BittensorAddReturn.Failed(BittensorWallets.ERROR_WALLET, "User rejected.", "user_rejected", BittensorWallets.WALLET_CONNECT),
            bittensorAddReturn(bittensorReturnAction("ur://bittensor-sign-message?purpose=add", 0L, coded)),
        )
    }

    @Test
    fun aSignInOrConnectReturnIsNotTheSheets() {
        for (purpose in listOf(BittensorWallets.PURPOSE_LOGIN, BittensorWallets.PURPOSE_CREATE, BittensorWallets.PURPOSE_CONNECT)) {
            val bridgeReturns = BittensorBridgeReturns()
            bridgeReturns.begin(BridgeSession(purpose, BittensorProofOutcome.Proven(proof(purpose))))
            assertNull(purpose, bittensorAddReturn(bittensorReturnAction("ur://bittensor-sign-message", 0L, bridgeReturns)))
        }
        assertNull(bittensorAddReturn(BittensorReturnAction.Legacy))
    }

    @Test
    fun theSheetAddsAReturnedProofAsATaoWallet() {
        val added = mutableListOf<AddWalletAuth>()
        var error: String? = "stale"
        val controller = BittensorAddSignInController(
            flow = BittensorProofFlow(BittensorBridgeReturns()) { 0L },
            scope = CoroutineScope(Dispatchers.Unconfined),
            api = { null },
            setError = { error = it },
            defaultError = { "default" },
            addWalletAuth = { added += it },
            refusalError = { "${it.code}:${it.detail}:${it.bridgeCode}:${it.walletId}" },
        )
        controller.handleReturn(BittensorAddReturn.Proven(proof(BittensorWallets.PURPOSE_ADD)))
        assertEquals(listOf(AddWalletAuth("TAO", alice, message, signature)), added)
        assertNull(error)

        // a proof for anything but adding is never added
        controller.handleReturn(BittensorAddReturn.Proven(proof(BittensorWallets.PURPOSE_LOGIN)))
        assertEquals(1, added.size)
        assertEquals("default", error)

        controller.handleReturn(BittensorAddReturn.Failed(BittensorWallets.ERROR_WALLET, "Rejected"))
        assertEquals("wallet_error:Rejected:null:", error)
        assertEquals(1, added.size)

        // the bridge page's code and the wallet reach the sheet's text
        controller.handleReturn(BittensorAddReturn.Failed(BittensorWallets.ERROR_WALLET, "User rejected.", "user_rejected", "walletconnect"))
        assertEquals("wallet_error:User rejected.:user_rejected:walletconnect", error)
    }
}
