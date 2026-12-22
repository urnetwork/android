package com.bringyour.network.ui.settings

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The Settings entry to the ur.io cloud proxies (P150) reads the same as the
 * proxies row on iOS, macOS, Windows and Linux: the shared store keys
 * use_on_tv_console_router and use_on_tv_console_router_note (owner D7,
 * 2026-12-15: "Use on a TV, console or router", with a note that names
 * OpenVPN too). They replace use_wireguard_socks_https_proxy and its note,
 * which named no use and left OpenVPN out; those replaced the android-only
 * "Use as a proxy instead (no VPN)", which named no proxy type, read as if
 * the phone itself became a proxy, and whose "no VPN" is not true of the
 * WireGuard option.
 *
 * Reads the module's generated string resources and the settings screen's
 * source; no device.
 */
class CloudProxyEntryCopyTest {

    private val titleKey = "use_on_tv_console_router"
    private val noteKey = "use_on_tv_console_router_note"

    // the android-only pair the shared keys replaced first
    private val retiredKeys = listOf("use_as_proxy_no_vpn", "use_as_proxy_no_vpn_detail")

    // the shared pair the D7 keys replace; android no longer shows them
    private val replacedKeys = listOf("use_wireguard_socks_https_proxy", "use_wireguard_socks_https_proxy_note")

    // gradle runs unit tests with the module directory as the working
    // directory; the other candidates cover runners that start a level up
    private fun moduleFile(path: String): File {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + path) }
            .firstOrNull { it.exists() }
        assertNotNull("$path not found", file)
        return file!!
    }

    private fun strings(dir: File): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(dir, "strings.xml")).getElementsByTagName("string")
        // as Android reads them: an escaped apostrophe is an apostrophe
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent.replace("\\'", "'") }
    }

    // the settings screen's `if (showCloudProxyEntry) { ... }` block
    private fun entrySource(): String {
        val screen = moduleFile(
            "src/main/java/com/bringyour/network/ui/settings/SettingsScreen.kt"
        ).readText()
        val start = screen.indexOf("if (showCloudProxyEntry) {")
        assertTrue("the cloud proxy entry is gone", 0 <= start)
        var depth = 0
        for (i in screen.indexOf('{', start) until screen.length) {
            when (screen[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return screen.substring(start, i + 1)
            }
        }
        throw AssertionError("the cloud proxy entry block is not closed")
    }

    @Test
    fun `entry shows the shared title and note`() {
        val entry = entrySource()
        val title = entry.indexOf("R.string.$titleKey)")
        val note = entry.indexOf("stringResource(id = CloudProxy.entryNoteId(cloudProxyEntry))")
        assertTrue("the entry's title is not $titleKey", 0 <= title)
        assertTrue("the entry's note does not follow the server", 0 <= note)
        assertTrue("the note does not follow the title", title < note)
        for (key in retiredKeys + replacedKeys) {
            assertFalse("the entry still shows $key", entry.contains("R.string.$key)"))
        }
        // every word of the entry comes from the catalogs; its icon is decorative
        assertFalse(
            "the entry has an english-only content description",
            entry.contains("contentDescription = \""),
        )
    }

    // without the server's word, and for a value this app does not know, the
    // entry reads and opens as it did
    @Test
    fun `entry is unchanged until the server reports otherwise`() {
        for (entry in listOf("", Sdk.HostedProxiesEntryUnchanged, "another")) {
            assertEquals(entry, R.string.use_on_tv_console_router_note, CloudProxy.entryNoteId(entry))
            assertFalse(entry, CloudProxy.entryOpensUpgrade(entry))
        }
    }

    // the page sells Pro then, so the note beside its link names no plan
    @Test
    fun `note names no plan beside the link`() {
        assertEquals(R.string.opens_ur_io_in_browser, CloudProxy.entryNoteId(Sdk.HostedProxiesEntrySite))
        assertFalse(CloudProxy.entryOpensUpgrade(Sdk.HostedProxiesEntrySite))
        for (locale in moduleFile("src/main/res").listFiles { file -> File(file, "strings.xml").exists() }!!) {
            val note = strings(locale)["opens_ur_io_in_browser"].orEmpty()
            assertTrue("${locale.name}: $note", note.contains("ur.io"))
            assertFalse("${locale.name}: $note", note.contains("Pro"))
        }
    }

    // for an account that needs Pro the click opens the app's own upgrade
    // screen and returns before the page
    @Test
    fun `entry opens the upgrade screen where a proxy needs Pro`() {
        assertEquals(R.string.hosted_proxies_pro_required, CloudProxy.entryNoteId(Sdk.HostedProxiesEntryUpgrade))
        assertTrue(CloudProxy.entryOpensUpgrade(Sdk.HostedProxiesEntryUpgrade))
        val screen = moduleFile("src/main/java/com/bringyour/network/ui/settings/SettingsScreen.kt").readText()
        val click = screen.substring(screen.indexOf("onCloudProxyClick = click@{"))
        val parts = listOf(
            "if (CloudProxy.entryOpensUpgrade(cloudProxyEntry)) {",
            "navController.navigateToUpgrade(Sdk.PaywallEntryPointFeatureGate, Sdk.PaywallFeatureProxyProtocol)",
            "return@click",
            "CloudProxy.proxiesUrl(",
            "storeApp = CloudProxy.isStoreApp(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION),",
        ).map { click.indexOf(it) }
        assertTrue("$parts", parts.all { 0 <= it })
        assertEquals(parts.sorted(), parts)
    }

    @Test
    fun `english reads as on the other apps`() {
        val english = strings(moduleFile("src/main/res/values"))
        assertEquals("Use on a TV, console or router", english[titleKey])
        assertEquals("Opens ur.io in your browser. WireGuard, OpenVPN and SOCKS need Pro; HTTPS doesn't.", english[noteKey])
        for (key in retiredKeys + replacedKeys) {
            assertFalse("$key is still generated", english.containsKey(key))
        }
    }

    @Test
    fun `title and note are translated in every locale`() {
        val res = moduleFile("src/main/res")
        val english = strings(File(res, "values"))
        val locales = res.listFiles { file -> file.name.startsWith("values-") }!!
            .filter { File(it, "strings.xml").exists() }
        assertTrue(locales.isNotEmpty())

        // the proxy types, the site and the plan stay verbatim in every
        // language; the title names none
        val verbatim = mapOf(
            titleKey to listOf(),
            noteKey to listOf("ur.io", "WireGuard", "OpenVPN", "SOCKS", "Pro", "HTTPS"),
        )
        val wrong = mutableListOf<String>()
        for (locale in locales) {
            val values = strings(locale)
            for ((key, names) in verbatim) {
                val value = values[key]
                when {
                    value.isNullOrEmpty() -> wrong.add("${locale.name} $key is missing")
                    value == english[key] -> wrong.add("${locale.name} $key is English")
                    names.any { !value.contains(it) } -> wrong.add("${locale.name} $key: $value")
                }
            }
        }
        assertTrue("$wrong", wrong.isEmpty())
    }
}
