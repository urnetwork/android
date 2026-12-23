package com.bringyour.network.ui.bot.sessions

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * T9, T10, T2, T5, T6, T8 and T13's entry, read from their sources: the Bot tab routes
 * them (T13's page itself is ui/bot/programs), an agent's card (T8) opens a
 * run's session through them, what they show and do is the sdk's controllers'
 * alone, and each word they show is in every catalog the app ships with the
 * English's placeholders.
 */
class BotSessionsWiringTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val ui get() = moduleDirectory("src/main/java/com/bringyour/network/ui")

    private fun sourcesOf(path: String): List<File> = File(ui, path).listFiles()!!.filter { it.name.endsWith(".kt") }

    private val sources: List<File> get() = sourcesOf("bot/sessions") + sourcesOf("bot/harnesses") +
        // T1 hands its harness over there until it is on its own controller
        sourcesOf("bot/agents").filter { it.name != "BotHarnessHolder.kt" }

    @Test
    fun theBotTabRoutesTheSessionsTheHarnessesAndThePrograms() {
        val host = File(ui, "MainNavHost.kt").readText()
        assertTrue(host.contains("openSessions = { navController.navigate(BotSessionListRoute) },"))
        assertTrue(host.contains("openHarnesses = { navController.navigate(BotHarnessesRoute) },"))
        assertTrue(host.contains("openPrograms = { navController.navigate(BotProgramsRoute()) },"))
        assertTrue(host.contains("botSessionsScreens(navController)"))
        assertTrue(host.contains("agentsPane = { modifier -> BotAgentsPane(navController, modifier) },"))
        assertTrue(host.contains("botAgentsScreens(navController)"))
    }

    @Test
    fun anAgentsCardOpensARunsSessionInTheRunScreen() {
        val routes = File(ui, "bot/agents/BotAgentsNavigation.kt").readText()
        assertTrue(routes.contains("BotSessionOpener(navController) { open ->"))
        assertTrue(routes.contains("onRun = { run -> open(run, viewModel.name) },"))
        // the opener hands T1 the agent and returns to it
        val opener = File(ui, "bot/sessions/BotSessionsNavigation.kt").readText()
        assertTrue(opener.contains("run?.selectSession(agentId)"))
        assertTrue(opener.contains("popBackStack(Route.BotHome, inclusive = false)"))
    }

    @Test
    fun onlyTheSdksControllersReadAndDoWhatTheseScreensShow() {
        val reaching = sources.filter { it.readText().contains("import com.bringyour.sdk.") }.map { it.name }.sorted()
        assertEquals(listOf("BotAgentsController.kt", "BotHarnessesController.kt", "BotSessionsController.kt"), reaching)
        val opening = sources.filter { Regex("""\.open\w+ViewController\(""").containsMatchIn(it.readText()) }.map { it.name }.sorted()
        assertEquals(listOf("BotAgentsViewModel.kt", "BotHarnessesViewModel.kt", "BotSessionsViewModel.kt"), opening)
        // a Harness opened here would take the place of the one T1 shows, and nothing here asks one by itself
        for (forbidden in listOf("newHarness(", ".harness(", ".continue_(", ".manage(", ".attach(", ".steer(", ".abort(", ".registerRemoteKey(", "JSONObject", "SidecarJson")) {
            assertTrue(forbidden, sources.none { it.readText().contains(forbidden) })
        }
    }

    @Test
    fun aKeyIsDecidedOnTheReviewThatShows() {
        val screen = File(ui, "bot/harnesses/BotHarnessesScreen.kt").readText()
        assertEquals(1, Regex("""actions\.decideKey\(key\.review, true\)""").findAll(screen).count())
        assertTrue(screen.contains("R.string.bot_harnesses_key_scope"))
        assertFalse(screen.contains("rememberSaveable { mutableStateOf<BotHarnessKey"))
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
        sources.flatMap { Regex("""R\.$kind\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()

    // T13's words are its own page's (ui/bot/programs, ProgramsWiringTest); its route stays registered here
    private fun ownWord(id: String) = listOf("bot_sessions_", "bot_harnesses_", "remote_harnesses_", "bot_agents_", "bot_agent_").any(id::startsWith)

    @Test
    fun everyWordOfTheseScreensIsInEveryCatalogWithItsPlaceholders() {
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
            setOf("bot_harnesses_agents", "bot_agent_run_entries", "bot_agent_thread_messages", "bot_agents_active", "bot_agents_more_replies"),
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
        // no word of these screens is left that nothing uses, but where another screen says it too, as moving a storage
        // does with an agent's addresses (ST7)
        val elsewhere = ui.walk().filter { it.name.endsWith(".kt") && it.parentFile!!.name !in setOf("sessions", "harnesses") }
            .flatMap { Regex("""R\.(?:string|plurals)\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()
        assertEquals(listOf("bot_agent_addresses"), (base.strings.keys + base.plurals.keys).filter { ownWord(it) && it !in used && it !in plurals && it !in elsewhere })
    }
}
