package com.bringyour.network.ui.connect

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app's connect view model asks the sdk whether a profile keeps a fixed
 * IP (Sdk.isFixedIpPerformanceProfile), read from the source: the sdk's rule is
 * native, which these JVM tests do not load, so ConnectViewModelTest gives the
 * view model its own rule, and what the view model does with the answer is
 * ConnectViewModelTest's.
 */
class ConnectViewModelWiringTest {

    private fun source(name: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/$name") }
            .firstOrNull { it.isFile }
        assertNotNull(name, file)
        return file!!.readText()
    }

    // the text from `start` to the end of its block, failing when it is missing
    private fun block(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("missing $start", 0 <= from)
        val to = source.indexOf(end, from + start.length)
        assertTrue("missing after $start: $end", 0 <= to)
        return source.substring(from, to)
    }

    @Test
    fun theAppsViewModelAsksTheSdkWhetherTheProfileKeepsAFixedIp() {
        val viewModel = source("ui/connect/ConnectViewModel.kt")
        val injected = block(viewModel, "    @Inject\n    constructor(", "\n    )\n")
        assertTrue(injected, injected.contains("isFixedIpProfile = { Sdk.isFixedIpPerformanceProfile(it) },"))
        // the sdk's rule is reached only through the constructor's argument
        assertEquals(1, Regex(Regex.escape("Sdk.isFixedIpPerformanceProfile(")).findAll(viewModel).count())
        val load = block(viewModel, "    private fun loadPerformanceProfile() {", "\n    }\n")
        assertTrue(load, load.contains("fixedIpSize = isFixedIpProfile(performanceProfile)"))
    }
}
