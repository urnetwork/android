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
 * app rule, in a system call under DeviceLocal.addBlockActionOverride). The
 * edits are the sdk's controllers' actions (SplitRulesViewController,
 * AppSplitViewController). The sdk is native, so the wiring is read from the
 * source.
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
        // every controller action that writes the device's rules runs in edit,
        // off the main thread
        for (call in listOf(
            "it.runQuickAction(",
            "it.createHostRule(",
            "it.updateHostRule(",
            "it.removeRule(",
            "it.applyPreset(",
            "it.setAppMode(",
        )) {
            val at = viewModel.indexOf(call)
            assertTrue(call, 0 <= at)
            val line = viewModel.substring(viewModel.lastIndexOf('\n', at), at)
            assertTrue(line, line.contains("edit(splitRulesVc) {") || line.contains("edit(appSplitVc) {"))
            assertEquals(call, 1, Regex(Regex.escape(call)).findAll(viewModel).count())
        }
        // the device's rules are written nowhere else
        for (call in listOf(".addBlockActionOverride(", ".removeBlockActionOverride(", ".setBlockActionOverrides(")) {
            assertEquals(call, 0, Regex(Regex.escape(call)).findAll(viewModel).count())
        }
        val edit = function(viewModel, "    private fun <T> edit(")
        assertTrue(edit, edit.contains("viewModelScope.launch(ruleEdits)"))
    }

    @Test
    fun theBackgroundIsOneThreadInOrder() {
        val viewModel = source("ui/stats/BlockActionsViewModel.kt")
        assertTrue(viewModel.contains("private val ruleEdits = Dispatchers.Default.limitedParallelism(1)"))
        // the app never edits the stored rules itself: the sdk's controllers do
        val deviceManager = source("DeviceManager.kt")
        assertFalse(deviceManager.contains("fun editBlockActionOverrides"))
    }
}
