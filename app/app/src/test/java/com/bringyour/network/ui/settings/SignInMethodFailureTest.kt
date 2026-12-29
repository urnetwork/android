package com.bringyour.network.ui.settings

import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Adding or removing a sign-in method in Settings (and the email add's verify
 * step) showed the call's own error text when it failed: Go's words offline,
 * a 5xx body, an idempotency answer's body (owner 2026-12-15, decision 5:
 * never). A failed call now gets the app's own line by the sdk's kind of its
 * error, and only a refusal the server worded shows its words.
 *
 * The kinds are the sdk's inlined constants; the classifier and the sdk's
 * refusal filter are this test's own, so it runs without the native sdk.
 */
class SignInMethodFailureTest {

    private val failed = "We couldn't add the sign-in method. Try again."

    private fun stringOf(res: Int): String = "res:$res"

    private fun classifierOf(kind: String) = ApiErrorClassifier { err -> err?.let { ApiFailure(kind) } }

    // Sdk.signInRefusalText's rule: an empty message or a bare code has no words
    private val refusalTextOf: (String) -> String = { text ->
        text.trim().takeUnless { it.isEmpty() || Regex("^[A-Za-z0-9_.:/-]+$").matches(it) } ?: ""
    }

    private fun failureOf(err: Exception?, refusal: String?, kind: String = Sdk.ApiErrorKindFailed) =
        signInMethodFailure(err, refusal, failed, this::stringOf, classifierOf(kind), refusalTextOf)

    @Test
    fun aFailedCallNeverShowsItsOwnText() {
        val calls = listOf(
            // offline
            Exception("Post \"https://api.example.test/auth/add-auth\": dial tcp: lookup api.example.test: no such host"),
            // a server error's body
            Exception("500 Internal Server Error: {\"error\":\"internal\"}"),
            // an idempotency answer's body
            Exception("422 Unprocessable Entity: idempotency_key_reused"),
        )
        for (err in calls) {
            val failure = failureOf(err, refusal = null)
            assertEquals(err.message, SignInMethodFailure(failed), failure)
        }
    }

    @Test
    fun aRefusalShowsTheServersWordsOnly() {
        val words = "This sign-in method is already used by another account."
        assertEquals(SignInMethodFailure(words), failureOf(null, words))
        // a bare code, an empty message, no message: the screen's own line
        assertEquals(SignInMethodFailure(failed), failureOf(null, "invalid_auth"))
        assertEquals(SignInMethodFailure(failed), failureOf(null, ""))
        assertEquals(SignInMethodFailure(failed), failureOf(null, null))
        // a call error's text is never taken for the server's words
        assertEquals(SignInMethodFailure(failed), failureOf(Exception(words), words))
    }

    @Test
    fun aBusyServerOrAMissingCredentialHasItsCommonLine() {
        assertEquals(
            SignInMethodFailure(stringOf(R.string.api_error_busy)),
            failureOf(Exception("503 Service Unavailable"), null, Sdk.ApiErrorKindRetryShortly),
        )
        assertEquals(
            SignInMethodFailure(stringOf(R.string.api_error_sign_in_again)),
            failureOf(Exception("request not sent"), null, Sdk.ApiErrorKindNotSent),
        )
    }

    @Test
    fun onlyAnUnknownOutcomeSaysItCouldNotConfirmAndReadsTheListAgain() {
        for (kind in listOf(Sdk.ApiErrorKindOutcomeUnknown, Sdk.ApiErrorKindInProgress)) {
            assertEquals(
                SignInMethodFailure(stringOf(R.string.sign_in_method_outcome_unknown), recheck = true),
                failureOf(Exception("409 Conflict"), null, kind),
            )
        }
        for (kind in listOf(Sdk.ApiErrorKindFailed, Sdk.ApiErrorKindRetryShortly, Sdk.ApiErrorKindNotSent)) {
            assertFalse(kind, failureOf(Exception("failed"), null, kind).recheck)
        }
        assertFalse(failureOf(null, "Not allowed on this account.").recheck)
    }

    private fun source(path: String) = File("src/main/java/com/bringyour/network/$path").readText()

    private fun between(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("missing: $start", 0 <= from)
        val to = source.indexOf(end, from + start.length)
        assertTrue("missing after $start: $end", 0 <= to)
        return source.substring(from, to)
    }

    @Test
    fun settingsWordsItsAddAndRemoveFailures() {
        val settings = source("ui/settings/SettingsViewModel.kt")
        val add = between(settings, "val addAuth: (", "val removeAuth: (")
        val remove = between(settings, "val removeAuth: (", "private val seedphraseActions")
        for ((section, failedRes) in listOf(
            add to "R.string.sign_in_method_add_failed",
            remove to "R.string.sign_in_method_remove_failed",
        )) {
            assertTrue(section.contains("signInMethodFailure("))
            assertTrue(section.contains("context.getString($failedRes)"))
            assertTrue(section.contains("onSignInMethodsUnsure?.invoke()"))
            assertFalse(section.contains("err.message"))
            assertFalse(section.contains("error.message ?:"))
            assertFalse(section.contains("Unable to connect"))
        }
        assertTrue(source("ui/settings/SettingsScreen.kt").contains(
            "settingsViewModel.setOnSignInMethodsUnsure { accountViewModel.refreshNetworkUser() }"
        ))
    }

    // The code of an email or phone added to the account has the lines of the
    // sign-in's verify step (verifyFailureMessage, by the sdk's kind): a refused
    // code, too many tries, no answer or a busy server. The sheet showed one
    // generic line for a code that was not checked, and the server's English for
    // a refused one.
    @Test
    fun theAddedSignInsCodeIsWordedAsTheVerifyStep() {
        val verify = between(source("ui/settings/AddAuthMethodSheet.kt"), "api.authVerify(args) { result, err ->", "nowMillis = ")
        assertTrue(verify.contains("Sdk.verifyRefusalKindForError("))
        assertTrue(verify.contains("verifyFailureMessage(context, refusalKind, verifyErrMsg, verifyCodeErrMsg)"))
        assertFalse(verify.contains("signInMethodFailure("))
        assertFalse(verify.contains("err.message"))
    }
}
