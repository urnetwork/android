package com.bringyour.network.ui.bot.sessions

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * T9, T10, T2 and T13's entry, read from their sources: the Bot tab routes
 * them (T13's page itself is ui/bot/programs), an agent's card (T8) opens a run's session through them, only the
 * list's view model reaches the sdk and only through the Harness T1 opened,
 * Continue is asked from one place, and each word they show is in every
 * catalog the app ships with the English's placeholders.
 */
class BotSessionsWiringTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val ui get() = moduleDirectory("src/main/java/com/bringyour/network/ui")

    private val sessionsSources: List<File> get() = File(ui, "bot/sessions").listFiles()!!.filter { it.name.endsWith(".kt") }

    @Test
    fun theBotTabRoutesTheSessionsTheHarnessesAndThePrograms() {
        val host = File(ui, "MainNavHost.kt").readText()
        assertTrue(host.contains("openSessions = { navController.navigate(BotSessionListRoute) },"))
        assertTrue(host.contains("openHarnesses = { navController.navigate(BotHarnessesRoute) },"))
        assertTrue(host.contains("openPrograms = { navController.navigate(BotProgramsRoute()) },"))
        assertTrue(host.contains("botSessionsScreens(navController)"))
    }

    @Test
    fun anAgentsCardOpensARunsSessionInTheRunScreen() {
        val routes = File(ui, "bot/agents/BotAgentsNavigation.kt").readText()
        assertTrue(routes.contains("BotSessionOpener(navController) { open ->"))
        assertTrue(routes.contains("override fun openRun(run: String) = open(run, name)"))
        assertTrue(File(ui, "bot/agents/BotAgentCardScreen.kt").readText().contains("actions.openRun(run.run)"))
        // the opener hands T1 the agent and returns to it
        val opener = File(ui, "bot/sessions/BotSessionsNavigation.kt").readText()
        assertTrue(opener.contains("run?.selectSession(selected)"))
        assertTrue(opener.contains("navController.popBackStack(Route.BotHome, inclusive = false)"))
    }

    @Test
    fun onlyTheListsViewModelReachesTheSdkThroughTheRunScreensHarness() {
        val reaching = sessionsSources.filter { it.readText().contains("import com.bringyour.sdk.") }.map { it.name }.sorted()
        assertEquals(listOf("BotSessionListViewModel.kt"), reaching)
        // opening a Harness makes it the Sidecar's foreground one, which is T1's to do
        assertTrue(sessionsSources.none { it.readText().contains("newHarness(") })
        // Continue is asked in one place: the person's Switch
        assertEquals(1, sessionsSources.sumOf { Regex("""\.continue_\(""").findAll(it.readText()).count() })
    }

    @Test
    fun joinIsLimitedToOneWatchAndOrdinaryPrompts() {
        val adapter = File(ui, "bot/sessions/BotSessionListViewModel.kt").readText().substringAfter("private class SdkBotSessionLink(")
        for (expected in listOf("harness.join(holder, run)", "harness.watch(holder,", "harness.prompt(id, text)", "harness.unmanage(holder)", "subscription?.close()")) {
            assertTrue(expected, adapter.contains(expected))
        }
        for (forbidden in listOf(".manage(", ".attach(", ".steer(", ".followUp(", ".abort(", ".respondUi(", ".continue_(", "newHarness(")) {
            assertTrue(forbidden, !adapter.contains(forbidden))
        }
    }

    @Test
    fun keyReviewUsesOnlyTheExistingForegroundHarnessAndOneExactDecision() {
        val adapter = File(ui, "bot/sessions/BotSessionListViewModel.kt").readText()
        val source = adapter.substringAfter("fun remoteKey(): BotHarnessKeySource?").substringBefore("override fun searchVerified(")
        for (expected in listOf("isCurrent(active.scope)", "active.enrollment.verifiedForRead()", "active.harness.previewRemoteKey()", "active.harness.registerRemoteKey(reference, confirmed)")) {
            assertTrue(expected, source.contains(expected))
        }
        for (call in listOf(".previewRemoteKey(", ".registerRemoteKey(")) {
            assertEquals(1, sessionsSources.sumOf { Regex(Regex.escape(call)).findAll(it.readText()).count() })
        }
        val sheet = File(ui, "bot/sessions/BotSessionListScreen.kt").readText().substringAfter("private fun BotHarnessKeyRegistration(")
        for (expected in listOf("onClick = model::preview", "shown.network", "shown.device", "shown.fingerprint", "model.decide(shown, false)", "model.decide(shown, true)")) {
            assertTrue(expected, sheet.contains(expected))
        }
        assertTrue(!sheet.contains("reference") && !sheet.contains("rememberSaveable"))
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
        sessionsSources.flatMap { Regex("""R\.$kind\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()

    // T13's words are its own page's (ui/bot/programs, ProgramsWiringTest); its route stays registered here
    private fun ownWord(id: String) = id.startsWith("bot_sessions_") || id.startsWith("bot_harnesses_")

    @Test
    fun everyWordOfTheSessionsIsInEveryCatalogWithItsPlaceholders() {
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
        assertEquals(setOf("bot_harnesses_agents"), plurals)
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
        // no word of these screens is left that nothing uses
        assertEquals(listOf<String>(), base.strings.keys.filter { ownWord(it) && it !in used })
        assertEquals(listOf<String>(), base.plurals.keys.filter { ownWord(it) && it !in plurals })
    }
}
