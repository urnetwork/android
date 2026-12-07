package com.bringyour.network.ui.login

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sign in with X, on the sdk's browser flow Microsoft already used (owner,
 * 2026-12-06: "Can we also add x login?"): the attempt is kept in its own
 * preferences with the flow it was started for, since the Custom Tab can
 * outlive the process, and a return finishes it only for that flow. A new X
 * account's network name starts with the api's suggestion from the X handle.
 * A refusal shows the server's words, the app's line only when there are none
 * (owner, 2026-12-06, Question 90). The sdk's Decode, Finish, error code and
 * refusal words are injected as the sdk words them ("<code>: <message>",
 * SdkRefusalText); its library does not load in these tests. Stores are in
 * memory.
 */
class BrowserSignInTest {

    private class MemoryStore : BrowserSignInStore {
        var pending: PendingBrowserSignIn? = null
        override fun load(): PendingBrowserSignIn? = pending
        override fun save(pending: PendingBrowserSignIn) {
            this.pending = pending
        }
        override fun clear() {
            pending = null
        }
    }

    // the sdk's encoded attempts as opaque text, and the state each decodes to
    private val attemptStates = mapOf(
        "synthetic-x-attempt" to "synthetic-x-state",
        "synthetic-microsoft-attempt" to "synthetic-microsoft-state",
    )
    private val stateOf: (String) -> String? = { encodedAttempt -> attemptStates[encodedAttempt] }

    // Sdk.BrowserSignInErrorCodeOf: the code before ": "
    private val errorCodeOf: (String) -> String = { message -> message.substringBefore(": ", "") }

    private val xReturn = "ur://oauth/x?state=synthetic-x-state&id_token=synthetic.id.token"

    // the server's words for an X account without a confirmed email (server x callback)
    private val noEmail = "Your X account has no confirmed email address. Add one in X's settings and try again, or sign in another way."

    private fun finishX(
        store: BrowserSignInStore,
        purpose: String,
        finish: (String, String) -> String,
    ): BrowserSignInOutcome = finishBrowserSignIn(
        BrowserSignInProvider.X,
        store,
        xReturn,
        purpose,
        finish = finish,
        errorCodeOf = errorCodeOf,
        refusalTextOf = SdkRefusalText::browserSignInRefusalText,
        log = {},
    )

    private fun refusedWith(message: String): (String, String) -> String = { _, _ -> throw Exception(message) }

    @Test
    fun xSignsInWithItsOwnTypeAndKeepsItsOwnAttempt() {
        assertEquals("x", BrowserSignInProvider.X.authJwtType)
        assertEquals(Sdk.AuthJwtTypeX, BrowserSignInProvider.X.authJwtType)
        assertEquals(Sdk.AuthJwtTypeMicrosoft, BrowserSignInProvider.MICROSOFT.authJwtType)
        // an X attempt never replaces a Microsoft one; Microsoft's attempt in
        // flight across the update keeps its preferences
        assertNotEquals(BrowserSignInProvider.MICROSOFT.prefsName, BrowserSignInProvider.X.prefsName)
        assertEquals("microsoft_oauth", BrowserSignInProvider.MICROSOFT.prefsName)
        assertEquals(R.string.error_signing_in_with_x, BrowserSignInProvider.X.errorRes)
        assertEquals(R.string.x_sign_in_unavailable, BrowserSignInProvider.X.unavailableRes)
        assertEquals(R.string.x_sign_in_method_added, BrowserSignInProvider.X.addedRes)
    }

    // the process that started the attempt is gone when the browser returns:
    // the kept attempt finishes the login, once
    @Test
    fun aKeptXAttemptFinishesTheLoginAfterTheProcessRestarts() {
        val store = MemoryStore()
        store.save(PendingBrowserSignIn(encodedAttempt = "synthetic-x-attempt", purpose = SSO_OAUTH_PURPOSE_LOGIN))

        val finished = mutableListOf<Pair<String, String>>()
        val outcome = finishX(store, SSO_OAUTH_PURPOSE_LOGIN) { encodedAttempt, returnUrl ->
            finished.add(encodedAttempt to returnUrl)
            "synthetic.x.token"
        }

        assertEquals(BrowserSignInOutcome.SignIn("synthetic.x.token"), outcome)
        assertEquals(listOf("synthetic-x-attempt" to xReturn), finished)
        assertNull(store.load())
        // a replayed return finds no attempt and signs no one in
        assertEquals(BrowserSignInOutcome.Ignored, finishX(store, SSO_OAUTH_PURPOSE_LOGIN) { _, _ -> "synthetic.x.token" })
    }

