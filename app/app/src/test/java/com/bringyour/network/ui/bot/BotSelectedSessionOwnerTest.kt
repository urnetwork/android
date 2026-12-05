package com.bringyour.network.ui.bot

import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BotSelectedSessionOwnerTest {
    private val agent = "12345678-1234-1234-1234-123456789abc"
    private val run = "12345678-1234-1234-1234-123456789abd"
    private val otherAgent = "12345678-1234-1234-1234-123456789abe"
    private val otherRun = "12345678-1234-1234-1234-123456789abf"
    private val exact = BotWorkPair(agent, run)
    private val selectNew = BotSessionChoice.NewAgent(agent)
    private val first = """{"agent":"$otherAgent","run":"$otherRun","name":"Other session","running":true}"""
    private val idle = """{"agent":"$agent","run":"$run","name":"Selected session","model":"Fixture model",
                           "running":false,"context_tokens":0,"context_window":128000}"""

    @Test
    fun invisibleOrRetiredOwnerDoesNotReadAgents() = Fixture("[$idle]").use { f ->
        assertNull(f.gate.beginSelection())
        assertNull(f.gate.completeSelection(BotSelectionRequest(), selectNew))
        f.gate.close()
        f.gate.setSelectionVisible(true)
        assertNull(f.gate.beginSelection())
        f.drain()
        assertEquals(0, f.reads)
        assertNull(f.gate.selected.value)
    }

    @Test
    fun explicitNewAgentResolvesTheUniqueIdleNonfirstRow() = Fixture("[$first,$idle]").use { f ->
        val selection = checkNotNull(f.select(selectNew))
        assertEquals(exact, selection.pair)
        assertEquals("Selected session", selection.name)
        assertEquals("Fixture model", selection.model)
        assertEquals(0L, selection.contextTokens)
        assertEquals(128000L, selection.contextWindow)
        assertTrue(f.gate.holds(selection))
        assertEquals(1, f.reads)
    }

    @Test
    fun existingChoiceRequiresTheSameRunAndPreservesMissingContext() {
        val noContext = """[{"agent":"$agent","run":"$run","name":"Held session","unknown":1}]"""
        Fixture(noContext).use { f ->
            assertNull(f.select(BotSessionChoice.Existing(BotWorkPair(agent, otherRun))))
            val selected = checkNotNull(f.select(BotSessionChoice.Existing(exact)))
            assertEquals(exact, selected.pair)
            assertNull(selected.model)
            assertNull(selected.contextTokens)
            assertNull(selected.contextWindow)
        }
    }

    @Test
    fun malformedMissingAndAmbiguousRowsDoNotSelectAnything() {
        val badDuplicate = """{"agent":"$agent","run":"not an id"}"""
        val otherRunForSameAgent = """{"agent":"$agent","run":"$otherRun"}"""
        val missingRun = """{"agent":"$agent","name":"Partial"}"""
        val upperAgent = idle.replace(agent, agent.uppercase())
        for (wire in listOf("[]", "[$first]", "[$idle,$idle]", "[$idle,$badDuplicate]",
            "[$idle,$otherRunForSameAgent]", "[$idle,$upperAgent]", "[$upperAgent]", "[$missingRun]", """{"agent":"$agent"}""",
            """[{"agent":"$agent","run":"00000000-0000-0000-0000-000000000000"}]""",
            """[{"agent":"$agent","run":"${run.uppercase()}"}]""",
        )) {
            Fixture(wire).use { assertNull(it.select(selectNew)) }
        }
    }

    @Test
    fun invalidExplicitIdentityCannotBeReusedAsAnotherCompletion() = Fixture("[$first,$idle]").use { f ->
        f.gate.setSelectionVisible(true)
        val request = checkNotNull(f.gate.beginSelection())
        checkNotNull(f.gate.completeSelection(request, BotSessionChoice.NewAgent(agent.uppercase())))
        assertNull(f.gate.completeSelection(request, selectNew))
        f.drain()
        assertEquals(0, f.reads)
        assertNull(f.gate.selected.value)
        assertNull(f.gate.completeSelection(request, selectNew))
        assertEquals(exact, checkNotNull(f.select(selectNew)).pair)
    }

    @Test
    fun reselectingTheSameIdsRejectsTheEarlierPendingPublication() = Fixture("[$idle]").use { f ->
        f.gate.setSelectionVisible(true)
        val earlier = checkNotNull(f.gate.beginSelection())
        val oldRead = checkNotNull(f.gate.completeSelection(earlier, selectNew))
        f.main.runNext()
        f.worker.runNext()
        assertTrue(f.main.hasPending)
        assertNull(f.gate.selected.value)

        f.response = { "[${idle.replace("Selected session", "Later selection")}]" }
        val later = checkNotNull(f.gate.beginSelection())
        assertNotSame(earlier, later)
        assertNull(f.gate.completeSelection(earlier, selectNew))
        checkNotNull(f.gate.completeSelection(later, selectNew))
        f.drain()
        assertTrue(oldRead.isCancelled)
        assertEquals("Later selection", f.gate.selected.value?.name)
        assertEquals(2, f.reads)
    }

    @Test
    fun originalOwnerReplyCannotCrossToReplacementWithTheSameSelectionIds() {
        Fixture("[$idle]").use { old ->
            Fixture("[${idle.replace("Selected session", "Replacement owner")}]").use { replacement ->
                old.gate.setSelectionVisible(true)
                lateinit var reply: Continuation<String>
                old.response = { withContext(NonCancellable) { suspendCoroutine { reply = it } } }
                val oldRequest = checkNotNull(old.gate.beginSelection())
                val oldRead = checkNotNull(old.gate.completeSelection(oldRequest, selectNew))
                old.main.runNext()
                old.worker.runNext()
                old.gate.close()

                replacement.gate.setSelectionVisible(true)
                assertNull(replacement.gate.completeSelection(oldRequest, selectNew))
                val now = checkNotNull(replacement.select(selectNew))
                reply.resume("[$idle]")
                old.drain()

                assertTrue(oldRead.isCancelled)
                assertNull(old.gate.selected.value)
                assertEquals("Replacement owner", now.name)
                assertEquals(exact, now.pair)
                assertTrue(replacement.gate.holds(now))
                assertFalse(old.gate.holds(now))
                assertEquals(1, replacement.reads)
            }
        }
    }

    @Test
    fun aCoveringChildKeepsPublishedSelectionAndFencesAReadAcrossBack() = Fixture("[$idle]").use { f ->
        val committed = checkNotNull(f.select(selectNew))
        f.gate.setSelectionVisible(false)
        assertSame(committed, f.gate.selected.value)
        assertTrue(f.gate.holds(committed))
        assertNull(f.gate.beginSelection())
        f.gate.setSelectionVisible(true)
        assertSame(committed, f.gate.selected.value)

        val next = checkNotNull(f.gate.beginSelection())
        val hiddenRead = checkNotNull(f.gate.completeSelection(next, selectNew))
        f.main.runNext()
        f.worker.runNext()
        f.gate.setSelectionVisible(false)
        f.gate.setSelectionVisible(true)
        f.drain()
        assertTrue(hiddenRead.isCancelled)
        assertNull(f.gate.selected.value)
        assertNull(f.gate.completeSelection(next, selectNew))
        val resumed = checkNotNull(f.select(selectNew))
        assertEquals(exact, resumed.pair)
        assertNotSame(committed, resumed)
    }

    @Test
    fun lossOfVerifiedMemberAfterTheReadPreventsMainPublication() = Fixture("[$idle]").use { f ->
        f.gate.setSelectionVisible(true)
        val request = checkNotNull(f.gate.beginSelection())
        checkNotNull(f.gate.completeSelection(request, selectNew))
        f.main.runNext()
        f.worker.runNext()
        assertEquals(1, f.reads)
        assertTrue(f.main.hasPending)
        assertNull(f.gate.selected.value)

        f.credentialVerified = false
        f.drain()
        assertNull(f.gate.selected.value)
        f.credentialVerified = true
        assertEquals(exact, checkNotNull(f.select(selectNew)).pair)
    }

    @Test
    fun unavailableOriginalCredentialRefusesBeforeTheNativeRead() = Fixture("[$idle]").use { f ->
        f.credentialVerified = false
        assertNull(f.select(selectNew))
        assertEquals(0, f.reads)
    }

    @Test
    fun noticeOrScopeCancellationClearsSelectionWithoutAnotherNativeReply() {
        listOf<(Fixture) -> Unit>({ it.gate.close() }, { it.scope.cancel() }).forEach { withdraw ->
            Fixture("[$idle]").use { f ->
                val old = checkNotNull(f.select(selectNew))
                withdraw(f)
                f.drain()
                assertNull(f.gate.selected.value)
                assertFalse(f.gate.holds(old))
                assertTrue(f.gate.retired.value)
            }
        }
    }

    @Test
    fun losingTheOriginalHostAfterTheWorkerRetiresTheOwner() = Fixture("[$idle]").use { f ->
        f.gate.setSelectionVisible(true)
        val captured = checkNotNull(f.gate.beginSelection())
        checkNotNull(f.gate.completeSelection(captured, selectNew))
        f.main.runNext()
        f.worker.runNext()
        f.originalCurrent = false
        f.drain()
        assertTrue(f.gate.retired.value)
        assertNull(f.gate.selected.value)
        assertNull(f.gate.beginSelection())
    }

    @Test
    fun failedReadClearsSelectionAndALaterExplicitReadCanResolve() = Fixture("[$idle]").use { f ->
        val initial = checkNotNull(f.select(selectNew))
        f.response = { error("Unavailable fixture read") }
        assertNull(f.select(selectNew))
        assertFalse(f.gate.holds(initial))
        f.response = { "[$idle]" }
        assertEquals(exact, checkNotNull(f.select(selectNew)).pair)
    }

    private class Fixture(initialWire: String) : AutoCloseable {
        val main = QueuedDispatcher()
        val worker = QueuedDispatcher()
        val scope = CoroutineScope(SupervisorJob() + main)
        var originalCurrent = true
        var credentialVerified = true
        var reads = 0
        var response: suspend () -> String = { initialWire }
        val gate = BotSessionSelectionGate(
            scope = scope,
            authorityCurrent = { originalCurrent },
            verifiedForRead = { credentialVerified },
            agents = {
                reads += 1
                response()
            },
            io = worker,
            main = main,
        )

        fun select(choice: BotSessionChoice): BotSelectedSession? {
            gate.setSelectionVisible(true)
            val dispatch = checkNotNull(gate.beginSelection())
            checkNotNull(gate.completeSelection(dispatch, choice))
            drain()
            return gate.selected.value
        }

        fun drain() {
            while (main.hasPending || worker.hasPending) {
                if (main.hasPending) main.runNext()
                if (worker.hasPending) worker.runNext()
            }
        }

        override fun close() {
            gate.close()
            scope.cancel()
            drain()
        }
    }

    private class QueuedDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        val hasPending: Boolean get() = tasks.isNotEmpty()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.addLast(block)
        }

        fun runNext() {
            tasks.removeFirst().run()
        }
    }
}
