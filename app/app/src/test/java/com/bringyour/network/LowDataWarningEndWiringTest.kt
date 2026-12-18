package com.bringyour.network

import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The "running low on data" warning goes as soon as new data arrives (owner,
 * 2026-12-04). The rule is the sdk's (lowDataWarningEndedForBalance, tested
 * there); MainApplication is an Android component, so its use is read from the
 * source. Before, the alert and the notification stayed until the user closed
 * them.
 */
class LowDataWarningEndWiringTest {

    private fun function(path: String, signature: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/" + path) }
            .firstOrNull { it.isFile }
        assertNotNull(path, file)
        val source = file!!.readText()
        val from = source.indexOf(signature)
        assertTrue(signature, 0 <= from)
        return source.substring(from, source.indexOf("\n    }\n", from))
    }

    private fun assertInOrder(text: String, vararg parts: String) {
        var from = 0
        for (part in parts) {
            val at = text.indexOf(part, from)
            assertTrue("$part, in order", 0 <= at)
            from = at + part.length
        }
    }

    @Test
    fun theWarningGoesWhenNewDataArrives() {
        val forBalance = function("MainApplication.kt", "    fun showLowDataWarningForBalance(")
        assertInOrder(
            forBalance,
            "val localState = deviceManager.asyncLocalState?.localState",
            "val warning = Sdk.lowDataWarningForBalance(localState, result)",
            "val ended = warning == null && Sdk.lowDataWarningEndedForBalance(localState, result)",
            "if (warning == null && !ended) return",
            "mainHandler.post {",
            "if (device === signedInDevice) {",
            "if (warning != null) {",
            "showLowDataWarning(warning)",
            "} else {",
            "dismissLowDataWarning()",
        )
        // the alert and the notification, both
        val dismiss = function("MainApplication.kt", "    fun dismissLowDataWarning() {")
        assertInOrder(dismiss, "lowDataWarning.value = null", ".cancel(LOW_DATA_WARNING_NOTIFICATION_ID)")
    }
}
