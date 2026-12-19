package com.bringyour.network.ui.bot.harnesses

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * T2's remote section, read from its sources: T2's page shows it, only its
 * view model reaches the sdk, and only through member-bound reads and updates for the member
 * the verified enrollment names (never Attach, Manage or the member-less
 * List or unscoped listener), and each word it shows is in every
 * catalog the app ships.
 */
class RemoteHarnessesWiringTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val ui get() = moduleDirectory("src/main/java/com/bringyour/network/ui")

    private val sources: List<File> get() = File(ui, "bot/harnesses").listFiles()!!.filter { it.name.endsWith(".kt") }

    @Test
    fun theHarnessesPageShowsTheRemoteSection() {
        val routes = File(ui, "bot/sessions/BotSessionsNavigation.kt").readText()
        assertTrue(routes.contains("remote = hiltViewModel(),"))
        val page = File(ui, "bot/sessions/BotSessionListScreen.kt").readText()
        assertTrue(page.contains("RemoteHarnessesSection(remote, remoteActions)"))
        assertTrue(page.contains("remote.show()"))
        assertTrue(page.contains("remote.hide()"))
    }

    @Test
    fun onlyTheViewModelReachesTheSdkAndOnlyForTheVerifiedMember() {
        val reaching = sources.filter { it.readText().contains("import com.bringyour.sdk.") }.map { it.name }.sorted()
        assertEquals(listOf("RemoteHarnessesViewModel.kt"), reaching)
        val viewModel = File(ui, "bot/harnesses/RemoteHarnessesViewModel.kt").readText()
        assertTrue(viewModel.contains("sidecar.remoteHarnesses().listForMember(enrollment.expectedMemberId)"))
        assertTrue(viewModel.contains("enrollment.verifiedForRead()"))
        assertTrue(viewModel.contains("sidecar.remoteHarnesses().addListenerForMember("))
        assertTrue(viewModel.contains("observer?.close()"))
        for (unbuilt in listOf(".attach(", ".manage(", ".list()", ".addListener(")) {
            assertTrue(unbuilt, sources.none { it.readText().contains(unbuilt) })
        }
    }

    private class Catalog(val strings: Map<String, String>)

    private fun catalog(file: File): Catalog {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val nodes = root.childNodes
        val strings = (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.filter { it.tagName == "string" }
        return Catalog(strings.associate { it.getAttribute("name") to it.textContent })
    }

    @Test
    fun everyWordOfTheSectionIsInEveryCatalog() {
        val catalogs = moduleDirectory("src/main/res").listFiles()!!
            .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }
            .associate { it.name to catalog(File(it, "strings.xml")) }
        assertEquals(22, catalogs.size)
        val used = sources.flatMap { Regex("""R\.string\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()
        assertTrue(used.containsAll(listOf("remote_harnesses_devices", "remote_harnesses_none", "remote_harnesses_join_hint")))
        for (id in used) {
            for ((name, catalog) in catalogs) {
                val text = catalog.strings[id]
                assertNotNull("$name $id", text)
                assertTrue("$name $id", text!!.isNotBlank())
                assertTrue("$name $id", !text.contains('%'))
            }
        }
        // no word of the section is left that nothing uses
        val base = catalogs.getValue("values")
        assertEquals(listOf<String>(), base.strings.keys.filter { it.startsWith("remote_harnesses_") && it !in used })
    }
}
