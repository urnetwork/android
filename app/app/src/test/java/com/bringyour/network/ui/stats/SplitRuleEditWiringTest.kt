package com.bringyour.network.ui.stats

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A split rule's edit commits to storage before it returns, so no edit runs on
 * the main thread (Play Android vitals, 60 days to 12-02: the tap that added an
 * app rule, in a system call under DeviceLocal.addBlockActionOverride). The sdk
 * is native, so the wiring is read from the source.
 */
class SplitRuleEditWiringTest {

    private fun source(path: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/" + path) }
            .firstOrNull { it.isFile }
        assertNotNull(path, file)
        return file!!.readText()
    }

    private fun function(source: String, signature: String): String {
        val from = source.indexOf(signature)
        assertTrue(signature, 0 <= from)
        return source.substring(from, source.indexOf("\n    }\n", from))
    }

    @Test
    fun everyRuleEditRunsInTheBackground() {
        val viewModel = source("ui/stats/BlockActionsViewModel.kt")
        for (signature in listOf(
            "    private fun addOverride(",
            "    private fun removeOverride(",
            "    private fun replaceOverrides(",
        )) {
            val edit = function(viewModel, signature)
            assertTrue(edit, edit.contains("editOverrides("))
        }
        // the edits the device commits are made nowhere else
        for (call in listOf(".addBlockActionOverride(", ".removeBlockActionOverride(", ".setBlockActionOverrides(")) {
            assertEquals(call, 1, Regex(Regex.escape(call)).findAll(viewModel).count())
        }
        val editOverrides = function(viewModel, "    private fun editOverrides(")
        assertTrue(editOverrides, editOverrides.contains("deviceManager.editBlockActionOverridesInBackground("))
        // the rules are read again, off the main thread, once the edit is made
        assertTrue(editOverrides, editOverrides.contains("overridesSnapshot.request()"))
    }

    @Test
    fun theBackgroundIsOneThreadInOrder() {
        val deviceManager = source("DeviceManager.kt")
        assertTrue(deviceManager.contains("private val settingsEdits = Executors.newSingleThreadExecutor"))
        val edit = function(deviceManager, "    fun editBlockActionOverridesInBackground(")
        assertTrue(edit, edit.contains("settingsEdits.execute {"))
        assertTrue(edit, edit.indexOf("editBlockActionOverrides(live, persisted)") < edit.indexOf("done()"))
        // nothing else can make an edit on its caller's thread
        assertTrue(deviceManager.contains("    private fun editBlockActionOverrides("))
        assertFalse(deviceManager.contains("    fun editBlockActionOverrides("))
    }
}
