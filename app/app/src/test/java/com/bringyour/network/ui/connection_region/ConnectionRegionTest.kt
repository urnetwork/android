package com.bringyour.network.ui.connection_region

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The connection region (ingress country) picker, the login control and the
 * settings picker sharing one stored value, and the can't-reach prompt.
 */
class ConnectionRegionTest {

    /**
     * Stands in for the network space: keeps only codes the catalog knows,
     * like `NetworkSpace.SetIngressCountryCode`
     */
    private class FakeStore(
        private val knownCodes: Set<String>,
        var value: String = "",
    ) : ConnectionRegionStore {
        var setCount = 0
        override fun get(): String = value
        override fun set(countryCode: String): String {
            setCount += 1
            value = if (countryCode in knownCodes) countryCode else ""
            return value
        }
    }

    private class FakeCatalog : ConnectionRegionCatalog {
        override fun countryCodes() = listOf("tr", "cn", "ru")
        override fun dohUrls(countryCode: String) = when (countryCode) {
            "cn" -> listOf("https://dns.alidns.com/dns-query")
            else -> listOf()
        }
        override fun plainDnsServers(countryCode: String) = when (countryCode) {
            "cn" -> listOf("223.5.5.5")
            else -> listOf()
        }
        // the sdk's order (ConnectionRegionOrder, tested in the sdk), here by
        // name: what the model is handed is what it shows
        override fun order(codes: List<String>, names: List<String>) =
            listOf(UNDISCLOSED_REGION) + codes.zip(names).sortedBy { it.second }.map { it.first }
    }

    private val names = mapOf("cn" to "China", "ru" to "Russia", "tr" to "Türkiye")

    private fun model(store: ConnectionRegionStore) = ConnectionRegionModel(
        store = store,
        catalog = FakeCatalog(),
        displayName = { names.getValue(it) },
    )

    @Test
    fun optionsAreExactlyTheSdkRegionsPlusUndisclosed() {
        val m = model(FakeStore(setOf("cn", "ru", "tr")))
        val options = m.options()
        assertEquals(
            listOf(UNDISCLOSED_REGION, "cn", "ru", "tr"),
            options.map { it.countryCode },
        )
        assertEquals(
            listOf(null, "China", "Russia", "Türkiye"),
            options.map { it.displayName },
        )
        assertTrue(options.first().isUndisclosed)
    }

    @Test
    fun selectionStoresTheCodeAndUndisclosedStoresEmpty() {
        val store = FakeStore(setOf("cn", "ru", "tr"))
        val m = model(store)

        assertEquals("cn", m.select("cn"))
        assertEquals("cn", store.value)
        assertEquals("cn", m.selected)

        assertEquals("", m.select(UNDISCLOSED_REGION))
        assertEquals("", store.value)
        assertEquals("", m.selected)
    }

    @Test
    fun selectionShowsWhatTheStoreKept() {
        // an unknown code is stored as undisclosed
        val store = FakeStore(setOf("cn"))
        val m = model(store)
        assertEquals("", m.select("zz"))
        assertEquals("", m.selected)
    }

    @Test
    fun resolversShowEncryptedFallbackOrDefaults() {
        val m = model(FakeStore(setOf("cn", "ru", "tr")))
        val cn = m.resolvers("cn")
        assertEquals(listOf("https://dns.alidns.com/dns-query"), cn.dohUrls)
        assertEquals(listOf("223.5.5.5"), cn.plainDnsServers)
        assertFalse(cn.usesDefaults)
        assertTrue(m.resolvers("ru").usesDefaults)
        assertTrue(m.resolvers(UNDISCLOSED_REGION).usesDefaults)
    }

    @Test
    fun loginControlAndSettingsPickerShareTheStoredValue() {
        val store = FakeStore(setOf("cn", "ru", "tr"), value = "ru")
        val login = model(store)
        val settings = model(store)
        assertEquals("ru", login.selected)
        assertEquals("ru", settings.selected)

        login.select("cn")
        settings.refresh()
        assertEquals("cn", settings.selected)

        settings.select(UNDISCLOSED_REGION)
        login.refresh()
        assertEquals("", login.selected)

        // a later screen (after a restart) reads the persisted value
        assertEquals("", model(store).selected)
    }

