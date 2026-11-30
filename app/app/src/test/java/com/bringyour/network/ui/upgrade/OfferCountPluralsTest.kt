package com.bringyour.network.ui.upgrade

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.w3c.dom.Element

/**
 * The trial terms put a count in front of a noun ("14 days free, then
 * ..."). They were plain strings, so every language got one fixed noun
 * form: Russian read "1 дня", English "1 days free". They are plural
 * resources now and the call sites pass the count as the quantity.
 *
 * The welcome offer's headline and button no longer count months: the offer
 * is 25% off the first year, and "3 months of Pro, free" read as a longer
 * trial. They state the percent off, which needs no plural form.
 *
 * Reads the module's generated resources; no device.
 */
class OfferCountPluralsTest {

    private val res = File("src/main/res")

    private fun plurals(dir: String, name: String): Map<String, String>? {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(File(res, dir), "strings.xml")).getElementsByTagName("plurals")
        val node = (0 until nodes.length).map { nodes.item(it) as Element }
            .firstOrNull { it.getAttribute("name") == name } ?: return null
        val items = node.getElementsByTagName("item")
        return (0 until items.length).map { items.item(it) as Element }
            .associate { it.getAttribute("quantity") to it.textContent }
    }

    private fun string(dir: String, name: String): String? {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(File(res, dir), "strings.xml")).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .firstOrNull { it.getAttribute("name") == name }?.textContent
    }

    private val keys = listOf(
        "offer_terms_first_year",
        "plan_terms_yearly",
    )

    @Test
    fun `offer counts are plural resources in english`() {
        for (key in keys) {
            val forms = plurals("values", key)
            assertNotNull("$key is not a plural resource", forms)
            assertEquals("$key english forms", setOf("one", "other"), forms!!.keys)
        }
        assertEquals("%1\$d day free, then %2\$s for your first year, then %3\$s/year. Cancel anytime.", plurals("values", "offer_terms_first_year")!!["one"])
        assertEquals("%1\$d day free, then %2\$s/year. Cancel anytime.", plurals("values", "plan_terms_yearly")!!["one"])
    }

    @Test
    fun `russian has a noun form for each count category`() {
        val terms = plurals("values-ru", "plan_terms_yearly")
        assertNotNull(terms)
        assertEquals("%1\$d день бесплатно, далее %2\$s/год. Отмена в любой момент.", terms!!["one"])
        assertEquals("%1\$d дня бесплатно, далее %2\$s/год. Отмена в любой момент.", terms["few"])
        assertEquals("%1\$d дней бесплатно, далее %2\$s/год. Отмена в любой момент.", terms["many"])

        for (key in keys) {
            val forms = plurals("values-ru", key)
            assertNotNull("$key is not a plural resource in ru", forms)
            assertEquals("$key ru forms", setOf("one", "few", "many", "other"), forms!!.keys)
        }
    }

    @Test
    fun `the welcome offer states its percent off, not months free`() {
        assertNull(plurals("values", "offer_months_free_headline"))
        assertNull(plurals("values", "offer_cta_start_trial_months_free"))
        assertEquals("%1\$d%% off your first year", string("values", "offer_percent_off_first_year"))
        assertEquals("Start free trial with %1\$d%% off your first year", string("values", "offer_cta_start_trial_percent_off"))
        assertEquals("Начать пробный период со скидкой %1\$d%% на первый год", string("values-ru", "offer_cta_start_trial_percent_off"))
    }
}