    @Test
    fun anXReturnThatIsNotTheAttemptsLeavesItWaiting() {
        val store = MemoryStore()
        store.save(PendingBrowserSignIn(encodedAttempt = "synthetic-x-attempt", purpose = SSO_OAUTH_PURPOSE_LOGIN))

        val outcome = finishX(store, SSO_OAUTH_PURPOSE_LOGIN, refusedWith("${Sdk.BrowserSignInErrorCodeNotThisAttempt}: the return is for another attempt"))

        assertEquals(BrowserSignInOutcome.Ignored, outcome)
        assertNotNull(store.load())
    }

    // adding must never sign in, and a sign-in never adds
    @Test
    fun anXAttemptIsOnlyTheFlowsThatStartedIt() {
        val store = MemoryStore()
        store.save(PendingBrowserSignIn(encodedAttempt = "synthetic-x-attempt", purpose = SSO_OAUTH_PURPOSE_ADD))
        var finishes = 0
        assertEquals(
            BrowserSignInOutcome.Ignored,
            finishX(store, SSO_OAUTH_PURPOSE_LOGIN) { _, _ ->
                finishes += 1
                "synthetic.x.token"
            },
        )
        assertEquals(0, finishes)
        assertNotNull(store.load())
        assertEquals(
            BrowserSignInOutcome.SignIn("synthetic.x.token"),
            finishX(store, SSO_OAUTH_PURPOSE_ADD) { _, _ -> "synthetic.x.token" },
        )
        assertNull(store.load())
    }

    // the LoginActivity hands an add attempt's return to the sheet, anything
    // else to the login, as it does Microsoft's
    @Test
    fun anXAddReturnIsRoutedToTheSheetAndAnyOtherToTheLogin() {
        val store = MemoryStore()
        store.save(PendingBrowserSignIn(encodedAttempt = "synthetic-x-attempt", purpose = SSO_OAUTH_PURPOSE_ADD))
        assertEquals(
            SsoOAuthReturnRoute.ADD_SIGN_IN,
            browserSignInReturnRoute(BrowserSignInProvider.X, store, "synthetic-x-state", stateOf),
        )
        // another attempt's state, or none
        assertEquals(SsoOAuthReturnRoute.LOGIN, browserSignInReturnRoute(BrowserSignInProvider.X, store, "forged-state", stateOf))
        assertEquals(SsoOAuthReturnRoute.LOGIN, browserSignInReturnRoute(BrowserSignInProvider.X, store, null, stateOf))
        // a login's attempt
        store.save(PendingBrowserSignIn(encodedAttempt = "synthetic-x-attempt", purpose = SSO_OAUTH_PURPOSE_LOGIN))
        assertEquals(SsoOAuthReturnRoute.LOGIN, browserSignInReturnRoute(BrowserSignInProvider.X, store, "synthetic-x-state", stateOf))
        // no attempt kept (a sign-out cleared it), or one that does not decode
        assertEquals(SsoOAuthReturnRoute.LOGIN, browserSignInReturnRoute(BrowserSignInProvider.X, MemoryStore(), "synthetic-x-state", stateOf))
        store.save(PendingBrowserSignIn(encodedAttempt = "garbled", purpose = SSO_OAUTH_PURPOSE_ADD))
        assertEquals(SsoOAuthReturnRoute.LOGIN, browserSignInReturnRoute(BrowserSignInProvider.X, store, "synthetic-x-state", stateOf))
    }

