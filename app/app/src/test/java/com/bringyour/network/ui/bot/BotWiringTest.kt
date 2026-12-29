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
 * The run (T1, T11), the agents (T5, T6, T8), the sessions and harnesses (T2,
 * T9, T10), the runs in other harnesses (T19 to T22) and what's left open (T35
 * to T37), read from their sources: the Bot tab routes them, what they show
 * and do is the sdk's controllers' alone, and each word they show is in every
 * catalog the app ships with the English's placeholders.
 */
class BotWiringTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val ui get() = moduleDirectory("src/main/java/com/bringyour/network/ui")

    private fun source(path: String) = File(ui, path).readText()

    private val sources: List<File> by lazy {
        listOf("bot", "bot/run", "bot/attached", "bot/sessions", "bot/harnesses", "bot/agents", "bot/leftopen")
            .flatMap { File(ui, it).listFiles()!!.toList() }.filter { it.name.endsWith(".kt") }
    }

    @Test
    fun theBotTabRoutesTheRunAndWhatItOpens() {
        val host = source("MainNavHost.kt")
        for (screens in listOf("botRunScreens(navController, ", "botAgentsScreens(navController)", "botSessionsScreens(navController)", "botLeftOpenScreens(navController, ")) {
            assertEquals(screens, 1, host.split(screens).size - 1)
        }
        val run = source("bot/run/BotRunNavigation.kt")
        for (page in listOf(
            "BotSessionListRoute()", "BotHarnessesRoute()", "Route.BotModels", "BotAgentsFeedRoute", "Route.BotBalance", "BotProgramsRoute()", "BotLeftOpenRoute()",
        )) {
            assertTrue(page, run.contains("navigate($page)"))
        }
        // the harness and the app's lifecycle
        assertTrue(source("bot/BotRunViewModel.kt").contains("pages.run.controller?.setForeground(foreground)"))
    }

    /** `/open` alone is the sessions, and with words it is the files that match them. */
    @Test
    fun aFileThatIsAskedForByWordsOpensInTheEditor() {
        assertTrue(source("bot/BotRunScreen.kt").contains("if (it.id == Sdk.SidecarBotOpenFile) viewModel.findFile(it.text, session?.agentId.orEmpty()) else destinations.open(it)"))
        assertTrue(source("bot/BotRunViewModel.kt").contains("fun findFile(words: String, agentId: String) = files.show(words, agentId, exact = false)"))
    }

    @Test
    fun anAgentsRunOpensItsSessionInTheRun() {
        val routes = source("bot/agents/BotAgentsNavigation.kt")
        assertTrue(routes.contains("BotSessionOpener(navController) { open ->"))
        assertTrue(routes.contains("onRun = { run -> open(run, viewModel.name) },"))
        // the opener hands T1 the agent and returns to it
        val opener = source("bot/sessions/BotSessionsNavigation.kt")
        assertTrue(opener.contains("run?.selectSession(agentId)"))
        assertTrue(opener.contains("popBackStack(Route.BotHome, inclusive = false)"))
        // what a template's repository waits for: the person's connections, and its own page in Storage
        assertTrue(opener.contains("override fun connections() = navController.navigate(Route.ConnectedServices)"))
        assertTrue(opener.contains("currentBackStackEntry?.savedStateHandle?.set(WANTED_REPOSITORY_PAGE, key)"))
    }

    @Test
    fun onlyTheSdksControllersReadAndDoWhatTheseScreensShow() {
        // a drawing may name the sdk's constants, and nothing else of it
        val reaching = sources.filter { Regex("""import com\.bringyour\.sdk\.(?!Sdk\n)""").containsMatchIn(it.readText()) }.map { it.name }.sorted()
        assertEquals(
            listOf(
                "BotAgentAddress.kt", "BotAgentsController.kt", "BotAttachedController.kt", "BotCalendarOffers.kt", "BotHarnessesController.kt", "BotLeftOpenController.kt",
                "BotLeftOpenNavigation.kt", "BotPageViewModel.kt", "BotQuestion.kt", "BotRunActs.kt", "BotRunConnect.kt", "BotRunController.kt", "BotRunPages.kt",
                "BotSessionsController.kt", "BotThreadController.kt", "LeftOpenNotice.kt",
            ),
            reaching,
        )
        // each of these holds its controller's reading beside what it draws (e9cb15ad1, aaae2b5c6, a4c263cb2, 7256bac55,
        // 414d794a0): what draws takes the reading, and nothing of the sdk
        val drawn = Regex("""@Composable\n(?:@.*\n)*(?:(?:private|internal) )?fun [^{=]*""")
        for (name in listOf("BotAgentAddress.kt", "BotCalendarOffers.kt", "BotRunActs.kt", "BotRunConnect.kt", "LeftOpenNotice.kt")) {
            val source = sources.single { it.name == name }.readText()
            val types = Regex("""import com\.bringyour\.sdk\.(?!Sdk\n)(\w+)""").findAll(source).map { it.groupValues[1] }.toList()
            for (head in drawn.findAll(source)) for (type in types) assertFalse("$name $type", Regex("""\b$type\b""").containsMatchIn(head.value))
        }
        // a harness is the controller's, and so is each answer the core gives
        for (forbidden in listOf("newHarness(", ".harness(", ".continue_(", ".manage(", ".attach(", ".abort(", ".registerRemoteKey(", "JSONObject", "SidecarJson")) {
            // the answer to another device's dialog is written as the core takes it, and nothing is read from one
            val writes = if (forbidden == "JSONObject") listOf("BotRemoteSession.kt") else emptyList()
            assertEquals(forbidden, writes, sources.filter { it.readText().contains(forbidden) }.map { it.name })
        }
        val answers = sources.single { it.name == "BotRemoteSession.kt" }.readText()
        assertEquals(
            listOf("JSONObject\n", "JSONObject().put(name, value).toString()"),
            Regex("""JSONObject(\n|.*toString\(\))""").findAll(answers).map { it.value }.toList(),
        )
        // what the person writes and what a run shows is never logged
        assertEquals(listOf<String>(), sources.filter { Regex("""\bLog\.[a-z]\(""").containsMatchIn(it.readText()) }.map { it.name })
    }

    @Test
    fun aKeyIsDecidedOnTheReviewThatShows() {
        val screen = source("bot/harnesses/BotHarnessesScreen.kt")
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

    private fun words(files: List<File>, kind: String): Set<String> =
        files.flatMap { Regex("""R\.$kind\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()

    @Test
    fun everyWordOfTheseScreensIsInEveryCatalogWithItsPlaceholders() {
        val catalogs = moduleDirectory("src/main/res").listFiles()!!
            .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }
            .associate { it.name to catalog(File(it, "strings.xml")) }
        assertEquals(22, catalogs.size)
        val base = catalogs.getValue("values")
        for (id in words(sources, "string")) {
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
        for (id in words(sources, "plurals")) {
            val english = base.plurals[id]
            assertNotNull(id, english)
            for ((name, catalog) in catalogs) {
                val forms = catalog.plurals[id]
                assertNotNull("$name $id", forms)
                assertTrue("$name $id", forms!!.values.all { it.isNotBlank() })
                assertEquals("$name $id", placeholders(english!!.getValue("other")), placeholders(forms["other"].orEmpty()))
            }
        }
        // no word of these screens is left that nothing says
        val everywhere = moduleDirectory("src").walk().filter { it.name.endsWith(".kt") }.toList()
        val said = words(everywhere, "string") + words(everywhere, "plurals")
        val own = listOf("bot_run_", "bot_sessions_", "bot_harness", "remote_harnesses_", "bot_agent", "bot_left_open_", "attached_")
        assertEquals(listOf<String>(), (base.strings.keys + base.plurals.keys).filter { id -> own.any(id::startsWith) && id !in said }.sorted())
    }
}
