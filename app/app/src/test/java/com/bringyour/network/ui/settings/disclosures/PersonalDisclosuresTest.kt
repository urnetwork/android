package com.bringyour.network.ui.settings.disclosures

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PersonalDisclosuresTest {
    private val first = PersonalDisclosure("harness:one", 2, 4, "en", "person", true, "Before use", "",
        "Signed summary", listOf("Data sent"), listOf("Kept private"), 0, false, true)
    private class Source(var row: PersonalDisclosure) : PersonalDisclosureSource {
        var admitted = true
        val writes = mutableListOf<String>()
        var afterRead: () -> Unit = {}
        override fun current() = admitted
        override fun read(): PersonalDisclosures = PersonalDisclosures(listOf(row), false).also { afterRead() }
        override fun open(shown: PersonalDisclosure, active: () -> Boolean) {
            check(active())
            writes += "open"
            row = row.copy(changed = false)
        }
        override fun acknowledge(shown: PersonalDisclosure, active: () -> Boolean) {
            check(active())
            writes += "ack"
            row = row.copy(acknowledged = shown.version, covered = true)
        }
    }
    private fun TestScope.screen(source: PersonalDisclosureSource) =
        PersonalDisclosuresModel(this, StandardTestDispatcher(testScheduler)).also { it.attach(source); runCurrent() }

    private fun TestScope.details(model: PersonalDisclosuresModel): PersonalDisclosure {
        model.select((model.state as PersonalDisclosuresState.List).catalogue.rows.single())
        runCurrent()
        return (model.state as PersonalDisclosuresState.Detail).shown
    }

    private fun localizedReply() = checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/disclosures/localized.json"))
        .bufferedReader().use { it.readText() }

    @Test
    fun onlyTheSupportedReplyVersionAndTheLegacyEnvelopeCanShowSignedText() {
        val reply = localizedReply()
        val expected = personalDisclosures(reply, "de-AT")
        assertEquals(listOf("de", "en"), expected.rows.map { it.locale })
        assertEquals(expected, personalDisclosures(reply.replaceFirst("\"v\": 1,", ""), "de-AT"))
        for (version in listOf("2", "\"1\"", "1, \"v\": 1")) {
            assertThrows(IllegalArgumentException::class.java) {
                personalDisclosures(reply.replaceFirst("\"v\": 1", "\"v\": $version"), "de-AT")
            }
        }
    }

    @Test fun anUnsupportedReplyPreventsOpening() = checkRevalidation(alreadyOpened = false)
    @Test fun anUnsupportedReplyPreventsAcknowledging() = checkRevalidation(alreadyOpened = true)

    private fun checkRevalidation(alreadyOpened: Boolean) = runTest {
        var reply = localizedReply()
        val writes = mutableListOf<String>()
        val model = screen(object : PersonalDisclosureSource {
            override fun current() = true
            override fun read() = personalDisclosures(reply, "de-AT")
            override fun open(shown: PersonalDisclosure, active: () -> Boolean) { writes += "open" }
            override fun acknowledge(shown: PersonalDisclosure, active: () -> Boolean) { writes += "ack" }
        })
        model.select((model.state as PersonalDisclosuresState.List).catalogue.rows.first())
        runCurrent()
        if (alreadyOpened) {
            model.presented((model.state as PersonalDisclosuresState.Detail).shown)
            runCurrent()
        }
        val detail = model.state as PersonalDisclosuresState.Detail
        assertEquals(alreadyOpened, detail.opened)
        reply = reply.replaceFirst("\"v\": 1", "\"v\": 2")
        if (alreadyOpened) model.acknowledge(detail.shown) else model.presented(detail.shown)
        runCurrent()
        assertEquals(if (alreadyOpened) listOf("open") else emptyList<String>(), writes)
        assertEquals(PersonalDisclosuresState.Unavailable, model.state)
    }

    @Test
    fun fullTextMustBeOpenedThenExplicitlyAcknowledgedAndReadBack() = runTest {
        val source = Source(first)
        val screen = screen(source)
        val row = details(screen)
        screen.acknowledge(row)
        runCurrent()
        assertTrue(source.writes.isEmpty())
        screen.presented(row)
        runCurrent()
        val complete = screen.state as PersonalDisclosuresState.Detail
        assertTrue(complete.opened)
        assertEquals(listOf("open"), source.writes)
        screen.acknowledge(complete.shown)
        runCurrent()
        val acknowledged = screen.state as PersonalDisclosuresState.Detail
        assertEquals(listOf("open", "ack"), source.writes)
        assertFalse(acknowledged.shown.canAcknowledge)
    }

    @Test
    fun aDisclosureThatAsksNothingCanBeAcknowledgedVoluntarilyAfterReview() = runTest {
        val source = Source(first.copy(asks = false, asksText = "asks nothing", covered = true))
        val screen = screen(source)
        val displayed = details(screen)
        assertEquals(PersonalDisclosure.Coverage.NoAcknowledgmentNeeded, displayed.coverage)
        screen.presented(displayed)
        runCurrent()
        assertEquals(listOf("open"), source.writes)
        screen.acknowledge((screen.state as PersonalDisclosuresState.Detail).shown)
        runCurrent()
        assertEquals(listOf("open", "ack"), source.writes)
        assertFalse((screen.state as PersonalDisclosuresState.Detail).shown.canAcknowledge)
    }

    @Test
    fun aNewRevisionLocaleScopeOrSignedLineInvalidatesTheReviewedNotice() = runTest {
        for (next in listOf(first.copy(revision = 5), first.copy(locale = "ja"), first.copy(scope = "network"),
            first.copy(summary = "Changed"))) {
            val source = Source(first)
            val screen = screen(source)
            screen.presented(details(screen))
            runCurrent()
            val reviewed = (screen.state as PersonalDisclosuresState.Detail).shown
            source.row = next
            screen.acknowledge(reviewed)
            runCurrent()
            assertEquals(listOf("open"), source.writes)
            assertTrue(screen.state is PersonalDisclosuresState.List)
        }
    }

    @Test
    fun aSignOutDuringRevalidationAndAReplacedPageCannotAct() = runTest {
        for (replacePage in listOf(false, true)) {
            val source = Source(first)
            val screen = screen(source)
            screen.presented(details(screen))
            runCurrent()
            val reviewed = (screen.state as PersonalDisclosuresState.Detail).shown
            source.afterRead = {
                if (replacePage) screen.clear(PersonalDisclosuresState.Loading) else source.admitted = false
            }
            screen.acknowledge(reviewed)
            runCurrent()
            assertEquals(listOf("open"), source.writes)
            assertEquals(if (replacePage) PersonalDisclosuresState.Loading else PersonalDisclosuresState.Unavailable, screen.state)
        }
    }

    @Test
    fun anEarlierVersionRemainsRecordedAfterItsGraceExpires() {
        val withinGrace = first.copy(version = 5, acknowledged = 4, covered = true)
        assertEquals(PersonalDisclosure.Coverage.EarlierInGrace, withinGrace.coverage)
        val expired = withinGrace.copy(covered = false)
        assertEquals(4L, expired.acknowledged)
        assertEquals(PersonalDisclosure.Coverage.CurrentRequired, expired.coverage)
        assertTrue(expired.canAcknowledge)
        assertEquals(PersonalDisclosure.Coverage.Current, withinGrace.copy(acknowledged = 5).coverage)
    }

    @Test
    fun theSignedRegistryDistinguishesMissingPolicyUnknownScopeAndPersonalRecords() {
        val item = """{"id":"harness:one","version":2,"revision":4,"locale":"en","scope":"person","asks":true,"asks_text":"Before use","summary":"Signed summary","exposed":[],"private":[],"acknowledged":0,"covered":false,"changed":true}"""
        fun list(rows: String, policy: Int = 7, locale: String = "de-DE") =
            """{"policy_version":$policy,"locale":"$locale","disclosures":[$rows]}"""
        val network = item.replace("harness:one", "compute:two").replace("person", "network")
        val unknown = item.replace("harness:one", "compute:three").replace("person", "")
        val catalogue = personalDisclosures(list("$network,$item,$unknown"), "de-DE")
        assertEquals(listOf("harness:one"), catalogue.rows.map { it.id })
        assertTrue(catalogue.scopeUnavailable)
        assertEquals("pt-BR", personalDisclosures(list(item.replace("\"en\"", "\"pt-BR\""), locale = "pt-PT"), "pt-PT").rows.single().locale)
        assertTrue(personalDisclosures(list(""), "de-DE").rows.isEmpty())
        for (invalid in listOf(list("", policy = 0), list("$item,$item"), list(item, locale = "ja"),
            list(item.replace("\"en\"", "\"fr\"")), list(item.replace("Signed summary", "")))) {
            assertTrue(runCatching { personalDisclosures(invalid, "de-DE") }.isFailure)
        }
        assertTrue(first.copy(asks = false).canAcknowledge)
        assertFalse(first.copy(scope = "network").canAcknowledge)
    }
}