    // a cancel shows nothing; an api without an X client says so; the server's
    // words for a refusal it worded are shown, and a bare code or nothing is the
    // sign-in error, as is anything else
    @Test
    fun anXRefusalEndsTheAttemptAndSaysWhy() {
        val cases = listOf(
            "${Sdk.BrowserSignInErrorCodeCancelled}: the sign-in was cancelled" to
                BrowserSignInOutcome.Ignored,
            "${Sdk.BrowserSignInErrorCodeNotConfigured}: Sign in with X is not available yet" to
                BrowserSignInOutcome.Failed(R.string.x_sign_in_unavailable),
            // X's refusal of an account without a confirmed email says what to do
            "${Sdk.BrowserSignInErrorCodeFailed}: $noEmail" to
                BrowserSignInOutcome.Failed(R.string.error_signing_in_with_x, noEmail),
            // a code is no words for a person: the app's line
            "${Sdk.BrowserSignInErrorCodeFailed}: invalid_request" to
                BrowserSignInOutcome.Failed(R.string.error_signing_in_with_x),
            "${Sdk.BrowserSignInErrorCodeFailed}: " to
                BrowserSignInOutcome.Failed(R.string.error_signing_in_with_x),
            "${Sdk.BrowserSignInErrorCodeNonceMismatch}: the identity token was not issued for this sign-in" to
                BrowserSignInOutcome.Failed(R.string.error_signing_in_with_x),
            "${Sdk.BrowserSignInErrorCodeExpired}: the sign-in took too long; try again" to
                BrowserSignInOutcome.Failed(R.string.error_signing_in_with_x),
            "${Sdk.BrowserSignInErrorCodeNoToken}: X did not return an identity token" to
                BrowserSignInOutcome.Failed(R.string.error_signing_in_with_x),
        )
        for ((message, expected) in cases) {
            val store = MemoryStore()
            store.save(PendingBrowserSignIn(encodedAttempt = "synthetic-x-attempt", purpose = SSO_OAUTH_PURPOSE_LOGIN))
            assertEquals(message, expected, finishX(store, SSO_OAUTH_PURPOSE_LOGIN, refusedWith(message)))
            assertNull(message, store.load())
        }

        // a return without a token
        val store = MemoryStore()
        store.save(PendingBrowserSignIn(encodedAttempt = "synthetic-x-attempt", purpose = SSO_OAUTH_PURPOSE_LOGIN))
        assertEquals(BrowserSignInOutcome.Failed(R.string.error_signing_in_with_x), finishX(store, SSO_OAUTH_PURPOSE_LOGIN) { _, _ -> "" })
        assertNull(store.load())
    }

    @Test
    fun microsoftRefusalsKeepTheirOwnWords() {
        assertEquals(
            BrowserSignInOutcome.Failed(R.string.microsoft_sign_in_unavailable),
            browserSignInRefusal(BrowserSignInProvider.MICROSOFT, Sdk.BrowserSignInErrorCodeNotConfigured, ""),
        )
        assertEquals(
            BrowserSignInOutcome.Failed(R.string.error_signing_in_with_microsoft),
            browserSignInRefusal(BrowserSignInProvider.MICROSOFT, Sdk.BrowserSignInErrorCodeExpired, ""),
        )
        assertEquals(
            BrowserSignInOutcome.Ignored,
            browserSignInRefusal(BrowserSignInProvider.MICROSOFT, Sdk.BrowserSignInErrorCodeCancelled, ""),
        )
        // the server's words for a refusal it worded
        assertEquals(
            BrowserSignInOutcome.Failed(R.string.error_signing_in_with_microsoft, "Sign in with your work account instead."),
            browserSignInRefusal(BrowserSignInProvider.MICROSOFT, Sdk.BrowserSignInErrorCodeFailed, "Sign in with your work account instead."),
        )
    }

    // owner, 2026-12-06: "if sign in with x, use the x handle as the network
    // name"; the other providers start with an empty field, as before
    @Test
    fun onlyXStartsTheNetworkNameWithTheApisSuggestion() {
        assertEquals("synthetic-handle", browserSignInNetworkName(BrowserSignInProvider.X, "synthetic-handle"))
        assertEquals("", browserSignInNetworkName(BrowserSignInProvider.X, null))
        assertEquals("", browserSignInNetworkName(BrowserSignInProvider.MICROSOFT, "synthetic-handle"))
    }

    @Test
    fun theCreateNetworkFieldStartsWithTheSuggestedName() {
        val x = LoginCreateNetworkParams.LoginCreateAuthJwtParams(
            authJwt = "synthetic.x.token",
            authJwtType = Sdk.AuthJwtTypeX,
            userName = "",
            userAuth = "person@example.com",
            referralCode = null,
            networkName = "synthetic-handle",
        )
        assertEquals("synthetic-handle", createNetworkNamePrefill(x))
        // the suggestion is the api's, unfiltered: its names may hold dashes
        assertTrue(createNetworkNamePrefill(x)!!.contains("-"))

        val microsoft = LoginCreateNetworkParams.LoginCreateAuthJwtParams(
            authJwt = "synthetic.microsoft.token",
            authJwtType = Sdk.AuthJwtTypeMicrosoft,
            userName = "",
            userAuth = "person@example.com",
            referralCode = null,
        )
        assertNull(createNetworkNamePrefill(microsoft))
        assertNull(createNetworkNamePrefill(LoginCreateNetworkParams.LoginCreateUserAuthParams(userAuth = "person@example.com", referralCode = null)))
    }
}
