package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarHarness
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

internal sealed interface BotSessionIntent {
    data object NewAgent : BotSessionIntent

    /** The exact row selected by the person in the original local session. */
    data class Existing(val pair: BotWorkPair) : BotSessionIntent
}

/** The rows read by the injectable reader carry no original-owner authority. */
internal class BotSessionCandidate(
    val pair: BotWorkPair,
    val name: String?,
    val model: String?,
    val contextTokens: Long?,
    val contextWindow: Long?,
)

/** The issuing gate compares a request by identity. */
internal class BotSelectionRequest internal constructor(internal val intent: BotSessionIntent)

/** Resolves explicit requests through one reader and publishes candidate rows. */
internal class BotSessionSelectionReader(
    private val scope: CoroutineScope,
    private val authorityCurrent: () -> Boolean,
    private val verifiedOnWorker: () -> Boolean,
    private val agents: suspend () -> String,
    private val io: CoroutineDispatcher,
    private val main: CoroutineDispatcher,
) : AutoCloseable {
    private val lock = Any()
    private val selectedFlow = MutableStateFlow<BotSessionCandidate?>(null)
    val selected = selectedFlow.asStateFlow()
    private val retiredFlow = MutableStateFlow(false)
    val retired = retiredFlow.asStateFlow()

    private var visible = false
    private var request: BotSelectionRequest? = null
    private var reader: Job? = null
    private val cancellation = watchBotWorkOwnerCancellation(scope, ::retire)

    fun setSelectionVisible(visible: Boolean) {
        val obsolete = synchronized(lock) {
            if (retiredFlow.value || this.visible == visible) return
            this.visible = visible
            if (visible) null else detachReader()
        }
        obsolete?.cancel()
    }

    /** Called at explicit selection dispatch. Its completion carries this same request. */
    fun beginSelection(intent: BotSessionIntent): BotSelectionRequest? {
        val valid = intent !is BotSessionIntent.Existing || intent.pair.valid()
        val next = if (valid) BotSelectionRequest(intent) else null
        val obsolete = synchronized(lock) {
            if (!canSelect()) return null
            val previous = detachReader()
            request = next
            selectedFlow.value = null
            previous
        }
        obsolete?.cancel()
        if (next == null) return null
        if (!currentAuthority()) {
            close()
            return null
        }
        // Hiding or replacing the selection can detach this dispatch during the authority check.
        return next.takeIf(::isPending)
    }

    /** The callback of this New command carries its returned agent ID and original request. */
    fun completeNewSelection(captured: BotSelectionRequest, returnedAgent: String): Job? {
        if (captured.intent != BotSessionIntent.NewAgent) return null
        return completeSelection(captured, returnedAgent, expectedPair = null)
    }

    fun completeExistingSelection(captured: BotSelectionRequest): Job? {
        val pair = (captured.intent as? BotSessionIntent.Existing)?.pair ?: return null
        return completeSelection(captured, pair.agent, expectedPair = pair)
    }

    private fun completeSelection(captured: BotSelectionRequest, agent: String, expectedPair: BotWorkPair?): Job? {
        val reading = scope.launch(main, start = CoroutineStart.LAZY) {
            val result = withContext(io) { read(captured, agent, expectedPair) }
            if (!isPending(captured)) return@launch
            if (!currentAuthority()) {
                close()
                return@launch
            }
            synchronized(lock) {
                if (!pending(captured)) return@synchronized
                detachReader()
                selectedFlow.value = result
            }
        }
        val admitted = synchronized(lock) {
            if (!pending(captured) || reader != null) false else {
                reader = reading
                true
            }
        }
        if (!admitted) {
            reading.cancel()
            return null
        }
        reading.start()
        return reading
    }

    /** A covering child may keep the same published row while the original owner remains current. */
    fun isCurrent(row: BotSessionCandidate): Boolean =
        stillSelected(row) && currentAuthority() && stillSelected(row)

    private fun stillSelected(row: BotSessionCandidate): Boolean = synchronized(lock) {
        !retiredFlow.value && selectedFlow.value === row
    }

    private suspend fun read(
        captured: BotSelectionRequest,
        agent: String,
        expectedPair: BotWorkPair?,
    ): BotSessionCandidate? {
        if (!canonicalAgentId(agent) || !isPending(captured) || !verifiedRead() || !isPending(captured)) return null
        return try {
            val raw = agents()
            if (!isPending(captured) || !verifiedRead()) null else selectedSessionFromAgents(agent, expectedPair, raw)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun currentAuthority(): Boolean = scope.isActive && runCatching(authorityCurrent).getOrDefault(false)
    private fun verifiedRead(): Boolean = currentAuthority() && runCatching(verifiedOnWorker).getOrDefault(false)

    private fun canSelect(): Boolean = scope.isActive && visible && !retiredFlow.value

    private fun pending(captured: BotSelectionRequest): Boolean = canSelect() && request === captured

    private fun isPending(captured: BotSelectionRequest): Boolean = synchronized(lock) { pending(captured) }

    private fun detachReader(): Job? {
        val previous = reader
        request = null
        reader = null
        return previous
    }

    private fun retire() {
        val obsolete = synchronized(lock) {
            if (retiredFlow.value) return
            retiredFlow.value = true
            selectedFlow.value = null
            detachReader()
        }
        obsolete?.cancel()
    }

    override fun close() {
        retire()
        cancellation.close()
    }
}

private fun canonicalAgentId(agent: String): Boolean = runCatching {
    val id = UUID.fromString(agent)
    id.toString() == agent && (id.mostSignificantBits != 0L || id.leastSignificantBits != 0L)
}.getOrDefault(false)

@Serializable
private data class LocalHarnessAgentRow(
    val agent: String,
    val run: String? = null,
    val name: String? = null,
    val model: String? = null,
    @SerialName("context_tokens") val contextTokens: Long? = null,
    @SerialName("context_window") val contextWindow: Long? = null,
)

private fun selectedSessionFromAgents(agent: String, expectedPair: BotWorkPair?, raw: String): BotSessionCandidate? {
    val rows = SidecarJson.decodeFromString<List<LocalHarnessAgentRow>>(raw)
    val row = rows.singleOrNull { it.agent.equals(agent, ignoreCase = true) } ?: return null
    val pair = BotWorkPair(row.agent, row.run ?: return null)
    if (!pair.valid() || (expectedPair != null && expectedPair != pair)) return null
    return BotSessionCandidate(
        pair, row.name, row.model,
        row.contextTokens?.takeIf { it >= 0 },
        row.contextWindow?.takeIf { it > 0 },
    )
}

/** The future original T1 acquisition will mint this with the handles and lifetime it owns. */
private class HeldLocalBotHarness private constructor(
    val sidecar: Sidecar,
    val harness: SidecarHarness,
    val host: SidecarHost,
    val access: SidecarSdkAccess,
    val scope: CoroutineScope,
    val current: () -> Boolean,
)

/** The original Harness and admitted reader are bound before a selected capability can exist. */
private class OriginalBotSessionOwner private constructor(
    val held: HeldLocalBotHarness,
    val requests: BotSessionSelectionReader,
) : AutoCloseable {
    val selection: Selection? get() = Selection.currentFrom(this)

    override fun close() = requests.close()

    class Selection private constructor(val owner: OriginalBotSessionOwner, val row: BotSessionCandidate) {
        val current: Boolean get() = owner.requests.isCurrent(row)

        companion object {
            fun currentFrom(owner: OriginalBotSessionOwner): Selection? {
                val row = owner.requests.selected.value?.takeIf(owner.requests::isCurrent) ?: return null
                return Selection(owner, row)
            }
        }
    }

    companion object {
        suspend fun bind(held: HeldLocalBotHarness): OriginalBotSessionOwner? = withContext(Dispatchers.IO) {
            val scope = held.scope
            val access = held.access
            val host = held.host
            fun original() = scope.isActive && runCatching(held.current).getOrDefault(false) &&
                access.sidecar.value === held.sidecar && sidecarSurfaceRuns(host.state.value)

            if (!original()) return@withContext null
            val account = access.teamSignIn(held.sidecar) ?: return@withContext null
            val enrollment = access.memberEnrollment(held.sidecar) ?: return@withContext null
            val api = account.api() ?: return@withContext null

            fun current() = original() && account.current && enrollment.current && original()
            fun verifiedOnWorker() = current() && enrollment.verifiedForRead() && current()

            if (!verifiedOnWorker()) return@withContext null
            val reader = BotSessionSelectionReader(
                scope, ::current, ::verifiedOnWorker, { held.harness.agents() },
                io = Dispatchers.IO, main = Dispatchers.Main.immediate,
            )
            val notice = runCatching { api.addAccountSignInRequiredListener { reader.close() } }.getOrNull()
            if (notice == null) {
                reader.close()
                return@withContext null
            }
            scope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                try {
                    combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges, reader.retired) {
                            _, _, _, _, _ -> Unit
                    }.first { reader.retired.value || !verifiedOnWorker() }
                } finally {
                    reader.close()
                    runCatching { notice.close() }
                }
            }
            if (reader.retired.value || !verifiedOnWorker()) {
                reader.close()
                return@withContext null
            }
            OriginalBotSessionOwner(held, reader)
        }
    }
}
