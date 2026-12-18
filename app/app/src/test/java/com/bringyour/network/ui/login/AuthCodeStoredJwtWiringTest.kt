package com.bringyour.network.ui.login

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The auth code sign-in (a sign-in link) decides whether the code is for the
 * account already signed in from the stored jwt, read on the local state's
 * own thread (AsyncLocalState.getByJwt) and decided on back on the main
 * thread while the login is still current (dispatchLoginContinuation), as the
 * account switch's parse is. It read LocalState's byJwt there, up to three
 * times, in the login's main thread dispatch (dispatchLoginResult): each read
 * loads the auth file under the local state's auth lock, which a write holds
 * through its sync to disk, so the main thread waited for that sync (as
 * apple's main actor did, factury crash/ios ROOT-CAUSES I2). Read from the
 * sources: the activities need the sdk and a device, which these JVM tests
 * do not have.
 */
class AuthCodeStoredJwtWiringTest {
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

        // the sign-in screen of every flavor (play, github, solana_dapp, ethos_dapp)
        private val LOGIN_ACTIVITIES = listOf("google", "ungoogle", "solana_dapp", "ethos_dapp")
            .map { "src/$it/java/com/bringyour/network/LoginActivity.kt" }

        // LocalState's own reads of the stored sign-in, each a read of the
        // auth file under its auth lock; AsyncLocalState's take a callback and
        // run on its own thread
        private val STORED_SIGN_IN_READ = Regex(
            """(?:asyncLocalState\??\.localState|\blocalState)\??\.(?:byJwt|byClientJwt|authStateSnapshot)\b|\.parseByJwt\(\)"""
        )

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }
    }

    @Test
    fun noSignInScreenReadsTheStoredJwtOnTheMainThread() {
        val reads = LOGIN_ACTIVITIES.flatMap { path ->
            val source = moduleFile(path).readText()
            STORED_SIGN_IN_READ.findAll(source).map { read ->
                val line = source.substring(0, read.range.first).count { it == '\n' } + 1
                "$path:$line ${read.value}"
            }.toList()
        }
        assertEquals("the sign-in screen reads the stored jwt on the main thread", emptyList<String>(), reads)
    }

    @Test
    fun theAuthCodeSignInDecidesOnTheStoredJwtReadOffTheMainThread() {
        for (path in LOGIN_ACTIVITIES) {
            val source = moduleFile(path).readText()
            // the auth code's result, from its dispatch to the code's failure:
            // a sign-in from outside the app, decided by signInFromLink
            val result = between(
                source,
                "app.dispatchLoginResult(request) {",
                "// the session limit says what to do on the sign-in screen's",
            )
            assertTrue(path, result.contains("signInFromLink("))
            assertTrue(path, result.contains("startedByApp = false,"))
            // read on the local state's thread, or decided at once without one
            val link = between(source, "private fun signInFromLink(", "\n    }\n")
            assertTrue(path, link.contains("localState.getByJwt { storedByJwt, _ -> decide(storedByJwt) }"))
            assertTrue(path, link.contains("decide(null)"))
            // decided on the main thread only while the login is current: the
            // same account goes on, another one is asked to switch, and a
            // signed-out app is asked before it signs in (the sdk's prompt)
            val decide = between(
                link,
                "val decide: (String?) -> Unit = { storedByJwt ->",
                "localState.getByJwt { storedByJwt, _ -> decide(storedByJwt) }",
            )
            assertTrue(path, decide.contains("app.dispatchLoginContinuation(request) {"))
            assertTrue(path, decide.contains("Sdk.signInLinkPromptFor(storedByJwt ?: \"\", byJwt, startedByApp)"))
            assertTrue(
                path,
                decide.indexOf("app.dispatchLoginContinuation(request) {") < decide.indexOf("Sdk.signInLinkPromptFor("),
            )
        }
    }
}
