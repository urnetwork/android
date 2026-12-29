package com.bringyour.network.ui.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The developer screen shows logs and measurements and changes nothing about
 * how the connection picks or drops providers. A switch for that, left
 * changed, weakens a person's connection with nothing on screen to say so.
 */
class DeveloperScreenTest {
    private fun file(path: String): File {
        val file = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.exists() }
        assertNotNull(path, file)
        return file!!
    }

    private fun source(name: String): String =
        file("src/main/java/com/bringyour/network/ui/settings/$name").readText()

    /**
     * No shipped source overrides the sdk's reliability settings or acts on a
     * single exit. The app's probe of all exits on wake is no override.
     */
    @Test
    fun noSourceOverridesTheConnection() {
        val sources = file("src/main/java").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(100 < sources.size)
        val override = Regex(
            "\\breliabilitySettings\\s*=[^=]|\\bsetReliabilitySettings\\(|" +
                "\\b(resetReliabilitySettings|dropExit|stallExit|migrateExit|shuffleExits|simulateNetworkChange)\\(",
        )
        for (source in sources) {
            val found = override.find(source.readText())
            assertEquals(source.name, null, found?.value)
        }
    }

    @Test
    fun theScreenKeepsTheLogsAndTheReadout() {
        val screen = source("DeveloperScreen.kt")
        for (part in listOf(
            "R.string.dev_export_all_logs", "R.string.dev_export_redacted_logs", "R.string.dev_choose_logs",
            "R.string.dev_clear_logs", "DeveloperVerbositySetting(", "DeveloperIpFamilySetting(",
            "R.string.dev_measurements", "R.string.dev_reset_measurements", "R.string.dev_exits",
            "DeveloperExitRow(exit)", "R.string.dev_refresh",
        )) {
            assertTrue("the developer screen lost $part", screen.contains(part))
        }
        // the only switches left are the debug build's: the five tabs', which the gate below keeps out of every other
        // build (a0039c39e), and the sample earnings
        val shell = "private fun SidecarShellSetting("
        val earnings = "private fun EarningsSampleDataSettings()"
        assertTrue(screen.indexOf(shell) in 1..<screen.indexOf(earnings))
        assertFalse(screen.substringBefore(shell).contains("URSwitch("))
        assertEquals(1, screen.substringAfter(shell).substringBefore(earnings).split("URSwitch(").size - 1)
        assertEquals(1, screen.substringBefore(shell).split("SidecarShellSetting(").size - 1)
        assertTrue(screen.contains("if (BetaChannel.developerShellAllowed) {\n        SidecarShellSetting("))
    }

    @Test
    fun recoveryTimesReadAsDurations() {
        for ((millis, expected) in listOf(
            0L to "0ms", 1L to "1ms", 999L to "999ms", 1_000L to "1s",
            1_500L to "1.5s", 30_000L to "30s", 60_000L to "1m", 300_000L to "5m",
        )) {
            assertEquals(expected, formatDurationMillis(millis))
        }
    }
}
