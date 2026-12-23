package com.bringyour.network.ui.login

import android.app.Application
import android.util.Log
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * What a wallet's sign-up bundle that can't be read leaves in the device's log:
 * that it couldn't, and nothing of it. Android's json errors quote the text that
 * they could not read, and the wallet's signature is in it.
 *
 * Run on the JVM by Robolectric with Android's own json; no sdk is touched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WalletCreateBundleLogTest {
    private val bundle = WalletCreateBundle("TAO", "ADDRESS-TEXT", "CHALLENGE-TEXT", "SIGNATURE-TEXT").toBase64Json()

    private fun linesOf(text: String): List<String> {
        ShadowLog.clear()
        assertNull(text.toWalletCreateBundle())
        return ShadowLog.getLogsForTag("WalletCreateBundle").map { "${it.msg}\n${Log.getStackTraceString(it.throwable)}" }
    }

    @Test
    fun `a bundle that is cut short leaves nothing of itself in the log`() {
        assertNotNull(bundle.toWalletCreateBundle())
        val lines = linesOf(bundle.dropLast(4))
        assertEquals(1, lines.size)
        assertEquals("", lines.filter { "-TEXT" in it || "SIGNATURE" in it || "blockchain" in it }.joinToString("\n"))
    }

    @Test
    fun `a text that is no bundle leaves nothing of itself in the log`() {
        val text = android.util.Base64.encodeToString("SIGNATURE-TEXT".toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
        val lines = linesOf(text)
        assertEquals(1, lines.size)
        assertEquals("", lines.filter { "-TEXT" in it || "SIGNATURE" in it }.joinToString("\n"))
    }
}
