package com.bringyour.network.ui

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

/** What the app fills into its words, a name or a number, has its place in each language, written as Android reads it. */
class WordPlacesTest {
    private fun words(file: File): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.associate { it.getAttribute("name") to it.textContent }
    }

    private val catalogs: Map<String, Map<String, String>> by lazy {
        val resources = listOf("", "app/", "app/app/").map { File(it + "src/main/res") }.first { it.isDirectory }
        resources.listFiles()!!.filter { File(it, "strings.xml").isFile }.associate { it.name to words(File(it, "strings.xml")) }
    }

    // a key whose words' definition doesn't declare its places arrives as "{provider} key", and a person reads just that
    @Test
    fun noWordHasANameInBraces() {
        assertEquals(22, catalogs.size)
        val braces = Regex("""\{[A-Za-z_]+\}""")
        assertEquals(emptyList<String>(), catalogs.flatMap { (language, words) -> words.filterValues { braces.containsMatchIn(it) }.keys.map { "$language $it" } })
    }

    @Test
    fun eachLanguageHasThePlacesOfTheEnglish() {
        fun places(text: String) = Regex("""%\d+\$[ds]""").findAll(text).map { it.value }.toSet()
        val english = catalogs.getValue("values")
        assertEquals(emptyList<String>(), catalogs.flatMap { (language, words) -> words.filter { (key, text) -> places(text) != places(english.getValue(key)) }.keys.map { "$language $it" } })
    }
}
