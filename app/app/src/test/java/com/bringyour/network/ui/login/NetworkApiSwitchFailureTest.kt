package com.bringyour.network.ui.login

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
 * The Change Network API dialog said "Failed: " with the exception's own text
 * when switching the network space threw: Go's words, in English in every
 * language (owner 2026-12-15, decision 5: never). It now says it in the app's
 * own words, by the sdk's kind of the error.
 *
 * The kinds are the sdk's inlined constants; the classifier is this test's
 * own, so it runs without the native sdk.
 */
class NetworkApiSwitchFailureTest {

    // the resource and its format arguments, as Context.getString takes them
    private fun stringOf(res: Int, args: Array<out Any>): String =
        (listOf("res:$res") + args.map { it.toString() }).joinToString("|")

    private fun classifierOf(kind: String) = ApiErrorClassifier { err -> err?.let { ApiFailure(kind) } }

    private fun textOf(err: Exception, kind: String = Sdk.ApiErrorKindFailed) =
        networkApiSwitchFailureText(err, this::stringOf, classifierOf(kind))

    @Test
    fun aFailedSwitchNeverShowsTheExceptionsText() {
        val errors = listOf(
            Exception("network space key: invalid host name \"bad host.example\""),
            Exception("open /data/user/0/network.bringyour.com/files/spaces.json: no space left on device"),
            Exception(),
        )
        for (err in errors) {
            assertEquals("${err.message}", "res:${R.string.something_went_wrong}", textOf(err))
        }
    }

    @Test
    fun aBusyServerOrAMissingCredentialHasItsCommonLine() {
        assertEquals("res:${R.string.api_error_busy}", textOf(Exception("503 Service Unavailable"), Sdk.ApiErrorKindRetryShortly))
        assertEquals("res:${R.string.api_error_sign_in_again}", textOf(Exception("request not sent"), Sdk.ApiErrorKindNotSent))
    }

    @Test
    fun applyWordsItsFailure() {
        val selector = File("src/main/java/com/bringyour/network/ui/login/NetworkServerSelector.kt").readText()
        val from = selector.indexOf("} catch (e: Exception) {")
        assertTrue(0 <= from)
        val catch = selector.substring(from, selector.indexOf("\n            }\n", from))
        assertTrue(catch, catch.contains("setStatus(networkApiSwitchFailureText(e, "))
        assertFalse(catch, catch.contains("e.message"))
        assertFalse(selector.contains("R.string.network_api_failed"))
    }
}
