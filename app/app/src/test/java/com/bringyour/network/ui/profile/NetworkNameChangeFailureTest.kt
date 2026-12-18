package com.bringyour.network.ui.profile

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
 * Changing or claiming the network name in Profile showed the call's own
 * error text when it failed: Go's words offline, a 5xx body, and English
 * fallbacks in every language (owner 2026-12-15, decision 5: never). A failed
 * call now gets the app's own line by the sdk's kind of its error, and only a
 * refusal the server worded shows its words.
 *
 * The kinds are the sdk's inlined constants; the classifier is this test's
 * own, so it runs without the native sdk.
 */
class NetworkNameChangeFailureTest {

    private val failed = "Something went wrong."

    private fun stringOf(res: Int): String = "res:$res"

    private fun classifierOf(kind: String) = ApiErrorClassifier { err -> err?.let { ApiFailure(kind) } }

    private fun textOf(err: Exception?, refusal: String?, kind: String = Sdk.ApiErrorKindFailed) =
        networkNameChangeFailureText(err, refusal, failed, this::stringOf, classifierOf(kind))

    @Test
    fun aFailedCallNeverShowsItsOwnText() {
        val calls = listOf(
            // offline
            Exception("Post \"https://api.example.test/account/change-name\": dial tcp: lookup api.example.test: no such host"),
            // a server error's body
            Exception("500 Internal Server Error: {\"error\":\"internal\"}"),
            // no text at all
            Exception(),
        )
        for (err in calls) {
            for (kind in listOf(Sdk.ApiErrorKindFailed, Sdk.ApiErrorKindOutcomeUnknown, Sdk.ApiErrorKindInProgress)) {
                assertEquals("$kind: ${err.message}", failed, textOf(err, refusal = null, kind = kind))
            }
        }
    }

    @Test
    fun aBusyServerOrAMissingCredentialHasItsCommonLine() {
        assertEquals(
            stringOf(R.string.api_error_busy),
            textOf(Exception("503 Service Unavailable"), null, Sdk.ApiErrorKindRetryShortly),
        )
        assertEquals(
            stringOf(R.string.api_error_sign_in_again),
            textOf(Exception("request not sent"), null, Sdk.ApiErrorKindNotSent),
        )
    }

    @Test
    fun aRefusalShowsTheServersWordsOnly() {
        val words = "Network name not available."
        assertEquals(words, textOf(null, words))
        // an empty message, no message: the screen's own line
        assertEquals(failed, textOf(null, ""))
        assertEquals(failed, textOf(null, "  "))
        assertEquals(failed, textOf(null, null))
        // a call error's text is never taken for the server's words
        assertEquals(failed, textOf(Exception(words), words))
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
    fun profileWordsItsChangeAndClaimFailures() {
        val profile = source("ui/profile/ProfileViewModel.kt")
        val change = between(profile, "val saveNetworkName: (", "val claimNetworkName: (")
        val claim = between(profile, "val claimNetworkName: (", "val cancelEdits")
        for (section in listOf(change, claim)) {
            assertTrue(section.contains("networkNameChangeFailureText("))
            assertTrue(section.contains("context.getString(R.string.something_went_wrong)"))
            assertFalse(section.contains("err.message"))
            assertFalse(section.contains("error.message ?:"))
            assertFalse(section.contains("\"Failed to"))
            assertFalse(section.contains("Unable to connect"))
        }
    }
}