    // The texts of a failure are the sdk's rule (sdk cant_reach.go
    // IsCantReachError), tested there with every app's cases, so the four apps
    // can't drift apart again (support inbox 7956, 7973). Here a fake stands
    // in for it: the app's own part is asking it, with a transport
    // exception's text or any other failure's message.

    // Android's own transport exceptions are the sdk's call too, by their
    // text, which names their class: one of them alone no longer raises the
    // prompt (the sdk's hold, sdk cant_reach.go)
    @Test
    fun androidTransportFailuresAreTheSdksCall() {
        val asked = mutableListOf<String>()
        val sdkRule = { message: String -> asked.add(message); false }
        assertFalse(isUrnetworkUnreachable(UnknownHostException("api.example"), sdkRule))
        assertFalse(isUrnetworkUnreachable(SocketTimeoutException(), sdkRule))
        assertFalse(isUrnetworkUnreachable(ConnectException(), sdkRule))
        assertFalse(isUrnetworkUnreachable(NoRouteToHostException(), sdkRule))
        assertEquals(
            listOf(
                "java.net.UnknownHostException: api.example",
                "java.net.SocketTimeoutException",
                "java.net.ConnectException",
                "java.net.NoRouteToHostException",
            ),
            asked,
        )
        assertTrue(isUrnetworkUnreachable(SocketTimeoutException("timeout")) { true })
    }

    @Test
    fun aFailuresTextIsTheSdksCall() {
        val asked = mutableListOf<String>()
        assertTrue(isUrnetworkUnreachable(Exception("http request attempts exhausted")) { asked.add(it); true })
        assertFalse(isUrnetworkUnreachable(Exception("401 Unauthorized: invalid jwt")) { asked.add(it); false })
        assertEquals(listOf("http request attempts exhausted", "401 Unauthorized: invalid jwt"), asked)
    }

    @Test
    fun noFailureAndNoTextAreNotUnreachable() {
        assertFalse(isUrnetworkUnreachable(null) { true })
        assertFalse(isUrnetworkUnreachable(Exception()) { true })
    }

    // Signed in, Windows alone raised the prompt as the window's diagnosis
    // turned to the platform being unreachable; android now does too, by the
    // sdk's rule (CantReachOnStall), reported by MainService's window status
    // listener.
    @Test
    fun aSignedInStallRaisesThePromptByTheSdksRule() {
        val asked = mutableListOf<Pair<String, String>>()
        val prompt = CantReachPrompt(
            cantReachText = { false },
            cantReachOnStall = { previous, current ->
                asked.add(previous to current)
                current == "platform-unreachable" && previous != current
            },
        )

        assertFalse(prompt.reportStall("", "evaluating"))
        assertFalse(prompt.visible.value)

        assertTrue(prompt.reportStall("evaluating", "platform-unreachable"))
        assertTrue(prompt.visible.value)

        prompt.dismiss()
        assertFalse(prompt.reportStall("platform-unreachable", "platform-unreachable"))
        assertFalse(prompt.visible.value)

        assertEquals(
            listOf("" to "evaluating", "evaluating" to "platform-unreachable", "platform-unreachable" to "platform-unreachable"),
            asked,
        )
    }

    private fun stallPrompt() = CantReachPrompt(
        cantReachText = { it.contains("no such host") },
        cantReachOnStall = { previous, current -> current == "platform-unreachable" && previous != current },
    )

    // MainService reports with the app closed. The prompt stayed up until the
    // user closed it, so an outage of the night before showed over a connection
    // that worked when the app was opened.
    @Test
    fun aStallsPromptGoesOnceTheWindowSaysSomethingElse() {
        val prompt = stallPrompt()
        prompt.reportStall("evaluating", "platform-unreachable")
        assertTrue(prompt.visible.value)
        // still so
        prompt.reportStall("platform-unreachable", "platform-unreachable")
        assertTrue(prompt.visible.value)
        assertFalse(prompt.reportStall("platform-unreachable", "evaluating"))
        assertFalse(prompt.visible.value)
        // the next turn raises it again
        assertTrue(prompt.reportStall("evaluating", "platform-unreachable"))
        assertTrue(prompt.visible.value)
        // the connection ended
        prompt.reportStall("platform-unreachable", "")
        assertFalse(prompt.visible.value)
    }

