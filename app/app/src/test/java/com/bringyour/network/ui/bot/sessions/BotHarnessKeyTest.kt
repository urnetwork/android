package com.bringyour.network.ui.bot.sessions

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** T2 never files a key from an observation, from an old review, or through another sign-in. */
class BotHarnessKeyTest {
    private class Source : BotHarnessKeySource {
        override var current = true
        override val network = "8bc40c33-90d7-41ab-af45-ef6cc43d064b"
        override var device = "8bc40c33-90d7-41ab-af45-ef6cc43d064c"
        val reference = "8bc40c33-90d7-41ab-af45-ef6cc43d064d"
        val fingerprint = "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(ByteArray(32))
        var raw = """{"reference":"$reference","network":"$network","device":"$device","purpose":"ssh","fingerprint":"$fingerprint"}"""
        var reads = 0
        val decisions = mutableListOf<Pair<String, Boolean>>()
        var allowed = true

        override fun preview(): String {
            reads++
            return raw
        }

        override fun register(reference: String, confirmed: Boolean) {
            decisions.add(reference to confirmed)
            check(allowed && confirmed)
        }
    }

    private class TestOwner {
        var active: Source? = Source()
        val calls = ArrayDeque<() -> Unit>()
        val owner = BotHarnessKeyModel({ active }, { calls.addLast(it) }, { calls.addLast(it) })

        fun drain() {
            while (calls.isNotEmpty()) calls.removeFirst()()
        }

        fun read(): BotHarnessKeyDetails {
            owner.preview()
            drain()
            assertEquals(BotHarnessKeyModel.Stage.REVIEW, owner.stage)
            return checkNotNull(owner.details)
        }
    }

    @Test
    fun onePreviewAndOneConfirmationOnTheSameForegroundControl() {
        val flow = TestOwner()
        val source = checkNotNull(flow.active)
        assertEquals(0, source.reads)
        val shown = flow.read()
        assertEquals(source.network, shown.network)
        assertEquals(source.device, shown.device)
        assertEquals(source.fingerprint, shown.fingerprint)
        assertEquals(emptyList<Pair<String, Boolean>>(), source.decisions)
        flow.owner.decide(shown, true)
        flow.owner.decide(shown, true)
        flow.drain()
        assertEquals(listOf(source.reference to true), source.decisions)
        assertEquals(1, source.reads)
        assertNull(flow.owner.details)
        assertEquals(BotHarnessKeyModel.Stage.REGISTERED, flow.owner.stage)
    }

    @Test
    fun denialInvalidatesOnlyTheDisplayedReviewAndCannotApproveAFreshOne() {
        val flow = TestOwner()
        val source = checkNotNull(flow.active)
        val dismissed = flow.read()
        flow.owner.decide(dismissed, false)
        flow.drain()
        val next = flow.read()
        flow.owner.decide(dismissed, true)
        flow.drain()
        assertEquals(next, flow.owner.details)
        assertEquals(listOf(source.reference to false), source.decisions)
        source.allowed = false
        flow.owner.decide(next, true)
        flow.drain()
        assertEquals(BotHarnessKeyModel.Stage.FAILED, flow.owner.stage)
        assertNull(flow.owner.details)
        flow.owner.decide(next, true)
        flow.drain()
        assertEquals(2, source.decisions.size)
    }

    @Test
    fun noSignInOrLossOfTheBindingDuringTheReadOrConfirmationRefuses() {
        val signedOut = TestOwner()
        signedOut.active = null
        signedOut.owner.preview()
        signedOut.drain()
        assertEquals(BotHarnessKeyModel.Stage.FAILED, signedOut.owner.stage)
        for (phase in 0..4) {
            val flow = TestOwner()
            val source = checkNotNull(flow.active)
            flow.owner.preview()
            if (phase > 0) flow.calls.removeFirst()()
            if (phase > 1) {
                flow.drain()
                val shown = checkNotNull(flow.owner.details)
                if (phase == 2) source.current = false
                flow.owner.decide(shown, true)
            }
            if (phase == 4) source.device = source.network else source.current = false
            flow.active = Source()
            flow.drain()
            assertNull(flow.owner.details)
            assertEquals(0, source.decisions.size)
            assertEquals(0, flow.active!!.reads)
        }
    }

    @Test
    fun pauseClearsReviewAndFencesInFlightReadAndWriteResults() {
        for (filing in listOf(false, true)) {
            val flow = TestOwner()
            val source = checkNotNull(flow.active)
            if (filing) {
                val shown = flow.read()
                flow.owner.decide(shown, true)
            } else {
                flow.owner.preview()
                flow.calls.removeFirst()()
            }
            flow.owner.clear()
            flow.drain()
            assertNull(flow.owner.details)
            assertEquals(BotHarnessKeyModel.Stage.IDLE, flow.owner.stage)
            assertEquals(0, source.decisions.count { it.second })
        }
    }

    @Test
    fun rejectForgedOrUnrelatedReviewFields() {
        val flow = TestOwner()
        val source = checkNotNull(flow.active)
        val good = source.raw
        for (invalid in listOf(
            good.replace(source.device, source.network),
            good.replace(source.network, source.device),
            good.replace(source.reference, "00000000-0000-0000-0000-000000000000"),
            good.replace("ssh", "sshsig"),
            good.replace(source.fingerprint, source.fingerprint + "="),
            good.replace(source.fingerprint, "SHA256:AA"),
            good.replaceFirst("{", """{"key":"raw","""),
            good.replaceFirst("{", """{"purpose":"sshsig","""),
            "",
        )) {
            source.raw = invalid
            flow.owner.preview()
            flow.drain()
            assertEquals(BotHarnessKeyModel.Stage.FAILED, flow.owner.stage)
            assertNull(flow.owner.details)
        }
        source.raw = good
        assertNotNull(flow.read())
        assertEquals(0, source.decisions.size)
    }
}
