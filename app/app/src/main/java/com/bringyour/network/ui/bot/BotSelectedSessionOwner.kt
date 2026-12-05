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

internal sealed interface BotSessionChoice {
    val agent: String

    /** The id returned by the original T1 New action. */
    data class NewAgent(override val agent: String) : BotSessionChoice

    /** The exact row selected by the person in the original local session. */
    data class Existing(val pair: BotWorkPair) : BotSessionChoice {
        override val agent: String get() = pair.agent
    }
}

internal class BotSelectedSession internal constructor(
    val pair: BotWorkPair,
    val name: String?,
    val model: String?,
    val contextTokens: Long?,
    val contextWindow: Long?,
)

/** The issuing gate compares a request by identity. */
internal class BotSelectionRequest internal constructor()

/** Owns one original session lifetime. Its read and authority callbacks stay fixed for that lifetime. */
internal class BotSessionSelectionGate(
    private val scope: CoroutineScope,
    private val authorityCurrent: () -> Boolean,
    private val verifiedForRead: () -> Boolean,
    private val agents: suspend () -> String,
    private val io: CoroutineDispatcher,
    private val main: CoroutineDispatcher,
) : AutoCloseable {
    private val lock = Any()
    private val selectedFlow = MutableStateFlow<BotSelectedSession?>(null)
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
    fun beginSelection(): BotSelectionRequest? {
        if (!synchronized(lock) { canSelect() }) return null
        if (!currentAuthority()) {
            close()
            return null
        }
        val next = BotSelectionRequest()
        val obsolete = synchronized(lock) {
            if (!canSelect()) return null
            val previous = detachReader()
            request = next
            selectedFlow.value = null
            previous
        }
        obsolete?.cancel()
        return next
    }

    /** Resolves the original action result using this gate's held reader. */
    fun completeSelection(captured: BotSelectionRequest, choice: BotSessionChoice): Job? {
        val reading = scope.launch(main, start = CoroutineStart.LAZY) {
            val result = withContext(io) { read(captured, choice) }
            if (!isPending(captured)) return@launch
            val confirmed = result?.takeIf { verifiedRead() }
            if (!currentAuthority()) {
                close()
                return@launch
            }
            synchronized(lock) {
                if (!pending(captured)) return@synchronized
                detachReader()
                selectedFlow.value = confirmed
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

    /** A covering child may still hold this selection under the same verified owner. */
    fun holds(session: BotSelectedSession): Boolean =
        stillSelected(session) && verifiedRead() && stillSelected(session)

    private fun stillSelected(session: BotSelectedSession): Boolean = synchronized(lock) {
        !retiredFlow.value && selectedFlow.value === session
    }

    private suspend fun read(captured: BotSelectionRequest, choice: BotSessionChoice): BotSelectedSession? {
        if (!choice.valid() || !isPending(captured) || !verifiedRead() || !isPending(captured)) return null
        return try {
            val raw = agents()
            if (!isPending(captured) || !verifiedRead()) null else selectedSessionFromAgents(choice, raw)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun currentAuthority(): Boolean = scope.isActive && runCatching(authorityCurrent).getOrDefault(false)
    private fun verifiedRead(): Boolean = currentAuthority() && runCatching(verifiedForRead).getOrDefault(false)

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

private fun BotSessionChoice.valid(): Boolean = when (this) {
    is BotSessionChoice.Existing -> pair.valid()
    is BotSessionChoice.NewAgent -> runCatching {
        val id = UUID.fromString(agent)
        id.toString() == agent && (id.mostSignificantBits != 0L || id.leastSignificantBits != 0L)
    }.getOrDefault(false)
}

@Serializable
private data class LocalHarnessAgentRow(
    val agent: String,
    val run: String? = null,
    val name: String? = null,
    val model: String? = null,
    @SerialName("context_tokens") val contextTokens: Long? = null,
    @SerialName("context_window") val contextWindow: Long? = null,
)

private fun selectedSessionFromAgents(choice: BotSessionChoice, raw: String): BotSelectedSession? {
    val rows = SidecarJson.decodeFromString<List<LocalHarnessAgentRow>>(raw)
    val row = rows.singleOrNull { it.agent.equals(choice.agent, ignoreCase = true) } ?: return null
    val pair = BotWorkPair(row.agent, row.run ?: return null)
    if (!pair.valid() || (choice is BotSessionChoice.Existing && choice.pair != pair)) return null
    return BotSelectedSession(
        pair, row.name, row.model,
        row.contextTokens?.takeIf { it >= 0 },
        row.contextWindow?.takeIf { it > 0 },
    )
}

/** The future original T1 acquisition issues this holder together in its own lifetime. */
private class HeldLocalBotHarness(
    val sidecar: Sidecar,
    val harness: SidecarHarness,
    val current: () -> Boolean,
)

/** The live binder stays private until T1 can supply the original, already-held local Harness. */
private suspend fun bindOriginalBotSession(
    held: HeldLocalBotHarness,
    host: SidecarHost,
    access: SidecarSdkAccess,
    scope: CoroutineScope,
): BotSessionSelectionGate? = withContext(Dispatchers.IO) {
    fun original() = scope.isActive && runCatching(held.current).getOrDefault(false) &&
        access.sidecar.value === held.sidecar && sidecarSurfaceRuns(host.state.value)

    if (!original()) return@withContext null
    val account = access.teamSignIn(held.sidecar) ?: return@withContext null
    val enrollment = access.memberEnrollment(held.sidecar) ?: return@withContext null
    val api = account.api() ?: return@withContext null

    fun current() = original() && account.current && enrollment.current && original()
    fun verified() = current() && enrollment.verifiedForRead() && current()

    if (!verified()) return@withContext null
    val gate = BotSessionSelectionGate(
        scope, ::current, ::verified, { held.harness.agents() },
        io = Dispatchers.IO, main = Dispatchers.Main.immediate,
    )
    val notice = runCatching { api.addAccountSignInRequiredListener { gate.close() } }.getOrNull()
    if (notice == null) {
        gate.close()
        return@withContext null
    }
    scope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
        try {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges, gate.retired) {
                    _, _, _, _, _ -> Unit
            }.first { gate.retired.value || !verified() }
        } finally {
            gate.close()
            runCatching { notice.close() }
        }
    }
    gate.takeIf { !it.retired.value && verified() } ?: run {
        gate.close()
        null
    }
}
