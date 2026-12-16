package com.bringyour.network.autofill

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The browsers the fill believes (QD-1829): the pinned privileged-browser
 * list the app bundles, read as the app reads it, its release certificates
 * only, and the manifest's package visibility kept equal to it.
 */
class AutofillPrivilegedBrowsersTest {
    companion object {
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.exists() }
            assertNotNull("$path not found", file)
            return file!!
        }

        private val bundled: ByteArray get() = moduleFile("src/main/res/raw/autofill_privileged_browsers.json").readBytes()
    }

    @Test
    fun theBundledListIsThePinnedOneAndNamesItsBrowsersReleaseCertificatesAlone() {
        val browsers = AutofillPrivilegedBrowsers.of(bundled)
        // 74 apps, of which 7 list only a userdebug certificate
        assertEquals(67, browsers.size)
        assertEquals(browsers.size, browsers.map { it.packageName }.toSet().size)
        val chrome = browsers.single { it.packageName == "com.android.chrome" }
        assertEquals(setOf("f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83"), chrome.signingCertSha256)
        assertFalse(browsers.any { it.packageName == "org.mozilla.fenix.debug" })
        assertTrue(browsers.all { browser -> browser.signingCertSha256.all { it.length == 64 } })
    }

    @Test
    fun bytesOtherThanThePinnedListTrustNoBrowser() {
        val edited = bundled.copyOf().also { it[it.size - 2] = ' '.code.toByte() }
        assertEquals(emptyList<AutofillTrustedBrowser>(), AutofillPrivilegedBrowsers.of(edited))
        assertEquals(emptyList<AutofillTrustedBrowser>(), AutofillPrivilegedBrowsers.of(ByteArray(0)))
    }

    @Test
    fun aListThatDoesNotParseOrAnEntryWithoutAUsableReleaseCertificateIsLeftOut() {
        assertEquals(emptyList<AutofillTrustedBrowser>(), AutofillPrivilegedBrowsers.parse("""{"apps":"""))
        val cert = (1..32).joinToString(":") { "AB" }
        val parsed = AutofillPrivilegedBrowsers.parse(
            """{"apps":[""" +
                """{"type":"android","info":{"package_name":"org.example.ok","signatures":[{"build":"release","cert_fingerprint_sha256":"$cert"},{"build":"userdebug","cert_fingerprint_sha256":"${(1..32).joinToString(":") { "CD" }}"}]}},""" +
                """{"type":"android","info":{"package_name":"org.example.short","signatures":[{"build":"release","cert_fingerprint_sha256":"AB:CD"}]}},""" +
                """{"type":"android","info":{"package_name":"org.example.debug","signatures":[{"build":"userdebug","cert_fingerprint_sha256":"$cert"}]}},""" +
                """{"type":"ios","info":{"package_name":"org.example.other","signatures":[{"build":"release","cert_fingerprint_sha256":"$cert"}]}},""" +
                """{"type":"android","info":{"package_name":"","signatures":[{"build":"release","cert_fingerprint_sha256":"$cert"}]}}]}""",
        )
        assertEquals(listOf(AutofillTrustedBrowser("org.example.ok", setOf("ab".repeat(32)))), parsed)
    }

    @Test
    fun theManifestMakesEachListedBrowserVisibleInTheListsOrder() {
        val manifest = moduleFile("src/main/AndroidManifest.xml").readText()
        val block = manifest.substringAfter("the privileged-browser list, release").substringBefore("</queries>")
        val declared = Regex("""<package android:name="([^"]+)" />""").findAll(block).map { it.groupValues[1] }.toList()
        assertEquals(AutofillPrivilegedBrowsers.of(bundled).map { it.packageName }, declared)
    }

    @Test
    fun aBrowserOfTheListIsTrustedOnlyWithItsOwnReleaseCertificate() {
        val settings = AutofillSettings.default().copy(trustedBrowsers = AutofillPrivilegedBrowsers.of(bundled))
        val page = parseAutofillForm(
            AutofillNode(
                webDomain = "shop.example",
                webScheme = "https",
                children = listOf(AutofillNode(id = "pass", text = true, hints = listOf("password"))),
            ),
            settings,
        )
        val release = "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83"
        val userdebug = "1975b2f17177bc89a5dff31f9e64a6cae281a53dc1d1d59b1d147fe1c82afa00"
        assertEquals(
            AutofillSiteCheck.Verified(AutofillSite("shop.example")),
            checkAutofillSite(page, AutofillRequester("com.android.chrome", listOf(release)), "com.bringyour.network", settings),
        )
        assertEquals(
            AutofillSiteCheck.Refused(AutofillRefusal.BROWSER_NOT_TRUSTED),
            checkAutofillSite(page, AutofillRequester("com.android.chrome", listOf(userdebug)), "com.bringyour.network", settings),
        )
    }
}
