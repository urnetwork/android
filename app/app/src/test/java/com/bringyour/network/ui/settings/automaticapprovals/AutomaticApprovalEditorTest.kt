package com.bringyour.network.ui.settings.automaticapprovals

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutomaticApprovalEditorTest {
    private val ask = AutomaticApprovalMode.Ask
    private val auto = AutomaticApprovalMode.Auto

    private fun autoJson(prior: String = "ask", ack: Boolean = true) =
        """{"mode":"$prior","target_mode":"auto","disclosure_version":2,"acknowledged":$ack,
          "disclosure":{"id":"approvals:auto","version":2,"revision":3,"locale":"pt-BR","scope":"person",
          "asks":true,"asks_text":"Before the first automatic approval","summary":"Signed sentence.",
          "exposed":["Sent"],"private":["Kept"],"acknowledged":${if (ack) 2 else 0},"covered":$ack,"changed":false}}"""

    private fun askJson(prior: String) =
        """{"mode":"$prior","target_mode":"ask","disclosure_version":0,"acknowledged":false}"""

    private inner class Fake(var mode: AutomaticApprovalMode) : AutomaticApprovalSource {
        var live = true
        var version = 1
        var policy = true
        var eligible = true
        var readable = true
        var acknowledged = true
        var failAfterSave = false
        var onSave: () -> Unit = {}
        var prepares = 0
        var attempts = 0
        var writes = 0

        override fun current() = live
        override fun prepare(mode: AutomaticApprovalMode): AutomaticApprovalProposal {
            prepares++
            check(live && eligible && readable)
            val view = if (mode == auto) {
                check(policy)
                automaticApprovalReview(autoJson(this.mode.wire, acknowledged), auto, "pt-PT")
            } else automaticApprovalReview(askJson(this.mode.wire), ask, "pt-PT")
            val captured = version
            return AutomaticApprovalProposal(view) { active ->
                attempts++
                check(active() && live && captured == version)
                onSave()
                this.mode = mode
                writes++
                if (failAfterSave) error("commit made before its answer returned")
            }
        }
    }

    @Test fun autoRequiresTheExactPersonalDisclosureAndSignedLanguage() {
        val view = automaticApprovalReview(autoJson(), auto, "pt-PT")
        assertTrue(view.canSave)
        assertEquals("pt-BR", view.disclosure?.locale)
        assertEquals(listOf("Sent"), view.disclosure?.exposed)
        assertEquals(listOf("Kept"), view.disclosure?.privateLines)
        assertFalse(automaticApprovalReview(autoJson(ack = false), auto, "pt").canSave)
        val valid = autoJson()
        listOf(
            valid.replace("approvals:auto", "support:urnetwork"),
            valid.replace("person", "network"),
            valid.replace("pt-BR", "de-DE"),
            valid.replace("pt-BR", "pt--BR"),
            valid.replace("\"version\":2", "\"version\":3"),
            valid.replace("\"covered\":true", "\"covered\":false"),
            valid.replace("\"acknowledged\":2", "\"acknowledged\":1"),
            valid.replace("\"asks\":true", "\"asks\":false"),
            valid.replace("\"target_mode\":\"auto\"", "\"target_mode\":\"ask\""),
            valid.replace("\"revision\":3", "\"revision\":-1"),
        ).forEach { malformed -> assertThrows(Exception::class.java) { automaticApprovalReview(malformed, auto, "pt") } }
        assertEquals("en", automaticApprovalReview(valid.replace("pt-BR", "en"), auto, "pt").disclosure?.locale)
    }

    @Test fun unsignedVersionsAndWireTypesAreCheckedWithoutInferringReadiness() {
        val valid = autoJson()
        val max = valid.replace(":2", ":4294967295")
        assertEquals(4294967295L, automaticApprovalReview(max, auto, "pt").disclosure?.version)
        val invalid = listOf("{}", "[]", "null",
            valid.replace("disclosure_version\":2", "disclosure_version\":0"),
            valid.replace(":2", ":4294967296"), valid.replace(":2", ":\"2\""),
            valid.replace("true", "\"true\""), valid.replace("revision\":3", "revision\":\"3\""),
            valid.replace("mode\":\"ask\"", "mode\":null"), valid.replace("mode\":\"ask\"", "mode\":\"enabled\""))
        invalid.forEach { assertThrows(Exception::class.java) { automaticApprovalReview(it, auto, "pt") } }
        val future = valid.dropLast(1) + ""","ready":true,"today":44}"""
        assertEquals(automaticApprovalReview(valid, auto, "pt"), automaticApprovalReview(future, auto, "pt"))
    }

    @Test fun askHasNoPolicyFieldsToInterpretAsAnAcknowledgment() {
        val valid = askJson("auto")
        val view = automaticApprovalReview(valid, ask, "fr")
        assertNull(view.disclosure)
        assertTrue(view.canSave)
        listOf(valid.replace(":0", ":2"), valid.replace("false", "true"), valid.dropLast(1) + ""","disclosure":null}""").forEach {
            assertThrows(Exception::class.java) { automaticApprovalReview(it, ask, "fr") }
        }
    }

    @Test fun askRemainsAnExplicitChangeWithoutAComputePolicy() = runTest {
        val source = Fake(auto).apply { policy = false }
        val editor = AutomaticApprovalEditor(this, StandardTestDispatcher(testScheduler))
        editor.attach(source)
        runCurrent()
        val overview = editor.page.value as AutomaticApprovalPage.Overview
        assertNull(overview.policy)
        editor.prepare(overview, ask)
        runCurrent()
        val shown = editor.page.value as AutomaticApprovalPage.Review
        assertEquals(0, source.attempts)
        editor.confirm(shown)
        editor.confirm(shown)
        runCurrent()
        assertEquals(1, source.attempts)
        assertEquals(ask, (editor.page.value as AutomaticApprovalPage.Overview).mode)
        editor.confirm(shown)
        runCurrent()
        assertEquals(1, source.attempts)
    }

    @Test fun unacknowledgedAutoShowsTheSignedTextAndCannotBeDispatched() = runTest {
        val source = Fake(ask).apply { acknowledged = false }
        val editor = AutomaticApprovalEditor(this, StandardTestDispatcher(testScheduler))
        editor.attach(source)
        runCurrent()
        editor.prepare(editor.page.value as AutomaticApprovalPage.Overview, auto)
        runCurrent()
        val shown = editor.page.value as AutomaticApprovalPage.Review
        assertEquals("Signed sentence.", shown.proposal.view.disclosure?.summary)
        editor.confirm(shown)
        runCurrent()
        assertEquals(0, source.attempts)
    }

    @Test fun aRefusedActorOrIneligibleDeviceCannotFallBackToAnotherMembersPassiveRead() = runTest {
        val source = Fake(ask).apply { eligible = false }
        val editor = AutomaticApprovalEditor(this, StandardTestDispatcher(testScheduler))
        editor.attach(source)
        runCurrent()
        assertTrue(editor.page.value is AutomaticApprovalPage.Unavailable)
        assertEquals(0, source.attempts)
    }

    @Test fun staleOrDismissedPresentationsNeverDispatchInAnotherObservation() = runTest {
        val source = Fake(ask)
        val editor = AutomaticApprovalEditor(this, StandardTestDispatcher(testScheduler))
        editor.attach(source)
        runCurrent()
        editor.prepare(editor.page.value as AutomaticApprovalPage.Overview, auto)
        runCurrent()
        val first = editor.page.value as AutomaticApprovalPage.Review
        editor.refresh()
        runCurrent()
        editor.confirm(first)
        editor.prepare(editor.page.value as AutomaticApprovalPage.Overview, auto)
        runCurrent()
        val second = editor.page.value as AutomaticApprovalPage.Review
        source.live = false
        assertTrue(editor.presented(second) is AutomaticApprovalPage.Unavailable)
        editor.confirm(second)
        editor.clear()
        assertEquals(AutomaticApprovalPage.Loading, editor.presented(second))
        val nextActor = Fake(ask)
        editor.attach(nextActor)
        runCurrent()
        assertTrue(editor.presented(second) === editor.page.value)
        assertTrue(editor.presented(second) is AutomaticApprovalPage.Overview)
        editor.confirm(second)
        runCurrent()
        assertEquals(0, source.attempts + nextActor.attempts)
    }

    @Test fun nativePredecessorRefusalRequiresANewReadAndANewConfirmation() = runTest {
        val source = Fake(ask)
        val editor = AutomaticApprovalEditor(this, StandardTestDispatcher(testScheduler))
        editor.attach(source)
        runCurrent()
        editor.prepare(editor.page.value as AutomaticApprovalPage.Overview, auto)
        runCurrent()
        val old = editor.page.value as AutomaticApprovalPage.Review
        source.version++
        editor.confirm(old)
        runCurrent()
        val current = editor.page.value as AutomaticApprovalPage.Overview
        assertEquals(ApprovalEditNotice.CheckResult, current.notice)
        assertEquals(ask, current.mode)
        editor.confirm(old)
        runCurrent()
        assertEquals(0, source.writes)
        editor.prepare(current, auto)
        runCurrent()
        editor.confirm(editor.page.value as AutomaticApprovalPage.Review)
        runCurrent()
        assertEquals(1, source.writes)
    }

    @Test fun uncertainSaveAndFailedReadbackStayClosedUntilAFreshRead() = runTest {
        val source = Fake(ask).apply { failAfterSave = true }
        val editor = AutomaticApprovalEditor(this, StandardTestDispatcher(testScheduler))
        editor.attach(source)
        runCurrent()
        val before = editor.page.value as AutomaticApprovalPage.Overview
        editor.prepare(before, auto)
        runCurrent()
        val shown = editor.page.value as AutomaticApprovalPage.Review
        source.onSave = { source.readable = false }
        editor.confirm(shown)
        runCurrent()
        assertEquals(ApprovalEditNotice.CheckResult, (editor.page.value as AutomaticApprovalPage.Unavailable).notice)
        editor.prepare(before, auto)
        editor.confirm(shown)
        source.readable = true
        editor.refresh()
        runCurrent()
        val actual = editor.page.value as AutomaticApprovalPage.Overview
        assertEquals(ApprovalEditNotice.CheckResult, actual.notice)
        assertEquals(auto, actual.mode)
        assertEquals(1, source.attempts)
    }

    @Test fun returnToSettingsWaitsForAnAlreadyDispatchedSaveBeforeReading() = runBlocking {
        val worker = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        try {
            withTimeout(8_000) {
                val source = Fake(ask)
                source.onSave = {
                    entered.countDown()
                    check(finish.await(5, TimeUnit.SECONDS))
                }
                val first = AutomaticApprovalEditor(this, worker)
                first.attach(source)
                val before = first.page.first { it is AutomaticApprovalPage.Overview } as AutomaticApprovalPage.Overview
                first.prepare(before, auto)
                first.confirm(first.page.first { it is AutomaticApprovalPage.Review } as AutomaticApprovalPage.Review)
                withContext(Dispatchers.IO) { check(entered.await(5, TimeUnit.SECONDS)) }
                first.clear()
                val reopened = AutomaticApprovalEditor(this, worker)
                val readsBefore = source.prepares
                reopened.attach(source)
                yield()
                withContext(worker) {
                    assertEquals(readsBefore, source.prepares)
                    assertEquals(AutomaticApprovalPage.Loading, reopened.page.value)
                }
                finish.countDown()
                val actual = reopened.page.first { it is AutomaticApprovalPage.Overview } as AutomaticApprovalPage.Overview
                assertEquals(auto, actual.mode)
                assertEquals(1, source.attempts)
            }
        } finally {
            finish.countDown()
            worker.close()
        }
    }
}
