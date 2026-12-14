package com.bringyour.network.ui.account.bridge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BridgePublishingTest {
    private class Source : BridgePublishingSource {
        var valid = true
        var shown = BridgeDisclosure(BRIDGE_DISCLOSURE, 2, 3, "en", true, "Before publishing", "Summary",
            listOf("Exposed line"), listOf("Private line"), "person", 0, false)
        val events = mutableListOf<String>()
        var policyChanged: (() -> Unit)? = null
        override fun current() = valid
        override fun verified() = valid
        override fun disclosure(locale: String) = shown
        override fun open(shown: BridgeDisclosure) { events += "opened" }
        override fun acknowledge(shown: BridgeDisclosure) {
            events += "acknowledged"
            this.shown = shown.copy(acknowledged = shown.version, covered = true)
        }
        var registering: () -> Unit = {}
        var refreshing: () -> Unit = {}
        var reviewRequested: (() -> Unit)? = null
        override fun subscribe(registration: BridgeRegistration, changed: () -> Unit, policyChanged: () -> Unit, reviewRequested: () -> Unit) {
            registering()
            check(registration.current())
            events += "subscribed"
            this.policyChanged = policyChanged
            this.reviewRequested = reviewRequested
            registration.keep(AutoCloseable { events += "closed" })
        }
        override fun refresh() { events += "refresh"; refreshing() }
    }

    private fun TestScope.screen(source: Source, locale: String = "en") = BridgePublishing(this, StandardTestDispatcher(testScheduler)) {}.also {
        it.bind(source, locale)
    }

    private fun TestScope.review(screen: BridgePublishing): BridgeDisclosure {
        screen.review()
        runCurrent()
        val first = (screen.state as BridgePublishingState.Review).shown
        screen.enable(first)
        screen.opened(first)
        runCurrent()
        return (screen.state as BridgePublishingState.Review).shown
    }

    @Test
    fun enablesAfterTheShownTextWasOpenedAcknowledgedAndReadBack() = runTest {
        val source = Source()
        val screen = screen(source)
        val shown = review(screen)
        assertEquals(listOf("opened"), source.events)
        screen.enable(shown)
        runCurrent()
        assertEquals(listOf("opened", "acknowledged", "subscribed", "refresh"), source.events)
        assertEquals(BridgePublishingState.Live, screen.state)
        screen.dismiss()
        assertEquals("closed", source.events.last())
        source.policyChanged?.invoke()
        runCurrent()
        assertEquals(BridgePublishingState.Off, screen.state)
    }

    @Test
    fun changedRevisionLocaleOrOwnerCannotAcknowledgeEarlierText() = runTest {
        for (change in listOf("revision", "locale", "owner", "scope")) {
            val source = Source()
            val screen = screen(source)
            val reviewed = review(screen)
            screen.enable(reviewed)
            when (change) {
                "revision" -> source.shown = source.shown.copy(revision = 4)
                "locale" -> screen.bind(source, "ja")
                "owner" -> screen.bind(Source(), "en")
                "scope" -> source.valid = false
            }
            runCurrent()
            assertEquals(listOf("opened"), source.events)
            screen.stop()
        }
    }

    @Test
    fun networkCoverageCannotBeGrantedByTheDeviceAndLossClosesAnExistingSubscription() = runTest {
        val source = Source()
        source.shown = source.shown.copy(scope = "network")
        val screen = screen(source)
        val waiting = review(screen)
        assertFalse(waiting.mayEnable)
        screen.enable(waiting)
        runCurrent()
        assertEquals(listOf("opened"), source.events)

        screen.dismiss()
        source.shown = source.shown.copy(covered = true, acknowledged = 2)
        screen.enable(review(screen))
        runCurrent()
        assertEquals(BridgePublishingState.Live, screen.state)
        assertFalse("acknowledged" in source.events)
        source.shown = source.shown.copy(version = 3, covered = false)
        source.policyChanged?.invoke()
        runCurrent()
        assertEquals("closed", source.events.last())
        assertEquals(BridgePublishingState.Unavailable, screen.state)
        screen.stop()
    }

    @Test
    fun dismissalDuringRegistrationOrRefreshRetiresEveryAcquiredListener() = runTest {
        for (duringRefresh in listOf(false, true)) {
            val source = Source()
            val screen = screen(source)
            if (duringRefresh) source.refreshing = {
                screen.dismiss()
                assertEquals("closed", source.events.last())
            } else source.registering = { screen.bind(Source(), "en") }
            screen.enable(review(screen))
            runCurrent()
            assertEquals(BridgePublishingState.Off, screen.state)
            assertEquals(if (duringRefresh) 1 else 0, source.events.count { it == "subscribed" })
            assertEquals(if (duringRefresh) 1 else 0, source.events.count { it == "closed" })
            screen.stop()
        }
    }

    @Test
    fun policyChangesWithoutNativeEventsExpireLiveUse() = runTest {
        val source = Source()
        val screen = screen(source)
        screen.enable(review(screen))
        runCurrent()
        source.shown = source.shown.copy(revision = 4)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(BridgePublishingState.Unavailable, screen.state)
        assertEquals("closed", source.events.last())
        screen.stop()
    }

    @Test
    fun nativeRequestClosesLiveAndShowsTheCurrentSignedTextWithoutAcceptingIt() = runTest {
        val source = Source()
        val screen = screen(source)
        screen.enable(review(screen))
        runCurrent()
        val request = source.reviewRequested!!
        source.shown = source.shown.copy(version = 3, covered = false)
        request()
        runCurrent()
        val latest = screen.state as BridgePublishingState.Review
        assertEquals(3L, latest.shown.version)
        assertFalse(latest.opened)
        assertEquals("closed", source.events.last())
        assertEquals(1, source.events.count { it == "acknowledged" })
        screen.stop()
        request()
        runCurrent()
        assertEquals(BridgePublishingState.Off, screen.state)
    }

    @Test
    fun siblingLanguageFallbackKeepsTheSignedTextAndRefusesAChangedSibling() = runTest {
        val requested = "pt-PT"
        val item = """{"id":"listeners:publish","version":2,"revision":3,"locale":"pt-BR","asks":true,"asks_text":"Antes","summary":"Resumo","exposed":["Visível"],"private":["Privado"],"scope":"person","acknowledged":0,"covered":false}"""
        fun listFor(locale: String) = """{"locale":"$locale","disclosures":[$item]}"""
        val wire = listFor(requested)
        val signed = bridgeDisclosure(wire, requested)
        fun versioned(field: String) = bridgeDisclosure(wire.replaceFirst("{", "{$field,"), requested)
        assertEquals(signed, versioned("\"v\":1"))
        assertTrue(runCatching { versioned("\"v\":2") }.isFailure)
        assertTrue(runCatching { versioned("\"v\":1,\"v\":1") }.isFailure)
        assertEquals(BridgeDisclosure(BRIDGE_DISCLOSURE, 2, 3, "pt-BR", true, "Antes", "Resumo",
            listOf("Visível"), listOf("Privado"), "person", 0, false), signed)
        assertEquals(signed, bridgeDisclosure(listFor("pt-BR"), "pt-BR"))
        assertEquals(signed.copy(locale = "pt"), bridgeDisclosure(wire.replace("pt-BR", "pt"), requested))
        assertEquals(signed, bridgeDisclosure(listFor("pt"), "PT"))
        assertTrue(runCatching { bridgeDisclosure(listFor("es-PT"), "es-PT") }.isFailure)
        assertTrue(runCatching { bridgeDisclosure(listFor("pt-BR"), requested) }.isFailure)
        assertTrue(runCatching { bridgeDisclosure(listFor(""), requested) }.isFailure)
        for (malformed in listOf("pt--", "pt-💡")) {
            assertTrue(runCatching { bridgeDisclosure(wire.replace("pt-BR", malformed), requested) }.isFailure)
        }

        val source = Source().also { it.shown = signed }
        val screen = screen(source, requested)
        val reviewed = review(screen)
        assertEquals(signed, reviewed)
        source.shown = bridgeDisclosure(wire.replace("pt-BR", "pt-AO"), requested)
        screen.enable(reviewed)
        runCurrent()
        assertEquals(listOf("opened"), source.events)
        assertEquals(BridgePublishingState.Unavailable, screen.state)
        screen.stop()
    }

    @Test
    fun readsOnlyTheSignedScopedPublishTextAndRecognizesOnlyItsNativeRequest() {
        val item = """{"id":"listeners:publish","version":2,"revision":3,"locale":"en","asks":true,"asks_text":"before","summary":"summary","exposed":["one"],"private":["two"],"scope":"person","acknowledged":0,"covered":false}"""
        fun parse(body: String) = bridgeDisclosure("""{"locale":"de-DE","disclosures":[$body]}""", "de-DE")
        assertEquals("en", parse(item).locale)
        assertEquals("en", bridgeDisclosure("""{"locale":"","disclosures":[$item]}""", "en").locale)
        assertTrue(runCatching { bridgeDisclosure("""{"disclosures":[$item]}""", "en") }.isFailure)
        for (invalid in listOf("$item,$item", item.replace("listeners:publish", "other"),
            item.replace("\"en\"", "\"fr\""), item.replace("\"person\"", "\"\""), item.replace("\"two\"", "\"\""))) {
            assertTrue(runCatching { parse(invalid) }.isFailure)
        }
        assertTrue(bridgePublishRequest("""{"method":"disclosure","disclosureId":"listeners:publish","disclosureVersion":2}"""))
        assertFalse(bridgePublishRequest("""{"method":"disclosure","disclosureId":"other","disclosureVersion":2}"""))
    }
}
