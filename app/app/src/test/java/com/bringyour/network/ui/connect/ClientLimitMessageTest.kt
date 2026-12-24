package com.bringyour.network.ui.connect

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The device-limit notice on a free plan says the free plan's limit
 * (client_limit_upgrade_message_count, owner 2026-12-21: "Your free plan
 * connects 2 devices at once. …"), in the connect screen's notice, the
 * sign-in device list and the notification, where it said "a limited number"
 * before (client_limit_upgrade_message). A refusal no upgrade lifts (a Pro
 * network at the Pro limit, an Embed allowance) keeps its own words, which
 * say no number. The sdk does not carry the limit, so the app's constant is
 * checked against config/all/pro.yml when that checkout sits beside this
 * one. Reads the lookups, the catalogs and the sources; no device.
 */
class ClientLimitMessageTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private val MODULE_PREFIXES = listOf("", "app/", "app/app/")

        private fun moduleFile(path: String): File {
            val file = MODULE_PREFIXES.map { File(it + path) }.firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        private fun source(path: String) =
            moduleFile("src/main/java/com/bringyour/network/$path").readText()

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }

        // a plurals resource's items by quantity, as the catalog writes them
        private fun plurals(catalog: File, name: String): Map<String, String>? {
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(catalog)
            val all = document.getElementsByTagName("plurals")
            for (i in 0 until all.length) {
                val plurals = all.item(i) as Element
                if (plurals.getAttribute("name") != name) continue
                val items = plurals.getElementsByTagName("item")
                return (0 until items.length).associate {
                    val item = items.item(it) as Element
                    item.getAttribute("quantity") to item.textContent
                }
            }
            return null
        }

        private const val ENGLISH_ONE =
            "Your free plan connects %1\$d device at once. Upgrade to UR Pro to connect more, or disconnect URnetwork on another device."
        private const val ENGLISH_OTHER =
            "Your free plan connects %1\$d devices at once. Upgrade to UR Pro to connect more, or disconnect URnetwork on another device."
    }

    @Test
    fun aFreePlanIsToldTheFreePlansLimit() {
        val asked = mutableListOf<Pair<Int, Int>>()
        val message = clientLimitMessage(
            offersUpgrade = true,
            string = { fail("a free plan's words are the plural with the count"); "" },
            plural = { id, count -> asked += id to count; "plural $count" },
        )
        assertEquals(listOf(R.plurals.client_limit_upgrade_message_count to 2), asked)
        assertEquals("plural 2", message)
        assertEquals(2, FREE_PLAN_CONCURRENT_CLIENTS)
    }

    @Test
    fun aLimitNoUpgradeLiftsKeepsItsWordsWithoutTheFreeCount() {
        // the sdk's prompt for a Pro network at the Pro limit or an Embed allowance
        val pro = ClientLimitHold(prompt = Sdk.ClientLimitPromptRemoveClient)
        assertFalse(pro.offersUpgrade)
        val asked = mutableListOf<Int>()
        val message = clientLimitMessage(
            offersUpgrade = pro.offersUpgrade,
            string = { id -> asked += id; "string" },
            plural = { _, _ -> fail("no number on a limit no upgrade lifts"); "" },
        )
        assertEquals(listOf(R.string.client_limit_remove_client_message), asked)
        assertEquals("string", message)

        // a free network's hold offers the upgrade, with the count
        assertTrue(ClientLimitHold(prompt = Sdk.ClientLimitPromptUpgrade).offersUpgrade)
    }

    @Test
    fun theEnglishCatalogSaysTheCountAndEveryLanguageFillsIt() {
        val english = plurals(moduleFile("src/main/res/values/strings.xml"), "client_limit_upgrade_message_count")
        assertNotNull("client_limit_upgrade_message_count is not generated", english)
        assertEquals(ENGLISH_ONE, english!!["one"])
        assertEquals(ENGLISH_OTHER, english["other"])
        assertEquals(
            "Your free plan connects 2 devices at once. Upgrade to UR Pro to connect more, or disconnect URnetwork on another device.",
            String.format(Locale.ROOT, english.getValue("other"), FREE_PLAN_CONCURRENT_CLIENTS),
        )

        // every translation fills the count in its general form (a language
        // may spell out one or two, as Arabic and Hebrew do) and takes no
        // other argument, so the one count passed fills every form
        val res = moduleFile("src/main/res/values/strings.xml").parentFile.parentFile
        val translated = res.listFiles { file -> file.name.startsWith("values-") }!!
            .map { File(it, "strings.xml") }
            .filter { it.isFile }
            .mapNotNull { catalog -> plurals(catalog, "client_limit_upgrade_message_count")?.let { catalog.parentFile.name to it } }
        assertTrue("no translations", translated.isNotEmpty())
        for ((locale, items) in translated) {
            assertTrue("$locale: no other form", items.getValue("other").contains("%1\$d"))
            for ((quantity, text) in items) {
                val arguments = Regex("%(\\d+\\$)?[a-zA-Z]").findAll(text).map { it.value }.toSet()
                assertTrue("$locale $quantity: $arguments", arguments.isEmpty() || arguments == setOf("%1\$d"))
            }
        }
    }

    @Test
    fun everyDeviceLimitNoticeSaysTheCount() {
        val notice = source("ui/connect/ClientLimitNotice.kt")
        val application = source("MainApplication.kt")
        val devices = source("ui/account/ManageDevicesScreen.kt")

        // the old words and their lookup are gone from every source set that ships
        val src = moduleFile("src/main/java/com/bringyour/network/MainApplication.kt")
            .parentFile.parentFile.parentFile.parentFile.parentFile.parentFile
        val shipped = src.listFiles()!!.filter { it.isDirectory && !it.name.contains("test", ignoreCase = true) }
        for (set in shipped) {
            set.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.forEach { file ->
                val text = file.readText()
                assertFalse("$file", Regex("""R\.string\.client_limit_upgrade_message\b""").containsMatchIn(text))
                assertFalse("$file", text.contains("clientLimitMessageId"))
            }
        }

        // the connect screen's notice
        assertTrue(notice.contains("            clientLimitMessage(current.offersUpgrade),"))
        // the sign-in device list and its offer
        assertTrue(
            between(devices, "fun SignInClientLimitOffer() {", "\n}\n")
                .contains("val message = retryMessage ?: clientLimitMessage(current.offersUpgrade)")
        )
        // the notification
        assertTrue(
            between(application, "private fun postClientLimitNotice(", "\n    }\n")
                .contains("val message = com.bringyour.network.ui.connect.clientLimitMessage(resources, offersUpgrade)")
        )
        // a sign-in the limit refused, and its retry from the device list
        for (block in listOf(
            between(application, "val failureMessage = when (failure) {", "else ->"),
            between(application, "signInClientLimitRetryMessage.value = when (completion.failure) {", "else ->"),
        )) {
            assertTrue(block, block.contains("clientLimitMessage(resources, offersUpgrade = true)"))
            assertTrue(block, block.contains("clientLimitMessage(resources, offersUpgrade = false)"))
        }
    }

    @Test
    fun theFreeLimitIsProYmls() {
        // config/all/pro.yml, in the checkout beside this one (the monoroot);
        // a build without it has nothing to compare
        val proYml = MODULE_PREFIXES
            .map { File("$it../../../config/all/pro.yml") }
            .firstOrNull { it.isFile }
        assumeTrue("config/all/pro.yml is not beside this checkout", proYml != null)
        val free = Regex("""(?m)^free:[^\n]*\n((?:[ \t#][^\n]*\n|\n)*)""").find(proYml!!.readText())
        assertNotNull("pro.yml has no free plan", free)
        val limit = Regex("""(?m)^[ \t]+concurrent_clients:[ \t]*(\d+)""").find(free!!.groupValues[1])
        assertNotNull("pro.yml's free plan has no concurrent_clients", limit)
        assertEquals(limit!!.groupValues[1].toInt(), FREE_PLAN_CONCURRENT_CLIENTS)
    }
}
