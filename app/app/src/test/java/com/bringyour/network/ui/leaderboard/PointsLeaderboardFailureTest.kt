package com.bringyour.network.ui.leaderboard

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
 * The points leaderboard showed the call's own error text when a request
 * failed: the list footer the controller's error text, and a failed "show my
 * network name" change or emoji tag save the call's text or English such as
 * "Device or API is null" (owner 2026-12-15, decision 5: never). The list now
 * says it couldn't load, and a failed change gets the app's own line by the
 * sdk's kind of its error; only a refusal the server worded shows its words.
 *
 * The kinds are the sdk's inlined constants; the classifier is this test's
 * own, so it runs without the native sdk.
 */
class PointsLeaderboardFailureTest {

    private val failed = "Something went wrong."

    private val loadFailed = "Couldn't load. Check your connection and try again."

    private fun stringOf(res: Int): String = "res:$res"

    private fun classifierOf(kind: String) = ApiErrorClassifier { err -> err?.let { ApiFailure(kind) } }

    private fun changeTextOf(err: Exception?, refusal: String?, kind: String = Sdk.ApiErrorKindFailed) =
        pointsLeaderboardChangeFailureText(err, refusal, failed, this::stringOf, classifierOf(kind))

    @Test
    fun theListNeverShowsTheControllersErrorText() {
        val errors = listOf(
            // offline
            "Post \"https://api.example.test/stats/points-leaderboard\": dial tcp: lookup api.example.test: no such host",
            // a server error's body
            "500 Internal Server Error: {\"error\":\"internal\"}",
            "empty result",
        )
        for (error in errors) {
            assertEquals(error, loadFailed, pointsLeaderboardLoadErrorText(error, loadFailed))
        }
        // a page that landed has no line
        assertEquals("", pointsLeaderboardLoadErrorText("", loadFailed))
    }

    @Test
    fun aFailedChangeNeverShowsItsOwnText() {
        val calls = listOf(
            Exception("Post \"https://api.example.test/network/emoji\": dial tcp: lookup api.example.test: no such host"),
            Exception("500 Internal Server Error: {\"error\":\"internal\"}"),
            Exception(),
        )
        for (err in calls) {
            for (kind in listOf(Sdk.ApiErrorKindFailed, Sdk.ApiErrorKindOutcomeUnknown, Sdk.ApiErrorKindInProgress)) {
                assertEquals("$kind: ${err.message}", failed, changeTextOf(err, refusal = null, kind = kind))
            }
        }
    }

    @Test
    fun aBusyServerOrAMissingCredentialHasItsCommonLine() {
        assertEquals(
            stringOf(R.string.api_error_busy),
            changeTextOf(Exception("503 Service Unavailable"), null, Sdk.ApiErrorKindRetryShortly),
        )
        assertEquals(
            stringOf(R.string.api_error_sign_in_again),
            changeTextOf(Exception("request not sent"), null, Sdk.ApiErrorKindNotSent),
        )
    }

    @Test
    fun aRefusalShowsTheServersWordsOnly() {
        val words = "Set a network name before showing it on the leaderboard."
        assertEquals(words, changeTextOf(null, words))
        assertEquals(failed, changeTextOf(null, ""))
        assertEquals(failed, changeTextOf(null, null))
        // a call error's text is never taken for the server's words
        assertEquals(failed, changeTextOf(Exception(words), words))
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
    fun theViewModelWordsItsFailures() {
        val viewModel = source("ui/leaderboard/PointsLeaderboardViewModel.kt")
        assertTrue(viewModel.contains(
            "pointsLeaderboardLoadErrorText(openVc.errorMessage ?: \"\", context.getString(R.string.load_failed))"
        ))
        assertTrue(viewModel.contains("context.getString(R.string.something_went_wrong)"))
        val changes = between(viewModel, "fun setPointsPublic(", "override fun onCleared()")
        assertEquals(2, Regex("pointsLeaderboardChangeFailureText\\(").findAll(changes).count())
        for (raw in listOf("error.message", "\"error\"", "result is null", "Device or API is null")) {
            assertFalse(raw, changes.contains(raw))
        }
    }
}
