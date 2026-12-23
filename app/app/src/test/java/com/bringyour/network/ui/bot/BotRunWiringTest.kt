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
        val home = source("BotHomeScreen.kt")
        assertTrue(home.contains("BotRunScreen("))
        // the pills' screens: T4, T7 and T5, and T9, T2 and T13 (ui/bot/sessions)
        for (open in listOf("openModels", "openBalance", "openAgents", "openSessions", "openHarnesses", "openPrograms")) {
            assertTrue(open, home.contains("$open = $open,"))
        }
        assertTrue(home.contains("openPrivacy = openPrivacy,"))
        assertTrue(home.contains("openLeftOpen = openLeftOpen,"))
        assertTrue(source("BotRunScreen.kt").contains("openPrivacy = openPrivacy,"))
        assertFalse(home.contains("SidecarAreaScreen"))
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
        runSources.flatMap { Regex("""R\.$kind\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()

    @Test
    fun everyWordOfTheRunIsInEveryCatalogWithItsPlaceholders() {
        val catalogs = moduleDirectory("src/main/res").listFiles()!!
            .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }
            .associate { it.name to catalog(File(it, "strings.xml")) }
        assertEquals(22, catalogs.size)
        val used = uses("string")
        val own = used.filter { it.startsWith("bot_run_") }
        assertEquals(72, own.size)
        // the session's Work: its bar, its plan cards and T25
        val work = used.filter { it.startsWith("bot_work_") }
        assertEquals(31, work.size)
        val harness = used.filter { it.startsWith("bot_harness_") }
        assertEquals(5, harness.size)
        val waits = used.filter { it.startsWith("bot_wait_") }
        assertEquals(8, waits.size)
        val deadlines = used.filter { it.startsWith("bot_deadline_") }
        assertEquals(20, deadlines.size)
        // and the app's shared words, with the Models pill's T4 title and the agent pill's before its count is read,
        // the session pill's T9 title and the programs pill's T13 one
        assertEquals(
            setOf(
                "back", "bot_programs_title", "bot_sessions_title", "bot_thr_title", "cancel", "collapsed", "expanded", "models_title", "no",
                "delivery_review_blocker", "delivery_review_check", "delivery_review_dont_send", "delivery_review_failed",
                "delivery_review_major", "delivery_review_minor", "delivery_review_passed", "delivery_review_reading",
                "delivery_review_send_anyway", "retry",
                "change", "close", "continue_txt", "off", "on", "save", "send", "settings", "support_agents", "try_again", "yes",
                "attached_title", "models_team_tee_floor", "models_tee_only_active", "models_not_allowed",
            ),
            used - own.toSet() - work.toSet() - harness.toSet() - waits.toSet() - deadlines.toSet(),
        )
        val base = catalogs.getValue("values")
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
        // the Work's counts, in each language's forms: every form there, and other with English's number
        val plurals = uses("plurals")
        assertEquals(10, plurals.size)
        assertTrue(plurals.all { it.startsWith("bot_work_") })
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
        // no word of the run is left that nothing uses
        assertEquals(
            listOf<String>(),
            base.strings.keys.filter { (it.startsWith("bot_run_") || it.startsWith("bot_work_")) && it !in used },
        )
        assertEquals(listOf<String>(), base.plurals.keys.filter { it.startsWith("bot_work_") && it !in plurals })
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
