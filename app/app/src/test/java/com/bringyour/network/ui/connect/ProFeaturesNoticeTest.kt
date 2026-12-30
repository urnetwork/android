package com.bringyour.network.ui.connect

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
 * The words of the Pro features notice for each of the sdk's prompts, and where
 * they come from: the same snapshot's prompt and date, on the main screen and
 * above the device list. Reads the module's generated strings and sources; no
 * device.
 */
class ProFeaturesNoticeTest {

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
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent.replace("\\'", "'") }
    }

    private data class Words(val titleId: Int, val messageId: Int, val hasDate: Boolean)

    @Test
    fun eachPromptHasItsWords() {
        for ((prompt, words) in mapOf(
            Sdk.ProFeaturesPromptUpgrade to
                Words(R.string.pro_features_in_use, R.string.pro_features_upgrade_message, false),
            Sdk.ProFeaturesPromptStopped to
                Words(R.string.pro_features_stopped, R.string.pro_features_stopped_message, false),
            Sdk.ProFeaturesPromptStoppedGrace to
                Words(R.string.pro_features_stopped, R.string.pro_features_stopped_grace_message, true),
            Sdk.ProFeaturesPromptHostedProxiesGrace to
                Words(R.string.hosted_proxies, R.string.hosted_proxies_grace, true),
            Sdk.ProFeaturesPromptHostedProxiesProRequired to
                Words(R.string.hosted_proxies, R.string.hosted_proxies_pro_required_message, false),
        )) {
            assertEquals(prompt, words.titleId, proFeaturesTitleId(prompt))
            assertEquals(prompt, words.messageId, proFeaturesMessageId(prompt))
            assertEquals(prompt, words.hasDate, proFeaturesMessageHasDate(prompt))
        }
        assertTrue(ProFeaturesPromptUi(Sdk.ProFeaturesPromptNone).isEmpty())
    }

    @Test
    fun englishReadsAsOnTheOtherApps() {
        val english = strings(moduleFile("src/main/res/values"))
        assertEquals("Hosted proxies", english["hosted_proxies"])
        assertEquals("Get hosted proxies with UR Pro.", english["hosted_proxies_pro_required"])
        assertEquals(
            "Use hosted proxies again with UR Pro: HTTPS, SOCKS, WireGuard and OpenVPN.",
            english["hosted_proxies_pro_required_message"],
        )
        assertEquals("Your hosted proxies work until %1\$s. Keep them with UR Pro.", english["hosted_proxies_grace"])
        assertEquals(
            "SOCKS, WireGuard and OpenVPN are part of Pro, so they no longer work on your proxies. HTTP and HTTPS are moving to Pro too: they work until %1\$s. Upgrade to keep using all of them. WireGuard can take up to 30 minutes to reconnect, and OpenVPN devices need to connect again.",
            english["pro_features_stopped_grace_message"],
        )
    }

    // Google Play restricts pointing at a way to pay outside it: no build of the
    // Android app names the Embed plan or asks about special proxy needs
    @Test
    fun noBuildAsksAboutProxyNeeds() {
        assertFalse(strings(moduleFile("src/main/res/values")).containsKey("special_proxy_needs"))
        for (source in moduleFile("src").walkTopDown()) {
            if (!source.isFile || source.extension != "kt" || source.path.contains("/test/")) continue
            assertFalse(source.path, source.readText().contains("ur.io/embed"))
        }
    }

    @Test
    fun theNoticeAndTheScreensFollowOneSnapshot() {
        val application = moduleFile("src/main/java/com/bringyour/network/MainApplication.kt").readText()
        val update = application.substring(application.indexOf("private fun updateProFeatures("))
        val parts = listOf(
            "val snapshot = controller.snapshot",
            "val status = snapshot?.status?.hostedProxies",
            "prompt = snapshot?.mainPrompt.orEmpty(),",
            "endMillis = status?.endTime ?: 0L,",
            "entry = status?.entry.orEmpty(),",
            "partOfPro = status?.partOfPro ?: false,",
        ).map { update.indexOf(it) }
        assertTrue("$parts", parts.all { 0 <= it })
        assertEquals(parts.sorted(), parts)

        // a sign out takes both back to what they said before the server's word
        val close = application.substring(application.indexOf("private fun closeProFeatures()"))
            .substringBefore("fun refreshProFeatures()")
        assertTrue(close.contains("proFeaturesMainPrompt.value = com.bringyour.network.ui.connect.ProFeaturesPromptUi()"))
        assertTrue(close.contains("hostedProxies.value = com.bringyour.network.ui.connect.HostedProxiesUi()"))

        val list = moduleFile("src/main/java/com/bringyour/network/ui/account/ManageDevicesStore.kt").readText()
        assertTrue(list.contains("endMillis = snapshot.proFeatures?.hostedProxies?.endTime ?: 0L,"))
    }
}