    @Test
    fun anApiFailuresPromptOutlastsTheWindowsDiagnosis() {
        // raised by the failure alone
        val failed = stallPrompt()
        failed.report(Exception("no such host"))
        failed.reportStall("", "evaluating")
        assertTrue(failed.visible.value)
        // by the failure, then the window
        failed.reportStall("evaluating", "platform-unreachable")
        failed.reportStall("platform-unreachable", "evaluating")
        assertTrue(failed.visible.value)

        // by the window, then the failure
        val both = stallPrompt()
        both.reportStall("evaluating", "platform-unreachable")
        both.report(Exception("no such host"))
        both.reportStall("platform-unreachable", "evaluating")
        assertTrue(both.visible.value)
    }

    // A prompt a failed call raised stayed up over a working connection until it
    // was closed by hand. It goes once the connection turns connected, as on
    // Windows and Apple, unless the window says the platform is unreachable.
    @Test
    fun aFailuresPromptGoesOnceTheConnectionConnects() {
        val prompt = stallPrompt()
        prompt.report(Exception("no such host"))
        prompt.noteConnection(connected = false, stallReason = "")
        assertTrue(prompt.visible.value)
        // connected, but the platform unreachable: URnetwork was not reached
        prompt.noteConnection(connected = true, stallReason = "platform-unreachable")
        assertTrue(prompt.visible.value)
        prompt.noteConnection(connected = true, stallReason = "")
        assertFalse(prompt.visible.value)
        // a failure while still connected shows until the next connect
        prompt.report(Exception("no such host"))
        prompt.noteConnection(connected = true, stallReason = "")
        assertTrue(prompt.visible.value)
        prompt.noteConnection(connected = false, stallReason = "")
        prompt.noteConnection(connected = true, stallReason = "")
        assertFalse(prompt.visible.value)
    }

    // Without a connection the balance fails every minute, and the prompt was
    // back over the page 48 s after a Close. The Close is the sdk's to keep;
    // what else takes the prompt away is no Close.
    @Test
    fun onlyTheUsersCloseIsToldToTheSdk() {
        var closed = 0
        val prompt = CantReachPrompt(
            cantReachText = { closed == 0 },
            cantReachOnStall = { previous, current -> current == "platform-unreachable" && previous != current },
            noteCantReachClosed = { closed += 1 },
        )
        val failure = Exception("dial tcp 192.0.2.1:443: i/o timeout")

        assertTrue(prompt.report(failure))
        prompt.dismiss()
        assertTrue(prompt.report(failure))
        prompt.noteConnection(connected = true, stallReason = "")
        assertFalse(prompt.visible.value)
        assertEquals(0, closed)

        assertTrue(prompt.report(failure))
        prompt.close()
        assertFalse(prompt.visible.value)
        assertEquals(1, closed)
        assertFalse(prompt.report(failure))
        assertFalse(prompt.visible.value)

        // a connect that fails still raises it
        assertTrue(prompt.reportStall("evaluating", "platform-unreachable"))
        assertTrue(prompt.visible.value)
    }

    // Close, Back and a tap beside the box are the user's Close. The way to the
    // picker is not.
    @Test
    fun theBoxClosesByCloseAndOpensThePickerByDismiss() {
        val file = listOf("", "app/", "app/app/")
            .map { java.io.File(it + "src/main/java/com/bringyour/network/ui/connection_region/ConnectionRegionUi.kt") }
            .first { it.isFile }
        val box = file.readText().substringAfter("fun CantReachRegionPrompt(").substringBefore("fun ConnectionRegionPicker(")
        assertTrue(box, box.contains("onDismissRequest = { prompt.close() }"))
        assertTrue(box, Regex("""dismissButton = \{\s+URTextButton\(onClick = \{ prompt\.close\(\) \}\)""").containsMatchIn(box))
        assertTrue(box, Regex("""prompt\.dismiss\(\)\s+viewModel\.model\.refresh\(\)\s+showPicker = true""").containsMatchIn(box))
    }

    // The service reports no connection before first unlock, when no sdk object
    // is loaded: that report asks the sdk nothing.
    @Test
    fun noConnectionAsksTheSdkNothing() {
        val prompt = CantReachPrompt(
            cantReachText = { false },
            cantReachOnStall = { _, _ -> throw AssertionError("asked the sdk") },
        )
        prompt.noteConnection(connected = false, stallReason = "")
        assertFalse(prompt.visible.value)
    }

