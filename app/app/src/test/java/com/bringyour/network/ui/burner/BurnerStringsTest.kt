package com.bringyour.network.ui.burner

import com.bringyour.network.ui.kotlinResourceIds
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The Burner tab's words: each one the screens use is in every catalog the
 * app ships, with the placeholders and plurals of the English, and none is
 * left over.
 */
class BurnerStringsTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    // each catalog's strings, and its plurals' forms
    private class Catalog(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    private fun catalog(file: File): Catalog {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val strings = mutableMapOf<String, String>()
        val plurals = mutableMapOf<String, Map<String, String>>()
        val nodes = root.childNodes
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as? Element ?: continue
            val name = element.getAttribute("name")
            when (element.tagName) {
                "string" -> strings[name] = element.textContent
                "plurals" -> {
                    val items = element.getElementsByTagName("item")
                    plurals[name] = (0 until items.length).associate {
                        val item = items.item(it) as Element
                        item.getAttribute("quantity") to item.textContent
                    }
                }
            }
        }
        return Catalog(strings, plurals)
    }

    private val catalogs: Map<String, Catalog> by lazy {
        moduleDirectory("src/main/res").listFiles()!!
            .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }
            .associate { it.name to catalog(File(it, "strings.xml")) }
    }

    // The tab, autofill service and credential provider all display Burner words, and an agent's settings its mail address (e9cb15ad1).
    private fun used(kind: String): Set<String> =
        listOf("ui/burner", "autofill", "credential")
            .flatMap { moduleDirectory("src/main/java/com/bringyour/network/$it").walkTopDown().toList() }
            .plus(File(moduleDirectory("src/main/java/com/bringyour/network/ui/bot/agents"), "BotAgentAddress.kt"))
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { it.kotlinResourceIds(kind) }
            .toSet()

    private fun placeholders(text: String) = Regex("""%\d+\$[ds]""").findAll(text).map { it.value }.toSortedSet().toList()

    @Test
    fun everyWordOfTheBurnerTabIsInEveryCatalogWithItsPlaceholders() {
        assertEquals(22, catalogs.size)
        val base = catalogs.getValue("values")
        val strings = used("string")
        assertTrue(strings.any { it.startsWith("burner_") })
        for (id in strings) {
            val english = base.strings[id]
            assertNotNull(id, english)
            // the tab's name is a product name, in the base catalog alone
            if (id == "tab_burner") {
                continue
            }
            for ((name, catalog) in catalogs) {
                val text = catalog.strings[id]
                assertNotNull("$name $id", text)
                assertTrue("$name $id", text!!.isNotBlank())
                assertEquals("$name $id", placeholders(english!!), placeholders(text))
            }
        }
    }

    @Test
    fun everyPluralIsInEveryCatalogAndCounts() {
        val plurals = used("plurals")
        // with the one that says how many more removed devices there are (d18bd9e69)
        // and the conversations of a removed device's hidden texts (7b25746e3)
        assertEquals(14, plurals.size)
        for (id in plurals) {
            for ((name, catalog) in catalogs) {
                val forms = catalog.plurals[id]
                assertNotNull("$name $id", forms)
                // the form every count can fall back to names the count, and what the English says beside it
                val named = placeholders(forms!!.getValue("other"))
                assertEquals("$name $id", placeholders(catalogs.getValue("values").plurals.getValue(id).getValue("other")), named)
                assertTrue("$name $id", "%1\$d" in named)
                assertTrue("$name $id", forms.values.all { it.isNotBlank() })
            }
        }
    }

    @Test
    fun theCatalogsCarryNoBurnerWordNothingUses() {
        val used = used("string") + used("plurals")
        val base = catalogs.getValue("values")
        assertEquals(
            listOf<String>(),
            (base.strings.keys + base.plurals.keys).filter { it.startsWith("burner_") && it !in used },
        )
        // the tab's coming line went with its coming screen
        assertFalse(base.strings.containsKey("coming_burner_line"))
    }

    @Test
    fun theTranslationsKeepTheProductsName() {
        for ((name, catalog) in catalogs) {
            // the indexer's old lines went once Inbox Status said whether one is set up (562bcb805)
            for (id in listOf(
                "burner_fill_passwords", "burner_inbox_name", "burner_outcome_unknown", "burner_inside_unsure",
            )) {
                assertTrue("$name $id", catalog.strings.getValue(id).contains("Burner"))
            }
            for (id in listOf("burner_outcome_tls", "burner_outcome_readable")) {
                assertTrue("$name $id", catalog.strings.getValue(id).contains("URnetwork"))
            }
        }
    }

    @Test
    fun theAddressesInALineAreGivenToItSoTheyReadLeftToRight() {
        // an @ in a right to left line would lead the name it ends
        val sources = moduleDirectory("src/main/java/com/bringyour/network/ui/burner").walkTopDown()
            .filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertTrue(sources.contains("stringResource(R.string.burner_inbox_admin, pageAddress(\"postmaster@\"), pageAddress(\"abuse@\"))"))
        for ((name, catalog) in catalogs) {
            for ((id, text) in catalog.strings.filterKeys { it.startsWith("burner_") }) {
                assertFalse("$name $id", text.contains("@"))
            }
        }
    }
}
