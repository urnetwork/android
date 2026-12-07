package com.bringyour.network.ui.login

import com.bringyour.network.ui.settings.AddSsoAuth
import com.bringyour.network.ui.settings.SsoAddOutcome
import com.bringyour.network.ui.settings.ssoAddOutcome
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A stray Apple or Google browser return, one for another state (a replayed
 * return, an earlier launch's, a forged one), is not the attempt in flight's.
 * SsoOAuthAttempts.take cleared the pending attempt when a return's state did
 * not match, so the attempt's own return no longer matched, and the sign-in
 * showed login_error for the stray one (Linux had the same bug; Windows,
 * iOS/macOS and ur.io ignore such a return, as the sdk's not_this_attempt
 * does). Such a return is ignored now: nothing consumed and nothing shown, and
 * the attempt's own return still finishes it. A matching return that waited
 * too long still ends the attempt with its error. Stores and clocks are in
 * memory; the screens need a device, so their wiring is read from the sources.
 */
class SsoStrayReturnTest {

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

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }

        // play, github, solana_dapp and ethos_dapp
        private val FLAVORS = listOf("google", "ungoogle", "solana_dapp", "ethos_dapp")

        // the end of a when branch in the sign-in handlers
        private const val BRANCH_END = "\n            }\n"

        // longer than any attempt waits
        private const val HOUR_MILLIS = 60 * 60 * 1000L
    }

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

    private class Clock(var nowMillis: Long)

    private fun attempts(store: MemoryStore, clock: Clock = Clock(5_000L)): SsoOAuthAttempts {
        var next = 0
        return SsoOAuthAttempts(store, { clock.nowMillis }) {
            next += 1
            "token-$next"
        }
    }

    @Test
    fun aStrayGoogleReturnLeavesTheSignInInFlight() {
        val store = MemoryStore()
        val attempts = attempts(store)
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_LOGIN)

        // another launch's state, and returns with no state
        for (state in listOf("stray-state", "", null)) {
            assertEquals(
                "$state",
                SsoLoginOutcome.NoAttempt,
                ssoLoginOutcome(SsoProvider.GOOGLE, attempts, SsoOAuthReturn(state, "stray.id.token", null)) { pending.nonce },
            )
            assertNotNull("$state", store.pending)
        }

        // the attempt's own return still signs in, once
        assertEquals(
            SsoLoginOutcome.SignIn("google.id.token", "google"),
            ssoLoginOutcome(SsoProvider.GOOGLE, attempts, SsoOAuthReturn(pending.state, "google.id.token", null)) { pending.nonce },
        )
        assertNull(store.pending)
    }

    @Test
    fun aStrayReturnLeavesTheAddInFlight() {
        val store = MemoryStore()
        val attempts = attempts(store)
        val pending = attempts.begin(SSO_OAUTH_PURPOSE_ADD)

        assertEquals(
            SsoAddOutcome.Stray,
            ssoAddOutcome(SsoProvider.APPLE, attempts, SsoOAuthReturn("stray-state", "stray.id.token", null)) { pending.nonce },
        )
        assertNotNull(store.pending)
        // nor does a sign-in's return for it
        assertEquals(
            SsoLoginOutcome.NoAttempt,
            ssoLoginOutcome(SsoProvider.APPLE, attempts, SsoOAuthReturn(pending.state, "apple.id.token", null)) { pending.nonce },
        )
        assertNotNull(store.pending)

        assertEquals(
            SsoAddOutcome.Add(AddSsoAuth("apple.id.token", "apple")),
            ssoAddOutcome(SsoProvider.APPLE, attempts, SsoOAuthReturn(pending.state, "apple.id.token", null)) { pending.nonce },
        )
        assertNull(store.pending)
    }

    // a matching return that waited too long ends the attempt and says so, as before
    @Test
    fun aMatchingReturnThatWaitedTooLongEndsTheAttemptWithItsError() {
        val clock = Clock(5_000L)
        val store = MemoryStore()
        val attempts = attempts(store, clock)

        val login = attempts.begin(SSO_OAUTH_PURPOSE_LOGIN)
        clock.nowMillis += HOUR_MILLIS
        assertEquals(
            SsoLoginOutcome.Failed(null),
            ssoLoginOutcome(SsoProvider.GOOGLE, attempts, SsoOAuthReturn(login.state, "google.id.token", null)) { login.nonce },
        )
        assertNull(store.pending)

        val add = attempts.begin(SSO_OAUTH_PURPOSE_ADD)
        clock.nowMillis += HOUR_MILLIS
        assertEquals(
            SsoAddOutcome.Failed(null),
            ssoAddOutcome(SsoProvider.APPLE, attempts, SsoOAuthReturn(add.state, "apple.id.token", null)) { add.nonce },
        )
        assertNull(store.pending)
    }

    // every flavor's Apple sign-in, and the github build's Google one, returns
    // before it shows anything for a stray return; the add sheet shows nothing
    @Test
    fun everySignInIgnoresAStrayReturnBeforeShowingAnError() {
        for (flavor in FLAVORS) {
            val activity = moduleFile("src/$flavor/java/com/bringyour/network/LoginActivity.kt").readText()
            val apple = between(activity, "private fun appleOAuthLogin(uri: Uri) {", "\n    private fun ")
            assertTrue(flavor, apple.contains("val pending = when (val taken = AppleOAuthSession.take(this, state)) {"))
            val stray = between(apple, "SsoOAuthTake.NotThisAttempt -> {", BRANCH_END)
            assertTrue(flavor, stray.contains("return"))
            assertFalse(flavor, stray.contains("setLoginError"))
            // an expired attempt still says so
            val expired = between(apple, "SsoOAuthTake.Expired -> {", BRANCH_END)
            assertTrue(flavor, expired.contains("loginViewModel.setLoginError(getString(R.string.login_error))"))
        }

        val github = moduleFile("src/ungoogle/java/com/bringyour/network/LoginActivity.kt").readText()
        val google = between(github, "private fun googleOAuthLogin(uri: Uri) {", "\n    private fun ")
        val stray = between(google, "SsoLoginOutcome.NoAttempt -> {", BRANCH_END)
        assertTrue(stray.contains("return"))
        assertFalse(stray.contains("setLoginError"))

        val sheet = moduleFile("src/main/java/com/bringyour/network/ui/settings/AddAuthMethodSheet.kt").readText()
        val sheetStray = between(sheet, "SsoAddOutcome.Stray -> {", "// Microsoft's and X's browser flows")
        assertFalse(sheetStray.contains("addError ="))
    }
}
