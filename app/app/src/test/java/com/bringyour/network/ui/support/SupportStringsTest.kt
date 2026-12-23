package com.bringyour.network.ui.support

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The Support tab's words: each one the screens use is in every catalog the
 * app ships, with the placeholders and plurals of the English, and none is
 * left over from before.
 */
class SupportStringsTest {

    private fun moduleDirectory(path: String): File {
        val directory = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isDirectory }
        assertNotNull("$path not found", directory)
        return directory!!
    }

    private val resources get() = moduleDirectory("src/main/res")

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

    private val catalogs: Map<String, Catalog>
        get() = resources.listFiles()!!
            .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }
            .associate { it.name to catalog(File(it, "strings.xml")) }

    // other screens' words: the plan's sheet, and which edition of a notice this is
    private val planWords = setOf("support_exposed", "support_private", "support_notice_version")

    // the ids the Support tab's sources use
    private fun used(kind: String): Set<String> =
        moduleDirectory("src/main/java/com/bringyour/network/ui/support").listFiles()!!
            .flatMap { Regex("""R\.$kind\.(\w+)""").findAll(it.readText()).map { match -> match.groupValues[1] } }
            .toSet()

    private fun placeholders(text: String) = Regex("""%\d+\$[ds]""").findAll(text).map { it.value }.toSortedSet().toList()

    @Test
    fun everyWordOfTheSupportTabIsInEveryCatalogWithItsPlaceholders() {
        val all = catalogs
        assertEquals(22, all.size)
        val base = all.getValue("values")
        val strings = used("string").filter { it.startsWith("support_") || it == "waiting_for_approval" }
        assertTrue(strings.isNotEmpty())
        for (id in strings) {
            val english = base.strings[id]
            assertNotNull(id, english)
            for ((name, catalog) in all) {
                val text = catalog.strings[id]
                assertNotNull("$name $id", text)
                assertTrue("$name $id", text!!.isNotBlank())
                assertEquals("$name $id", placeholders(english!!), placeholders(text))
            }
        }
    }

    @Test
    fun everyPluralIsInEveryCatalogAndCounts() {
        val all = catalogs
        val plurals = used("plurals")
        assertEquals(6, plurals.size)
        for (id in plurals) {
            for ((name, catalog) in all) {
                val forms = catalog.plurals[id]
                assertNotNull("$name $id", forms)
                // the form every count can fall back to names the count
                assertEquals("$name $id", listOf("%1\$d"), placeholders(forms!!.getValue("other")))
                assertTrue("$name $id", forms.values.all { it.isNotBlank() })
            }
        }
    }

    @Test
    fun theCatalogsCarryNoSupportWordNothingUses() {
        val used = used("string") + used("plurals")
        val base = catalogs.getValue("values")
        val left = (base.strings.keys + base.plurals.keys).filter { it.startsWith("support_") && it !in used }
        // an older word, not this tab's
        assertEquals(listOf("support_us"), left - planWords)
        // the tab's coming line went with its coming screen
        assertFalse(base.strings.containsKey("coming_support_line"))
    }

    @Test
    fun theTranslationsKeepTheProductsName() {
        for ((name, catalog) in catalogs) {
            for (id in listOf("support_urnetwork", "support_notify_reply", "support_notify_update")) {
                assertTrue("$name $id", catalog.strings.getValue(id).contains("URnetwork"))
            }
        }
    }
}
