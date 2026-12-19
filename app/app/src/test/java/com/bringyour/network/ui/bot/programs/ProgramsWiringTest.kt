package com.bringyour.network.ui.bot.programs

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * T13 read from its sources: the programs pill's route draws this page,
 * only its view model reaches the sdk, and only through Programs()' List,
 * AddListener and Subscribe, each read checked against the sign-in and the
 * member's enrollment; the page offers no act yet; and each word it shows is
 * in every catalog the app ships with the English's placeholders.
 */
class ProgramsWiringTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val ui get() = moduleDirectory("src/main/java/com/bringyour/network/ui")

    private val programsSources: List<File> get() = File(ui, "bot/programs").listFiles()!!.filter { it.name.endsWith(".kt") }

    @Test
    fun theProgramsPillsRouteDrawsThePage() {
        val routes = File(ui, "bot/sessions/BotSessionsNavigation.kt").readText()
        assertTrue(routes.contains("ProgramsPage(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })"))
        assertFalse(routes.contains("BotComingFrame(R.string.bot_programs_title"))
    }

    @Test
    fun theProgramsListOnlyReadsAndRefinementUsesItsOwnController() {
        val reaching = programsSources.filter { it.readText().contains("import com.bringyour.sdk.") }.map { it.name }.sorted()
        assertEquals(listOf("ProgramRefinement.kt", "ProgramsViewModel.kt"), reaching)
        val refinement = programsSources.filter { it.readText().contains(".refine(") }
        assertEquals(listOf("ProgramRefinement.kt"), refinement.map { it.name })
        assertTrue(refinement.single().readText().contains("sidecar.programs().refine(choice.programId, choice.on, choice.model, review)"))
        val list = programsSources.filterNot { it.name.startsWith("ProgramRefine") }
        assertFalse(list.any { it.readText().contains("ProgramRefineController(") })
        val viewModel = File(ui, "bot/programs/ProgramsViewModel.kt").readText()
        assertTrue(viewModel.contains("sidecar.programs().list(ProgramsJson.LIST_WITH_STATUS)"))
        assertTrue(viewModel.contains("programs.addListener(object : SidecarProgramsListener"))
        assertTrue(viewModel.contains("programs.subscribe(ProgramsJson.EVERY_PROGRAM, object : SidecarProgramStatusListener"))
        // every read and every live update is checked against the sign-in and the member's enrollment
        assertTrue(viewModel.contains("access.memberEnrollment(sidecar)?.verifiedForRead() == true"))
        assertTrue(viewModel.contains("private fun live(): Boolean = !closed && listening && verified()"))
        // the person's acts (Stop, Favorite, Run) are not offered from here yet
        for (act in listOf(".stop(", ".favorite(", ".run(", ".items(")) {
            assertFalse(act, programsSources.any { it.readText().contains(act) })
        }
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
        programsSources.flatMap { Regex("""R\.$kind\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()

    private fun ownWord(id: String) = id.startsWith("programs_") || id.startsWith("program_status_")

    @Test
    fun everyWordOfTheProgramsIsInEveryCatalogWithItsPlaceholders() {
        val catalogs = moduleDirectory("src/main/res").listFiles()!!
            .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }
            .associate { it.name to catalog(File(it, "strings.xml")) }
        assertEquals(22, catalogs.size)
        val base = catalogs.getValue("values")
        val used = uses("string")
        // The list and the owner-only refinement section share the run cost and action labels.
        assertEquals(
            setOf("back", "bot_programs_title", "bot_run_cost_run", "cancel", "manage_devices_last_seen", "retry", "save"),
            used.filterNot(::ownWord).toSet(),
        )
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
        // the counts, in each language's forms: every form there, and other with English's numbers
        val plurals = uses("plurals")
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
        // no word of the page is left that nothing uses
        assertEquals(listOf<String>(), base.strings.keys.filter { ownWord(it) && it !in used })
        assertEquals(listOf<String>(), base.plurals.keys.filter { ownWord(it) && it !in plurals })
    }
}