    // The service tells the prompt about the connection, and a sign-in that
    // lands closes it.
    @Test
    fun theConnectionAndASignInEndThePrompt() {
        fun source(path: String): String {
            val file = listOf("", "app/", "app/app/")
                .map { java.io.File(it + "src/main/java/com/bringyour/network/$path") }
                .firstOrNull { it.isFile }
            assertTrue("$path not found", file != null)
            return file!!.readText()
        }
        val service = source("MainService.kt")
        val update = service.substring(
            service.indexOf("fun updateWindowStatus(windowStatus: WindowStatus) {"),
            service.indexOf("windowStatusChangeSub = currentDevice.addWindowStatusChangeListener"),
        )
        assertTrue(update, update.contains("connected = 0 < providerCount\n            // connected: URnetwork was reached, and any can't-reach prompt is over\n            CantReachPrompt.shared.noteConnection(connected, stallReason)"))
        val detach = service.substring(
            service.indexOf("    private fun detachDeviceBindings(closePacketFlow: Boolean) {"),
        ).substringBefore("windowStallReason = \"\"")
        assertTrue(detach, detach.contains("CantReachPrompt.shared.noteConnection(false, \"\")"))

        val application = source("MainApplication.kt")
        val from = application.indexOf("internal fun authenticateLoginClient(")
        assertTrue(0 <= from)
        val authenticate = application.substring(from, application.indexOf("\n    }\n", from))
        assertTrue(
            authenticate,
            authenticate.contains("if (completion is LoginClientCompletion.Ready) {") &&
                authenticate.contains("CantReachPrompt.shared.dismiss()"),
        )
    }

    @Test
    fun aClosedPromptStaysClosed() {
        val prompt = stallPrompt()
        prompt.reportStall("evaluating", "platform-unreachable")
        prompt.dismiss()
        prompt.reportStall("platform-unreachable", "platform-unreachable")
        assertFalse(prompt.visible.value)
        // and does not take down a failure's after it
        prompt.report(Exception("no such host"))
        prompt.reportStall("platform-unreachable", "evaluating")
        assertTrue(prompt.visible.value)
    }

    @Test
    fun theWindowStatusListenerReportsEveryDiagnosisToThePrompt() {
        val file = listOf("", "app/", "app/app/")
            .map { java.io.File(it + "src/main/java/com/bringyour/network/MainService.kt") }
            .firstOrNull { it.isFile }
        assertTrue("MainService.kt not found", file != null)
        val source = file!!.readText()
        val update = source.substring(
            source.indexOf("fun updateWindowStatus(windowStatus: WindowStatus) {"),
            source.indexOf("windowStatusChangeSub = currentDevice.addWindowStatusChangeListener"),
        )
        assertTrue(update, update.contains("CantReachPrompt.shared.reportStall(windowStallReason, stallReason)"))
        assertTrue(update, update.contains("windowStallReason = stallReason"))
        // a new device starts from no diagnosis, and the last one's prompt goes
        assertTrue(source.contains("windowStatusChangeSub = null\n        windowStallReason = \"\""))
        val detach = source.substring(
            source.indexOf("    private fun detachDeviceBindings(closePacketFlow: Boolean) {"),
        ).substringBefore("windowStallReason = \"\"")
        assertTrue(detach, detach.contains("CantReachPrompt.shared.reportStall(windowStallReason, \"\")"))
    }

    @Test
    fun promptShowsOnlyForUnreachableAndNeverChangesTheRegion() {
        val store = FakeStore(setOf("cn", "ru", "tr"), value = "ru")
        // the sdk's rule, faked: only a resolver failure is unreachable here
        val prompt = CantReachPrompt(cantReachText = { it.contains("no such host") })

        assertFalse(prompt.report(Exception("401 Unauthorized: invalid jwt")))
        assertFalse(prompt.visible.value)
        assertFalse(prompt.report(null))
        assertFalse(prompt.visible.value)

        assertTrue(prompt.report(Exception("dial tcp: lookup api.example: no such host")))
        assertTrue(prompt.visible.value)

        prompt.dismiss()
        assertFalse(prompt.visible.value)

        assertEquals("ru", store.value)
        assertEquals(0, store.setCount)
    }
}
