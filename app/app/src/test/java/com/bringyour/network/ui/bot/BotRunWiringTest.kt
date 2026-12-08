package com.bringyour.network.ui.bot

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * T1's wiring, read from its sources: the Bot tab opens it, only its view
 * model reaches the sdk, the Harness hears the app's lifecycle, and each word
 * it shows is in every catalog the app ships with the English's placeholders.
 */
class BotRunWiringTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val bot get() = moduleDirectory("src/main/java/com/bringyour/network/ui/bot")

    // T1's own sources
    private val runSources: List<File>
        get() = bot.listFiles()!!.filter {
            it.name.startsWith("BotRun") || it.name == "BotTerminal.kt" || it.name == "BotTerminalContent.kt"
        }

    private fun source(name: String) = File(bot, name).readText()

    @Test
    fun theBotTabOpensTheRun() {
        assertTrue(source("BotHomeScreen.kt").contains("BotRunScreen()"))
        assertFalse(source("BotHomeScreen.kt").contains("SidecarAreaScreen"))
    }

    @Test
    fun onlyTheViewModelReachesTheSdk() {
        val reaching = runSources.filter { it.readText().contains("import com.bringyour.sdk.") }.map { it.name }
        assertEquals(listOf("BotRunViewModel.kt"), reaching)
    }

    @Test
    fun theHarnessOpensAsAPhonesAndHearsTheAppsLifecycle() {
        val viewModel = source("BotRunViewModel.kt")
        assertTrue(viewModel.contains("sidecar.newHarness(BotRunJson.harnessSettings(workspace.absolutePath, foreground))"))
        assertTrue(viewModel.contains("ProcessLifecycleOwner.get().lifecycle.currentStateFlow.collect"))
        assertTrue(viewModel.contains("model.setForeground(it.isAtLeast(Lifecycle.State.STARTED))"))
        assertTrue(viewModel.contains("harness?.setForeground(foreground)"))
        // an acknowledgment is the shown text's, never RespondUi's
        assertTrue(viewModel.contains("sidecar.ackDisclosureShown(disclosure.id, disclosure.version, disclosure.revision, disclosure.locale)"))
        assertFalse(viewModel.contains("acknowledged"))
    }

    @Test
    fun aSearchesLineComesFromThePolicyNeverTheEvent() {
        val content = source("BotTerminalContent.kt")
        assertTrue(content.contains("ui.disclosures[search.disclosureId]"))
        assertFalse(source("BotRunEvents.kt").contains("\"summary\""))
    }

    // each catalog's strings
    private fun catalog(file: File): Map<String, String> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val nodes = root.childNodes
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
            .filter { it.tagName == "string" }
            .associate { it.getAttribute("name") to it.textContent }
    }

    private fun placeholders(text: String) = Regex("""%\d+\$[ds]""").findAll(text).map { it.value }.toSortedSet().toList()

    @Test
    fun everyWordOfTheRunIsInEveryCatalogWithItsPlaceholders() {
        val catalogs = moduleDirectory("src/main/res").listFiles()!!
            .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }
            .associate { it.name to catalog(File(it, "strings.xml")) }
        assertEquals(22, catalogs.size)
        val used = runSources.flatMap { Regex("""R\.string\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()
        val own = used.filter { it.startsWith("bot_run_") }
        assertEquals(70, own.size)
        // and the app's shared words
        assertEquals(setOf("cancel", "no", "send", "try_again", "yes"), used - own.toSet())
        val base = catalogs.getValue("values")
        for (id in used) {
            val english = base[id]
            assertNotNull(id, english)
            for ((name, strings) in catalogs) {
                val text = strings[id]
                assertNotNull("$name $id", text)
                assertTrue("$name $id", text!!.isNotBlank())
                assertEquals("$name $id", placeholders(english!!), placeholders(text))
            }
        }
        // no word of the run is left that nothing uses
        assertEquals(listOf<String>(), base.keys.filter { it.startsWith("bot_run_") && it !in used })
    }

    @Test
    fun everyLimitIsASettingsField() {
        // QD-702: the screen model and the fold take their bounds from BotRunSettings
        for (name in listOf("BotRunScreenModel.kt", "BotTerminal.kt")) {
            assertTrue(name, source(name).contains("settings."))
        }
        assertTrue(source("BotRunSettings.kt").contains("fun default() = BotRunSettings("))
    }
}
