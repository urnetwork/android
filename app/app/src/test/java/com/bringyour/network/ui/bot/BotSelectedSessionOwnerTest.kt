package com.bringyour.network.ui.bot

import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
    private val first = """{"agent":"$otherAgent","run":"$otherRun","name":"Other session","running":true}"""
    private val idle = """{"agent":"$agent","run":"$run","name":"Selected session","model":"Fixture model",
                           "running":false,"context_tokens":0,"context_window":128000}"""

    @Test
    fun invisibleOrRetiredOwnerDoesNotReadAgents() = Fixture("[$idle]").use { f ->
        assertNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        assertNull(f.gate.completeNewSelection(BotSelectionRequest(BotSessionIntent.NewAgent), agent))
        f.gate.close()
        f.gate.setSelectionVisible(true)
        assertNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        f.drain()
        assertEquals(0, f.reads)
        assertNull(f.gate.selected.value)
    }

    @Test
    fun explicitNewAgentResolvesTheUniqueIdleNonfirstRow() = Fixture("[$first,$idle]").use { f ->
        val selection = checkNotNull(f.selectNew(agent))
        assertEquals(exact, selection.pair)
        assertEquals("Selected session", selection.name)
        assertEquals("Fixture model", selection.model)
        assertEquals(0L, selection.contextTokens)
        assertEquals(128000L, selection.contextWindow)
        assertTrue(f.gate.isCurrent(selection))
        assertEquals(1, f.reads)
    }

    @Test
    fun existingChoiceRequiresTheSameRunAndPreservesMissingContext() {
        val noContext = """[{"agent":"$agent","run":"$run","name":"Held session","unknown":1}]"""
        Fixture(noContext).use { f ->
            assertNull(f.selectExisting(BotWorkPair(agent, otherRun)))
            val selected = checkNotNull(f.selectExisting(exact))
            assertEquals(exact, selected.pair)
            assertNull(selected.model)
            assertNull(selected.contextTokens)
            assertNull(selected.contextWindow)
        }
    }

    @Test
    fun theIssuedOperationAndExistingPairCannotBeChangedAtCompletion() = Fixture("[$first,$idle]").use { f ->
        f.gate.setSelectionVisible(true)
        val existing = checkNotNull(f.gate.beginSelection(BotSessionIntent.Existing(exact)))
        assertNull(f.gate.completeNewSelection(existing, otherAgent))
        checkNotNull(f.gate.completeExistingSelection(existing))
        f.drain()
        assertEquals(exact, f.gate.selected.value?.pair)
        assertEquals(1, f.reads)

        val newAgent = checkNotNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        assertNull(f.gate.completeExistingSelection(newAgent))
        checkNotNull(f.gate.completeNewSelection(newAgent, otherAgent))
        f.drain()
        assertEquals(BotWorkPair(otherAgent, otherRun), f.gate.selected.value?.pair)
        assertEquals(2, f.reads)
    }

    @Test
    fun anInvalidExistingChoiceClearsThePreviousSelectionAndDiscardsAHeldReply() = Fixture("[$idle]").use { f ->
        val invalid = BotSessionIntent.Existing(BotWorkPair(agent, "invalid run"))
        val published = checkNotNull(f.selectNew(agent))
        assertNull(f.gate.beginSelection(invalid))
        assertNull(f.gate.selected.value)
        assertFalse(f.gate.isCurrent(published))
        assertEquals(1, f.reads)

        val earlier = checkNotNull(f.gate.beginSelection(BotSessionIntent.Existing(exact)))
        val heldReply = checkNotNull(f.gate.completeExistingSelection(earlier))
        f.main.runNext()
        f.worker.runNext()
        assertTrue(f.main.hasPending)
        assertEquals(2, f.reads)

        assertNull(f.gate.beginSelection(invalid))
        f.drain()
        assertTrue(heldReply.isCancelled)
        assertNull(f.gate.selected.value)
        assertNull(f.gate.completeExistingSelection(earlier))
        assertEquals(2, f.reads)
        assertEquals(exact, f.selectExisting(exact)?.pair)
        assertEquals(3, f.reads)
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
            Fixture(wire).use { assertNull(it.selectNew(agent)) }
        }
    }

    @Test
    fun invalidExplicitIdentityCannotBeReusedAsAnotherCompletion() = Fixture("[$first,$idle]").use { f ->
        f.gate.setSelectionVisible(true)
        val request = checkNotNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        checkNotNull(f.gate.completeNewSelection(request, agent.uppercase()))
        assertNull(f.gate.completeNewSelection(request, agent))
        f.drain()
        assertEquals(0, f.reads)
        assertNull(f.gate.selected.value)
        assertNull(f.gate.completeNewSelection(request, agent))
        assertEquals(exact, checkNotNull(f.selectNew(agent)).pair)
    }

    @Test
    fun reselectingTheSameIdsRejectsTheEarlierPendingPublication() = Fixture("[$idle]").use { f ->
        f.gate.setSelectionVisible(true)
        val earlier = checkNotNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        val oldRead = checkNotNull(f.gate.completeNewSelection(earlier, agent))
        f.main.runNext()
        f.worker.runNext()
        assertTrue(f.main.hasPending)
        assertNull(f.gate.selected.value)

        f.response = { "[${idle.replace("Selected session", "Later selection")}]" }
        val later = checkNotNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        assertNotSame(earlier, later)
        assertNull(f.gate.completeNewSelection(earlier, agent))
        checkNotNull(f.gate.completeNewSelection(later, agent))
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
                val oldRequest = checkNotNull(old.gate.beginSelection(BotSessionIntent.NewAgent))
                val oldRead = checkNotNull(old.gate.completeNewSelection(oldRequest, agent))
                old.main.runNext()
                old.worker.runNext()
                old.gate.close()

                replacement.gate.setSelectionVisible(true)
                assertNull(replacement.gate.completeNewSelection(oldRequest, agent))
                val now = checkNotNull(replacement.selectNew(agent))
                reply.resume("[$idle]")
                old.drain()

                assertTrue(oldRead.isCancelled)
                assertNull(old.gate.selected.value)
                assertEquals("Replacement owner", now.name)
                assertEquals(exact, now.pair)
                assertTrue(replacement.gate.isCurrent(now))
                assertFalse(old.gate.isCurrent(now))
                assertEquals(1, replacement.reads)
            }
        }
    }

    @Test
    fun aCoveringChildKeepsPublishedSelectionAndFencesAReadAcrossBack() = Fixture("[$idle]").use { f ->
        val committed = checkNotNull(f.selectNew(agent))
        f.gate.setSelectionVisible(false)
        assertSame(committed, f.gate.selected.value)
        assertTrue(f.gate.isCurrent(committed))
        assertNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        f.gate.setSelectionVisible(true)
        assertSame(committed, f.gate.selected.value)

        val next = checkNotNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        val hiddenRead = checkNotNull(f.gate.completeNewSelection(next, agent))
        f.main.runNext()
        f.worker.runNext()
        f.gate.setSelectionVisible(false)
        f.gate.setSelectionVisible(true)
        f.drain()
        assertTrue(hiddenRead.isCancelled)
        assertNull(f.gate.selected.value)
        assertNull(f.gate.completeNewSelection(next, agent))
        val resumed = checkNotNull(f.selectNew(agent))
        assertEquals(exact, resumed.pair)
        assertNotSame(committed, resumed)
    }

    @Test
    fun dispatchCannotCarryItsAuthorityCheckThroughCoverAndBack() = Fixture("[$idle]").use { f ->
        f.gate.setSelectionVisible(true)
        f.checkAuthority = {
            f.checkAuthority = null
            f.gate.setSelectionVisible(false)
            f.gate.setSelectionVisible(true)
        }
        assertNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        assertEquals(0, f.reads)
        assertNull(f.gate.selected.value)
        assertEquals(exact, f.selectNew(agent)?.pair)
    }

    @Test
    fun aSameHandleSignInGenerationOrNoticeChangeBeforeMainPreventsPublication() {
        listOf<(Fixture) -> Unit>(
            { it.originalSignIn = false },
            { it.originalGeneration = false },
            { it.accountNotice = true },
        ).forEach { withdraw ->
            Fixture("[$idle]").use { f ->
                f.gate.setSelectionVisible(true)
                val request = checkNotNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
                checkNotNull(f.gate.completeNewSelection(request, agent))
                f.main.runNext()
                f.worker.runNext()
                assertEquals(1, f.reads)
                assertTrue(f.main.hasPending)
                assertNull(f.gate.selected.value)

                withdraw(f)
                f.drain()
                assertTrue(f.gate.retired.value)
                assertNull(f.gate.selected.value)
                assertEquals(2, f.workerVerifications)
                assertEquals(0, f.otherVerifications)
            }
        }
    }

    @Test
    fun credentialIsCheckedOnWorkerBeforeAndAfterReadWithoutBlockingPublicationOrHolds() = Fixture("[$idle]").use { f ->
        val row = checkNotNull(f.selectNew(agent))
        f.gate.setSelectionVisible(false)
        assertTrue(f.gate.isCurrent(row))
        assertEquals(2, f.workerVerifications)
        assertEquals(0, f.otherVerifications)

        f.response = {
            f.credentialVerified = false
            "[$idle]"
        }
        assertNull(f.selectNew(agent))
        assertEquals(2, f.reads)
        assertEquals(4, f.workerVerifications)
        assertEquals(0, f.otherVerifications)
    }

    @Test
    fun unavailableOriginalCredentialRefusesBeforeTheNativeRead() = Fixture("[$idle]").use { f ->
        f.credentialVerified = false
        assertNull(f.selectNew(agent))
        assertEquals(0, f.reads)
    }

    @Test
    fun noticeOrScopeCancellationClearsSelectionWithoutAnotherNativeReply() {
        listOf<(Fixture) -> Unit>({ it.gate.close() }, { it.scope.cancel() }).forEach { withdraw ->
            Fixture("[$idle]").use { f ->
                val old = checkNotNull(f.selectNew(agent))
                withdraw(f)
                f.drain()
                assertNull(f.gate.selected.value)
                assertFalse(f.gate.isCurrent(old))
                assertTrue(f.gate.retired.value)
            }
        }
    }

    @Test
    fun losingTheOriginalHostAfterTheWorkerRetiresTheOwner() = Fixture("[$idle]").use { f ->
        f.gate.setSelectionVisible(true)
        val captured = checkNotNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
        checkNotNull(f.gate.completeNewSelection(captured, agent))
        f.main.runNext()
        f.worker.runNext()
        f.originalCurrent = false
        f.drain()
        assertTrue(f.gate.retired.value)
        assertNull(f.gate.selected.value)
        assertNull(f.gate.beginSelection(BotSessionIntent.NewAgent))
    }

    @Test
    fun failedReadClearsSelectionAndALaterExplicitReadCanResolve() = Fixture("[$idle]").use { f ->
        val initial = checkNotNull(f.selectNew(agent))
        f.response = { error("Unavailable fixture read") }
        assertNull(f.selectNew(agent))
        assertFalse(f.gate.isCurrent(initial))
        f.response = { "[$idle]" }
        assertEquals(exact, checkNotNull(f.selectNew(agent)).pair)
    }

    private class Fixture(initialWire: String) : AutoCloseable {
        val main = QueuedDispatcher()
        val worker = QueuedDispatcher()
        val scope = CoroutineScope(SupervisorJob() + main)
        var originalCurrent = true
        var originalSignIn = true
        var originalGeneration = true
        var accountNotice = false
        var checkAuthority: (() -> Unit)? = null
        var credentialVerified = true
        var workerVerifications = 0
        var otherVerifications = 0
        var reads = 0
        var response: suspend () -> String = { initialWire }
        val gate = BotSessionSelectionReader(
            scope = scope,
            authorityCurrent = {
                checkAuthority?.invoke()
                originalCurrent && originalSignIn && originalGeneration && !accountNotice
            },
            verifiedOnWorker = {
                if (worker.running) workerVerifications += 1 else otherVerifications += 1
                credentialVerified
            },
            agents = {
                reads += 1
                response()
            },
            io = worker,
            main = main,
        )

        fun selectNew(agent: String): BotSessionCandidate? =
            select(BotSessionIntent.NewAgent) { gate.completeNewSelection(it, agent) }

        fun selectExisting(pair: BotWorkPair): BotSessionCandidate? =
            select(BotSessionIntent.Existing(pair), gate::completeExistingSelection)

        private fun select(intent: BotSessionIntent, complete: (BotSelectionRequest) -> Job?): BotSessionCandidate? {
            gate.setSelectionVisible(true)
            val dispatch = checkNotNull(gate.beginSelection(intent))
            checkNotNull(complete(dispatch))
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
        var running = false
            private set

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.addLast(block)
        }

        fun runNext() {
            running = true
            try {
                tasks.removeFirst().run()
            } finally {
                running = false
            }
        }
    }
}
