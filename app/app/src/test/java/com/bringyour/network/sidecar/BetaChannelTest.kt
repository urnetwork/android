package com.bringyour.network.sidecar

import com.bringyour.network.BuildConfig
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The store's test build, read from the sources: the switch is off unless the
 * release step turns it on, only the Play flavor can, and only BetaChannel
 * reads it (QD-1902; Q15). It opens nothing: the developer switch is not in it.
 */
class BetaChannelTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.exists() }
            assertNotNull("$path not found", file)
            return file!!
        }

        private const val SOURCE_DIR = "src/main/java/com/bringyour/network"

        private fun source(path: String) = moduleFile("$SOURCE_DIR/$path").readText()

        private fun mainSources(): List<File> = moduleFile(SOURCE_DIR).walkTopDown()
            .filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
            .toList()

        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }
    }

    @Test
    fun theSwitchIsOffUnlessTheReleaseStepTurnsItOnAndOnlyPlayHasIt() {
        val gradle = moduleFile("build.gradle").readText()
        // absent, the property reads false: every production build as today
        assertTrue(gradle.contains("(project.findProperty('urnetworkBetaTestChannel') ?: 'false').toString()"))
        assertTrue(gradle.contains("if (!(urnetworkBetaTestChannel in ['true', 'false'])) {"))
        val fields = Regex("""buildConfigField "boolean", "URNETWORK_BETA_TEST_CHANNEL", (\S+)""")
            .findAll(gradle).map { it.groupValues[1] }.toList()
        // one per flavor: github, play, solana_dapp, ethos_dapp
        assertEquals(4, fields.size)
        assertEquals(listOf("urnetworkBetaTestChannel"), fields.filter { it != "'false'" })
        val flavors = gradle.substringAfter("productFlavors {")
        val play = between(flavors, "play {", "solana_dapp {")
        assertTrue(play.contains("""buildConfigField "boolean", "URNETWORK_BETA_TEST_CHANNEL", urnetworkBetaTestChannel"""))
    }

    @Test
    fun aBuildOtherThanPlayNeverHasTheSwitch() {
        if (BuildConfig.FLAVOR != "play") {
            assertFalse(BuildConfig.URNETWORK_BETA_TEST_CHANNEL)
        }
    }

    @Test
    fun theStoresTestBuildHasNoDeveloperSwitch() {
        assertEquals(BuildConfig.DEBUG && !BuildConfig.URNETWORK_BETA_TEST_CHANNEL, BetaChannel.developerShellAllowed)
    }

    @Test
    fun onlyBetaChannelReadsTheSwitch() {
        val readers = mainSources().filter { it.readText().contains("URNETWORK_BETA_TEST_CHANNEL") }
        assertEquals(listOf("BetaChannel.kt"), readers.map { it.name })
        assertTrue(source("sidecar/BetaChannel.kt").contains("get() = BuildConfig.URNETWORK_BETA_TEST_CHANNEL"))
    }
}
