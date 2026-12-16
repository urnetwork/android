package com.bringyour.network.ui.settings.disclosures

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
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
        var readable = true
        var version = 7uL
        var reviewCount = 0
        var afterRead: () -> Unit = {}
        var afterAct: (String) -> Unit = {}
        val writes = mutableListOf<String>()
        val receiptIds = mutableListOf<Int>()

        override fun current() = admitted
        override fun review(): PersonalDisclosureReceipt {
            check(admitted && readable)
            val receiptId = ++reviewCount
            val snapshot = row.copy()
            val rows = listOf(snapshot).filter { it.scope == "person" }
            val catalogue = PersonalDisclosures(rows, snapshot.scope !in setOf("person", "network"), version)
            fun stamp(shown: PersonalDisclosure, active: () -> Boolean, act: String) {
                check(active() && shown === snapshot && row.sameText(shown))
                writes += act
                receiptIds += receiptId
                row = if (act == "open") row.copy(changed = false) else row.copy(acknowledged = shown.version, covered = true)
                afterAct(act)
            }
            afterRead()
            return PersonalDisclosureReceipt(catalogue,
                open = { shown, active -> stamp(shown, active, "open") },
                acknowledge = { shown, active -> stamp(shown, active, "ack") },
            )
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
            override fun review() = PersonalDisclosureReceipt(personalDisclosures(reply, "de-AT"),
                open = { _, _ -> writes += "open" },
                acknowledge = { _, _ -> writes += "ack" },
            )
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

    private class Registry(var reply: String) : PersonalDisclosureSource {
        val writes = mutableListOf<String>()
        var beforeCommit: () -> Unit = {}
        var afterCommit: () -> Unit = {}
        var reads = 0
        override fun current() = true
        override fun review(): PersonalDisclosureReceipt {
            reads++
            return PersonalDisclosureReceipt(personalDisclosures(reply, "de-AT"),
                open = { _, active ->
                    check(active())
                    writes += "open"
                },
                acknowledge = { _, active ->
                    check(active())
                    writes += "ack"
                    beforeCommit()
                    reply = reply.replaceFirst("\"acknowledged\": 0", "\"acknowledged\": 1")
                        .replaceFirst("\"covered\": false", "\"covered\": true")
                    afterCommit()
                },
            )
        }

        fun replacePolicy() {
            reply = reply.replaceFirst("\"policy_version\": 3", "\"policy_version\": 4")
        }
    }

    private fun TestScope.openFirst(model: PersonalDisclosuresModel): PersonalDisclosure {
        model.select((model.state as PersonalDisclosuresState.List).catalogue.rows.first())
        runCurrent()
        model.presented((model.state as PersonalDisclosuresState.Detail).shown)
        runCurrent()
        return (model.state as PersonalDisclosuresState.Detail).shown
    }

    @Test
    fun aPolicyChangeBeforeSelectionRequiresASeparateTapEvenForIdenticalText() = runTest {
        val source = Registry(localizedReply())
        val model = screen(source)
        val listed = (model.state as PersonalDisclosuresState.List).catalogue.rows.first()
        source.replacePolicy()
        model.select(listed)
        runCurrent()
        assertTrue(model.state is PersonalDisclosuresState.List)
        model.select(listed)
        runCurrent()
        assertTrue(model.state is PersonalDisclosuresState.List)
        assertTrue(source.writes.isEmpty())
        openFirst(model)
        assertEquals(listOf("open"), source.writes)
    }

    @Test
    fun aPolicyChangeBeforePresentationDoesNotClearAnIdenticalRowsChangedMark() = runTest {
        val source = Registry(localizedReply())
        val model = screen(source)
        model.select((model.state as PersonalDisclosuresState.List).catalogue.rows.first())
        runCurrent()
        val shown = (model.state as PersonalDisclosuresState.Detail).shown
        source.replacePolicy()
        model.presented(shown)
        runCurrent()
        assertTrue(source.writes.isEmpty())
        assertTrue(model.state is PersonalDisclosuresState.List)
    }

    @Test
    fun anIdenticalRowUnderANewPolicyCannotUseTheOldConfirmation() = runTest {
        val source = Registry(localizedReply())
        val model = screen(source)
        val reviewed = openFirst(model)
        source.replacePolicy()
        model.acknowledge(reviewed)
        runCurrent()
        model.acknowledge(reviewed)
        runCurrent()
        assertEquals(listOf("open"), source.writes)
        assertTrue(model.state is PersonalDisclosuresState.List)
        model.acknowledge(openFirst(model))
        runCurrent()
        assertEquals(listOf("open", "open", "ack"), source.writes)
    }

    @Test
    fun aNewPolicyDuringAcknowledgmentReturnsToTheListWithoutReplaying() = runTest {
        val source = Registry(localizedReply())
        val model = screen(source)
        val reviewed = openFirst(model)
        source.afterCommit = { source.replacePolicy() }
        model.acknowledge(reviewed)
        runCurrent()
        assertTrue(model.state is PersonalDisclosuresState.List)
        model.acknowledge(reviewed)
        runCurrent()
        assertEquals(listOf("open", "ack"), source.writes)
    }

    @Test
    fun anUncertainConfirmationReadsBackOnceAndNeverReplays() = runTest {
        for (available in listOf(true, false)) {
            val source = Registry(localizedReply())
            val model = screen(source)
            val reviewed = openFirst(model)
            source.afterCommit = {
                if (!available) source.reply = ""
                error("response lost")
            }
            val reads = source.reads
            model.acknowledge(reviewed)
            runCurrent()
            assertEquals(reads + 2, source.reads)
            if (available) {
                val fresh = (model.state as PersonalDisclosuresState.List).catalogue.rows.first()
                assertFalse(fresh.canAcknowledge)
            } else assertEquals(PersonalDisclosuresState.Unavailable, model.state)
            model.acknowledge(reviewed)
            runCurrent()
            assertEquals(listOf("open", "ack"), source.writes)
        }
    }

    @Test
    fun reopeningWhileAnAcknowledgmentIsDispatchedReadsOnlyTheCommittedResult() = runTest {
        val source = Registry(localizedReply())
        val model = screen(source)
        val reviewed = openFirst(model)
        val reopened = PersonalDisclosuresModel(this, StandardTestDispatcher(testScheduler))
        var competingReads = -1
        source.beforeCommit = {
            model.clear(PersonalDisclosuresState.Loading)
            val reads = source.reads
            reopened.attach(source)
            runCurrent()
            competingReads = source.reads - reads
        }
        model.acknowledge(reviewed)
        runCurrent()
        assertEquals(0, competingReads)
        assertEquals(PersonalDisclosuresState.Loading, model.state)
        val fresh = (reopened.state as PersonalDisclosuresState.List).catalogue.rows.first()
        assertFalse(fresh.canAcknowledge)
        assertEquals(listOf("open", "ack"), source.writes)
    }

    @Test
    fun aSignedLocaleMustUseThePolicyGrammarEvenWhenTheLanguageMatches() {
        val original = localizedReply()
        for (invalid in listOf("de-!", "de-", "de-a", "de--AT", "DE", "EN")) {
            val modified = original.replaceFirst("\"locale\": \"de\"", "\"locale\": \"$invalid\"")
            assertThrows(IllegalArgumentException::class.java) { personalDisclosures(modified, "de-AT") }
        }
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
            first.copy(summary = "Changed"), first.copy(signedLabel = "New provider label"),
            first.copy(asks = false), first.copy(asksText = "Different condition"), first.copy(privateLines = listOf("New")))) {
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
    fun marksAndAcknowledgmentsUseTheReceiptThatProducedEachDisplayedRow() = runTest {
        val source = Source(first.copy(locale = "pt-BR"))
        val model = screen(source)
        val detail = details(model)
        val presenting = source.reviewCount
        model.presented(detail)
        runCurrent()
        val opened = model.state as PersonalDisclosuresState.Detail
        val confirming = source.reviewCount
        model.acknowledge(opened.shown)
        runCurrent()
        assertEquals(listOf(presenting, confirming), source.receiptIds)
        assertTrue(source.reviewCount > confirming)
        assertEquals("pt-BR", opened.shown.locale)
    }

    @Test
    fun aNewPolicyHeaderRestartsSelectionEvenWhenOneSignedRowIsIdentical() = runTest {
        val source = Source(first)
        val model = screen(source)
        val row = details(model)
        model.presented(row)
        runCurrent()
        val reviewed = model.state as PersonalDisclosuresState.Detail
        source.version++
        model.acknowledge(reviewed.shown)
        runCurrent()
        val list = model.state as PersonalDisclosuresState.List
        assertEquals(source.version, list.catalogue.policyVersion)
        assertEquals(listOf("open"), source.writes)
        model.acknowledge(reviewed.shown)
        runCurrent()
        assertEquals(listOf("open"), source.writes)
    }

    @Test
    fun anUncertainAcknowledgmentIsReadBackWithoutReusingOrReplayingTheOldConfirmation() = runTest {
        for (readbackAvailable in listOf(true, false)) {
            val source = Source(first)
            val model = screen(source)
            model.presented(details(model))
            runCurrent()
            val shown = (model.state as PersonalDisclosuresState.Detail).shown
            source.afterAct = {
                source.readable = readbackAvailable
                error("native response lost after vault commit")
            }
            model.acknowledge(shown)
            runCurrent()
            if (!readbackAvailable) {
                assertEquals(PersonalDisclosuresState.Unavailable, model.state)
                source.readable = true
                model.reload()
                runCurrent()
            }
            val actual = (model.state as PersonalDisclosuresState.List).catalogue.rows.single()
            assertEquals(shown.version, actual.acknowledged)
            model.acknowledge(shown)
            runCurrent()
            assertEquals(listOf("open", "ack"), source.writes)
        }
    }

    @Test
    fun unknownCoverageAfterAnUncertainActWithdrawsTheRowAndItsConsentControl() = runTest {
        val source = Source(first)
        val model = screen(source)
        model.presented(details(model))
        runCurrent()
        val original = (model.state as PersonalDisclosuresState.Detail).shown
        source.afterAct = {
            source.row = source.row.copy(scope = "", acknowledged = 0, covered = false)
            error("member vault coverage unavailable after dispatch")
        }
        model.acknowledge(original)
        runCurrent()
        val actual = (model.state as PersonalDisclosuresState.List).catalogue
        assertTrue(actual.scopeUnavailable)
        assertTrue(actual.rows.isEmpty())
        model.select(original)
        model.acknowledge(original)
        runCurrent()
        assertEquals(listOf("open", "ack"), source.writes)
    }

    @Test
    fun aReopenedScreenReadsAfterAnAlreadyDispatchedAcknowledgmentHasReturned() = runBlocking {
        val worker = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val source = Source(first)
        suspend fun until(condition: () -> Boolean) { while (!condition()) delay(1) }
        try {
            withTimeout(8_000) {
                val old = PersonalDisclosuresModel(this, worker)
                old.attach(source)
                until { old.state is PersonalDisclosuresState.List }
                old.select((old.state as PersonalDisclosuresState.List).catalogue.rows.single())
                until { old.state is PersonalDisclosuresState.Detail }
                old.presented((old.state as PersonalDisclosuresState.Detail).shown)
                until { (old.state as? PersonalDisclosuresState.Detail)?.opened == true }
                source.afterAct = {
                    entered.countDown()
                    check(finish.await(5, TimeUnit.SECONDS))
                }
                old.acknowledge((old.state as PersonalDisclosuresState.Detail).shown)
                withContext(Dispatchers.IO) { check(entered.await(5, TimeUnit.SECONDS)) }
                old.clear(PersonalDisclosuresState.Loading)
                val reads = source.reviewCount
                val reopened = PersonalDisclosuresModel(this, worker)
                reopened.attach(source)
                yield()
                withContext(worker) {
                    assertEquals(reads, source.reviewCount)
                    assertEquals(PersonalDisclosuresState.Loading, reopened.state)
                }
                finish.countDown()
                until { reopened.state is PersonalDisclosuresState.List }
                val actual = (reopened.state as PersonalDisclosuresState.List).catalogue.rows.single()
                assertEquals(actual.version, actual.acknowledged)
                assertEquals(listOf("open", "ack"), source.writes)
            }
        } finally {
            finish.countDown()
            worker.close()
        }
    }

    @Test
    fun sameValuesAfterReplacingTheActorCannotReviveACollectedDetail() = runTest {
        val source = Source(first)
        val model = screen(source)
        model.presented(details(model))
        runCurrent()
        val stale = (model.state as PersonalDisclosuresState.Detail).shown
        source.admitted = false
        assertEquals(PersonalDisclosuresState.Unavailable, model.state)
        val replacement = Source(first)
        model.attach(replacement)
        runCurrent()
        model.acknowledge(stale)
        runCurrent()
        assertTrue(replacement.writes.isEmpty())
        assertEquals(listOf("open"), source.writes)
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
        val missingScope = personalDisclosures(list(item.replace("\"scope\":\"person\",", "")), "de-DE")
        assertTrue(missingScope.rows.isEmpty())
        assertTrue(missingScope.scopeUnavailable)
        assertEquals("pt-BR", personalDisclosures(list(item.replace("\"en\"", "\"pt-BR\""), locale = "pt-PT"), "pt-PT").rows.single().locale)
        assertTrue(personalDisclosures(list(""), "de-DE").rows.isEmpty())
        for (invalid in listOf(list("", policy = 0), list("$item,$item"), list(item, locale = "ja"),
            list(item.replace("\"en\"", "\"fr\"")), list(item.replace("\"en\"", "\"de--DE\"")),
            list(item.replace("Signed summary", "")))) {
            assertTrue(runCatching { personalDisclosures(invalid, "de-DE") }.isFailure)
        }
        assertTrue(first.copy(asks = false).canAcknowledge)
        assertFalse(first.copy(scope = "network").canAcknowledge)
    }
}
