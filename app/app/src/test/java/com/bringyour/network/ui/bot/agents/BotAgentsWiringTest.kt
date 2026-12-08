package com.bringyour.network.ui.bot.agents

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * T5, T6 and T8's wiring, read from their sources: the Bot tab routes them,
 * only the view model and the Harness T1 hands over reach the sdk, and each
 * word they show is in every catalog the app ships with the English's
 * placeholders.
 */
class BotAgentsWiringTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val ui get() = moduleDirectory("src/main/java/com/bringyour/network/ui")

    private val agentsSources: List<File> get() = File(ui, "bot/agents").listFiles()!!.filter { it.name.endsWith(".kt") }

    @Test
    fun theBotTabRoutesTheFeedAndTheCards() {
        val host = File(ui, "MainNavHost.kt").readText()
        assertTrue(host.contains("openAgents = { navController.navigate(BotAgentsFeedRoute) },"))
        assertTrue(host.contains("agentsPane = { modifier -> BotAgentsPane(navController, modifier) },"))
        assertTrue(host.contains("botAgentsScreens(navController)"))
    }

    @Test
    fun onlyTheViewModelAndTheHarnessHolderReachTheSdk() {
        val reaching = agentsSources.filter { it.readText().contains("import com.bringyour.sdk.") }.map { it.name }.sorted()
        assertEquals(listOf("BotAgentsViewModel.kt", "BotHarnessHolder.kt"), reaching)
        // T8 reads runs through T1's Harness, never one of its own
        assertTrue(agentsSources.none { it.readText().contains("newHarness(") })
    }

    // each catalog's strings, its plurals' forms by quantity, and the marks it keeps the same in every language
    private class Catalog(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>, val fixed: Set<String>)

    private fun catalog(file: File): Catalog {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val nodes = root.childNodes
        val elements = (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
        val strings = elements.filter { it.tagName == "string" }
        return Catalog(
            strings = strings.associate { it.getAttribute("name") to it.textContent },
            plurals = elements.filter { it.tagName == "plurals" }.associate { plural ->
                val items = plural.getElementsByTagName("item")
                plural.getAttribute("name") to (0 until items.length).map { items.item(it) as Element }
                    .associate { it.getAttribute("quantity") to it.textContent }
            },
            fixed = strings.filter { it.getAttribute("translatable") == "false" }.map { it.getAttribute("name") }.toSet(),
        )
    }

    private fun placeholders(text: String) = Regex("""%\d+\$[ds]""").findAll(text).map { it.value }.toSortedSet().toList()

    private fun uses(kind: String): Set<String> =
        agentsSources.flatMap { Regex("""R\.$kind\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()

    private fun ownWord(id: String) = id.startsWith("bot_agents_") || id.startsWith("bot_agent_")

    @Test
    fun everyWordOfTheAgentsIsInEveryCatalogWithItsPlaceholders() {
        val catalogs = moduleDirectory("src/main/res").listFiles()!!
            .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }
            .associate { it.name to catalog(File(it, "strings.xml")) }
        assertEquals(22, catalogs.size)
        val base = catalogs.getValue("values")
        val used = uses("string")
        for (id in used) {
            val english = base.strings[id]
            assertNotNull(id, english)
            for ((name, catalog) in catalogs) {
                // a mark the same in every language is the default catalog's alone
                val text = if (id in base.fixed) english else catalog.strings[id]
                assertNotNull("$name $id", text)
                assertTrue("$name $id", text!!.isNotBlank())
                assertEquals("$name $id", placeholders(english!!), placeholders(text))
            }
        }
        // the counts, in each language's forms: every form there, and other with English's number
        val plurals = uses("plurals")
        assertEquals(
            setOf("bot_agent_run_entries", "bot_agent_thread_messages", "bot_agents_active", "bot_agents_more_replies"),
            plurals,
        )
        for (id in plurals) {
            val english = base.plurals[id]
            assertNotNull(id, english)
            for ((name, catalog) in catalogs) {
                val forms = catalog.plurals[id]
                assertNotNull("$name $id", forms)
                assertTrue("$name $id", forms!!.values.all { it.isNotBlank() })
                assertEquals("$name $id", placeholders(english!!.getValue("other")), placeholders(forms["other"].orEmpty()))
            }
        }
        // no word of the agents' screens is left that nothing uses
        assertEquals(listOf<String>(), base.strings.keys.filter { ownWord(it) && it !in used })
        assertEquals(listOf<String>(), base.plurals.keys.filter { ownWord(it) && it !in plurals })
    }
}
