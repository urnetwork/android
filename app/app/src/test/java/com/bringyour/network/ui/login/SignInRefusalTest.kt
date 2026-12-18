package com.bringyour.network.ui.login

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A refused single sign-on shows the server's words, and the screen's generic
 * line only when there are none (owner, 2026-12-06, Question 90). The api's
 * refusal of an X account without a confirmed email says what to do, and the
 * apps showed "Error signing in with X" in its place, or a bare code where the
 * server sent one. The words are the sdk's to read (SignInRefusalText,
 * BrowserSignInRefusalText; SdkRefusalText here, since the sdk's library does
 * not load in these tests). The screens need a device, so where each shows
 * the line is read from the sources.
 */
class SignInRefusalTest {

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

        private fun source(sourceSet: String, path: String) =
            moduleFile("src/$sourceSet/java/com/bringyour/network/$path").readText()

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

        private const val NO_EMAIL =
            "Your X account has no confirmed email address. Add one in X's settings and try again, or sign in another way."

        private const val GENERIC = "Error signing in with X"
    }

    private fun line(message: String?): String =
        signInRefusalLine(message, GENERIC, SdkRefusalText::signInRefusalText)

    @Test
    fun theServersWordsAreShown() {
        assertEquals(NO_EMAIL, line(NO_EMAIL))
        // without the HTTP status in front
        assertEquals("Could not verify your sign in. Please try again.", line("401 Could not verify your sign in. Please try again."))
    }

    @Test
    fun aCodeOrNothingFallsBackToTheGenericLine() {
        for (message in listOf("invalid_request", "server_error", "access_denied", "user_cancelled_authorize", "", "   ", null)) {
            assertEquals("$message", GENERIC, line(message))
        }
    }

    // the session limit keeps its own line ahead of any words
    @Test
    fun theSessionLimitKeepsItsLine() {
        val refusal = source("main", "ui/login/SignInRefusal.kt")
        assertTrue(refusal.contains("signInErrorMessage(context, code, null) ?: signInRefusalLine(message, fallback)"))
        assertTrue(refusal.contains("Sdk.signInRefusalText(text)"))
    }

    // Microsoft's and X's browser returns: the sdk reads the words of a failed return
    @Test
    fun theBrowserReturnsWordsAreTheSdks() {
        val utils = source("main", "ui/login/LoginUtils.kt")
        val finish = between(utils, "fun finishBrowserSignIn(", "\n}\n")
        assertTrue(finish.contains("refusalTextOf: (message: String) -> String = { message -> Sdk.browserSignInRefusalText(message) },"))
        assertTrue(finish.contains("return browserSignInRefusal(provider, code, refusalTextOf(message))"))
        // the words reach the line, else the provider's
        for (flavor in FLAVORS) {
            val activity = source(flavor, "LoginActivity.kt")
            assertTrue(flavor, activity.contains("loginViewModel.setLoginError(outcome.message ?: getString(outcome.messageRes))"))
        }
        val sheet = source("main", "ui/settings/AddAuthMethodSheet.kt")
        assertTrue(sheet.contains("addError = outcome.message ?: context.getString(outcome.messageRes)"))
    }

    @Test
    fun everyFlavorsSingleSignOnRefusalsShowTheServersWords() {
        val signIn = "loginViewModel.setLoginError(signInRefusalMessage(this@LoginActivity, resultError.code, resultError.message, getString(R.string.login_error)))"
        for (flavor in FLAVORS) {
            val activity = source(flavor, "LoginActivity.kt")
            // Apple: the callback's words, and the sign-in's
            val apple = between(activity, "private fun appleOAuthLogin(uri: Uri) {", "\n    private fun ")
            assertTrue(flavor, apple.contains("loginViewModel.setLoginError(signInRefusalLine(error, getString(R.string.login_error)))"))
            assertTrue(flavor, apple.contains(signIn))
            // Microsoft and X: the sign-in's
            val browser = between(activity, "private fun browserOAuthLogin(provider: BrowserSignInProvider, uri: Uri) {", "\n    private fun ")
            assertTrue(flavor, browser.contains(signIn))
            // no raw server message left for any of them
            for (handler in listOf(apple, browser)) {
                assertFalse(flavor, handler.contains("signInErrorMessage("))
                assertFalse(flavor, handler.contains("setLoginError(error ?:"))
            }
        }
        // Google in the browser (github): the callback's words, and the sign-in's
        val google = between(source("ungoogle", "LoginActivity.kt"), "private fun googleOAuthLogin(uri: Uri) {", "\n    private fun ")
        assertTrue(google.contains("loginViewModel.setLoginError(signInRefusalLine(outcome.error, getString(R.string.login_error)))"))
        assertTrue(google.contains(signIn))
        assertFalse(google.contains("signInErrorMessage("))
        // Google natively (Play services flavors)
        for (flavor in listOf("google", "solana_dapp", "ethos_dapp")) {
            val viewModel = source(flavor, "ui/login/LoginViewModel.kt")
            val native = between(viewModel, "val googleLogin: (", "fun walletLogin")
            assertTrue(
                flavor,
                native.contains("setLoginError(signInRefusalMessage(ctx, result.error.code, result.error.message, ctx.getString(R.string.error_signing_in_with_google)))"),
            )
            assertFalse(flavor, native.contains("signInErrorMessage("))
        }
    }

    @Test
    fun theSignUpAndTheAddSheetShowTheServersWords() {
        // the sign-up's NetworkCreate refusal; a Bittensor signature from another account keeps its words
        val create = source("main", "ui/login/LoginCreateNetwork.kt")
        val refused = between(create, "is CreateNetworkLine.Refused -> ", "is CreateNetworkLine.ClientFailed -> ")
        assertTrue(refused.contains("bittensorSignatureMismatchWallet("))
        assertTrue(refused.contains("?.let { bittensorSignatureMismatchText(context, it) }"))
        assertTrue(refused.contains("?: signInRefusalMessage(context, line.code, line.message, generic)"))

        // Add a sign-in method: AddAuth's refusal of Apple, Google (both ways),
        // Microsoft and X, and Apple's and Google's browser returns
        val sheet = source("main", "ui/settings/AddAuthMethodSheet.kt")
        val ssoReturns = between(sheet, "val ssoReturn by SsoAddSignInReturns.pending.collectAsState()", "val browserReturn by BrowserAddSignInReturns.pending.collectAsState()")
        assertTrue(ssoReturns.contains("{ refusal -> addError = signInRefusalLine(refusal.message, context.getString(R.string.login_error)) }"))
        assertTrue(ssoReturns.contains("addError = signInRefusalLine(outcome.error, context.getString(R.string.login_error))"))
        val browserReturns = between(sheet, "val browserReturn by BrowserAddSignInReturns.pending.collectAsState()", "// a full code verifies")
        assertTrue(browserReturns.contains("{ refusal -> addError = signInRefusalLine(refusal.message, context.getString(R.string.login_error)) }"))
        val google = between(sheet, "GoogleAddAuthButton(", "isAddingAuth = ssoInFlight,")
        assertTrue(google.contains("onError(signInRefusalLine(refusal.message, context.getString(R.string.login_error)))"))
    }
}
