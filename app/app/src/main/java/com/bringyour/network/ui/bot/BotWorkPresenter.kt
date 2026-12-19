package com.bringyour.network.ui.bot

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

internal data class BotWorkPair(val agent: String, val run: String) {
    fun valid(): Boolean = listOf(agent, run).all { value ->
        runCatching { UUID.fromString(value) }.getOrNull()?.let { id ->
            id.toString() == value && (id.mostSignificantBits != 0L || id.leastSignificantBits != 0L)
        } == true
    }
}

/** The owner and open Sidecar must still be the objects captured together at selection. */
internal fun botWorkOwnerMatches(owner: Any, selected: Any?, sidecar: Any, openSidecar: Any?): Boolean =
    owner === selected && sidecar === openSidecar

@Serializable
internal enum class BotWorkStepState {
    @SerialName("todo") Todo,
    @SerialName("doing") Doing,
    @SerialName("done") Done,
    @SerialName("failed") Failed,
    @SerialName("skipped") Skipped,
    @SerialName("blocked") Blocked,
}

@Serializable
internal enum class BotWorkKind {
    @SerialName("steps") Steps,
    @SerialName("count") Count,
    @SerialName("open_ended") OpenEnded,
    @SerialName("none") NoGoal,
}

@Serializable
internal enum class BotWorkEnd {
    @SerialName("done") Done,
    @SerialName("stopped") Stopped,
    @SerialName("failed") Failed,
    @SerialName("ended") Ended,
}

@Serializable
internal enum class BotWorkBusy {
    @SerialName("working") Working,
    @SerialName("waiting") Waiting,
    @SerialName("idle") Idle,
    @SerialName("offline") Offline,
    @SerialName("blocked") Blocked,
}

@Serializable
internal data class BotWorkActivity(
    val busy: BotWorkBusy,
    val activity: String? = null,
    @SerialName("last_active") val lastActive: String? = null,
    @SerialName("needs_you") val needsYou: Int? = null,
    @SerialName("running_count") val runningCount: Int? = null,
    val waits: List<BotWorkWait> = emptyList(),
) {
    val displayBusy: BotWorkBusy get() = if (busy == BotWorkBusy.Blocked) BotWorkBusy.Waiting else busy
}

@Serializable
internal data class BotWorkProgress(
    val kind: BotWorkKind,
    val done: Long? = null,
    val failed: Long? = null,
    val skipped: Long? = null,
    val open: Long? = null,
    val total: Long? = null,
    val fraction: Double? = null,
    val unit: String? = null,
    @SerialName("done_24h") val done24h: Long? = null,
    @SerialName("time_left_s") val timeLeftSeconds: Long? = null,
    val ended: BotWorkEnd? = null,
    @SerialName("sampled_at") val sampledAt: String? = null,
) {
    val finished: Long? get() = reportedFinished(done, failed, skipped)
    val determinateFraction: Float? get() = fraction?.takeIf { it.isFinite() && it in 0.0..1.0 }?.toFloat()
}

@Serializable
internal data class BotWorkBatch(
    val done: Long? = null,
    val total: Long? = null,
    val unit: String? = null,
)

@Serializable
internal data class BotWorkItemStates(
    val done: Long = 0,
    val failed: Long = 0,
    val skipped: Long = 0,
    val blocked: Long = 0,
    val todo: Long = 0,
    val doing: Long = 0,
) {
    // In a supplied native count object a zero tally is omitted. The entire object can also be absent.
    val finished: Long? get() = reportedFinished(done, failed, skipped)
}

@Serializable
internal data class BotWorkItems(
    val known: Long? = null,
    val total: Long? = null,
    val counts: BotWorkItemStates? = null,
)

@Serializable
internal data class BotWorkStep(
    val id: String,
    val title: String? = null,
    val state: BotWorkStepState,
    val note: String? = null,
    val count: BotWorkBatch? = null,
    val items: BotWorkItems? = null,
    val after: List<String> = emptyList(),
) {
    val filledShare: Float get() = when (state) {
        BotWorkStepState.Done, BotWorkStepState.Failed, BotWorkStepState.Skipped -> 1f
        else -> if (items != null) botWorkShare(items.counts?.finished, items.total) else botWorkShare(count?.done, count?.total)
    }
}

@Serializable
internal data class BotWorkGraph(
    @SerialName("critical_path") val criticalPath: List<String>? = null,
    @SerialName("blocked_by") val blockedBy: Map<String, String>? = null,
)

@Serializable
internal data class BotWorkReport(
    val goal: String,
    @SerialName("goal_revision") val goalRevision: ULong,
    val revision: ULong,
    val steps: List<BotWorkStep>,
    val truncated: Boolean = false,
    @SerialName("omitted_steps") val omittedSteps: Int = 0,
    val graph: BotWorkGraph? = null,
) {
    fun hasCompleteSteps(): Boolean = !truncated && omittedSteps == 0 && steps.all { !it.title.isNullOrBlank() }
}

@Serializable
internal data class BotWorkSnapshot(
    val agent: String,
    val run: String,
    val revision: ULong,
    @SerialName("progress_revision") val progressRevision: ULong,
    val work: BotWorkReport?,
    val progress: BotWorkProgress? = null,
    val activity: BotWorkActivity? = null,
    val parked: List<BotWorkParked> = emptyList(),
    val jobs: List<BotWorkJob> = emptyList(),
) {
    val pair: BotWorkPair get() = BotWorkPair(agent, run)

    /** A mixed plan can name one active batch from the same snapshot. */
    fun activeBatch(): BotWorkStep? {
        val plan = work?.takeIf { progress?.kind == BotWorkKind.Steps && it.hasCompleteSteps() } ?: return null
        return plan.steps.singleOrNull { step ->
            step.state == BotWorkStepState.Doing &&
                ((step.count?.done != null && (step.count.total ?: 0) > 0) ||
                    (step.items?.counts != null && (step.items.total ?: 0) > 0))
        }
    }
}

/** An untimed observation can clear an optional sample without resetting the timed high-water mark. */
private class BotWorkVersions {
    private var cursor: Pair<ULong, ULong>? = null
    private var sampledAt: Instant? = null

    fun accept(snapshot: BotWorkSnapshot): Boolean {
        val previous = cursor
        val order = if (previous == null) 1 else {
            val report = snapshot.revision.compareTo(previous.first)
            if (report != 0) report else snapshot.progressRevision.compareTo(previous.second)
        }
        if (order < 0) return false
        val sample = snapshot.progress?.sampledAt?.toWorkInstant()
        val previousSample = sampledAt
        if (order == 0 && sample != null && previousSample != null && sample < previousSample) return false
        cursor = snapshot.revision to snapshot.progressRevision
        if (order > 0 || sample != null) sampledAt = sample
        return true
    }
}

@Serializable
private data class BotWorkClosedEnvelope(
    val agent: String,
    val run: String,
    @SerialName("final_state_available") val finalStateAvailable: Boolean,
)

internal sealed interface BotWorkMessage {
    data class Snapshot(val value: BotWorkSnapshot) : BotWorkMessage
    data class Closed(val pair: BotWorkPair, val finalStateAvailable: Boolean) : BotWorkMessage
    data object Refused : BotWorkMessage
    data object Failed : BotWorkMessage
}

/** Decodes the local Work envelopes. Unknown fields remain private and unused. */
internal fun decodeBotWorkMessage(raw: String): BotWorkMessage = runCatching {
    val data = SidecarJson.parseToJsonElement(raw) as? JsonObject ?: return@runCatching BotWorkMessage.Failed
    if (data["closed"] == JsonPrimitive(true)) {
        val ended = SidecarJson.decodeFromJsonElement<BotWorkClosedEnvelope>(data)
        val pair = BotWorkPair(ended.agent, ended.run)
        return@runCatching if (pair.valid()) {
            BotWorkMessage.Closed(pair, ended.finalStateAvailable)
        } else {
            BotWorkMessage.Failed
        }
    }
    if (!data.containsKey("work") || data.containsKey("closed")) return@runCatching BotWorkMessage.Failed
    val snapshot = SidecarJson.decodeFromJsonElement<BotWorkSnapshot>(data)
    val work = snapshot.work
    if (!snapshot.pair.valid() || (work != null && (work.revision != snapshot.revision ||
            work.goalRevision == 0uL || work.goalRevision > work.revision ||
            work.steps.map { it.id }.toSet().size != work.steps.size))) {
        return@runCatching BotWorkMessage.Failed
    }
    val progress = snapshot.progress?.takeIf { (work == null) == (it.kind == BotWorkKind.NoGoal) }
    if (progress?.sampledAt?.let { it.toWorkInstant() == null } == true) return@runCatching BotWorkMessage.Failed
    BotWorkMessage.Snapshot(snapshot.copy(progress = progress))
}.getOrDefault(BotWorkMessage.Failed)

/** Retains the newest ordinary snapshot and the following terminal envelope independently. */
internal class BotWorkInbox(private val pair: BotWorkPair) : AutoCloseable {
    private val versions = BotWorkVersions()
    private var latest: BotWorkMessage.Snapshot? = null
    private var terminal: BotWorkMessage? = null
    private var ended = false
    private var disposed = false

    fun offer(raw: String): Boolean = offer(decodeBotWorkMessage(raw))

    fun offer(update: BotWorkMessage): Boolean = synchronized(this) {
        if (disposed) return@synchronized false
        if (update == BotWorkMessage.Refused) {
            latest = null
            terminal = update
            ended = true
            return@synchronized true
        }
        if (ended) return@synchronized false
        when (update) {
            is BotWorkMessage.Snapshot -> {
                if (update.value.pair != pair || !versions.accept(update.value)) return@synchronized false
                latest = update
            }
            is BotWorkMessage.Closed -> {
                if (update.pair != pair) return@synchronized false
                terminal = update
                ended = true
            }
            BotWorkMessage.Failed -> {
                terminal = update
                ended = true
            }
            BotWorkMessage.Refused -> return@synchronized false
        }
        true
    }

    fun drain(): List<BotWorkMessage> = synchronized(this) {
        listOfNotNull(latest, terminal).also {
            latest = null
            terminal = null
        }
    }

    override fun close() {
        synchronized(this) {
            disposed = true
            latest = null
            terminal = null
        }
    }
}

/** Observe the real owner scope even after the SDK has closed the Work subscription. */
internal fun watchBotWorkOwnerCancellation(scope: CoroutineScope, withdraw: () -> Unit): AutoCloseable {
    val watcher = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            if (!scope.isActive) withdraw()
        }
    }
    return AutoCloseable { watcher.cancel() }
}

private fun String.toWorkInstant(): Instant? = runCatching { Instant.parse(this) }.getOrNull()

private fun reportedFinished(done: Long?, failed: Long?, skipped: Long?): Long? {
    if (done == null || failed == null || skipped == null || minOf(done, failed, skipped) < 0) return null
    if (Long.MAX_VALUE - done < failed || Long.MAX_VALUE - done - failed < skipped) return null
    return done + failed + skipped
}

internal fun botWorkShare(part: Long?, total: Long?): Float =
    if (part != null && total != null && part >= 0 && total > 0) (part.toDouble() / total).coerceAtMost(1.0).toFloat() else 0f

/** A single observation of an exact local pair in its original host and session lifetime. */
internal interface BotWorkSource {
    val pair: BotWorkPair
    fun current(): Boolean
    fun subscribe(deliver: (BotWorkMessage) -> Unit): AutoCloseable
}

internal sealed interface BotWorkUi {
    data object Hidden : BotWorkUi
    data object Loading : BotWorkUi
    data object Failed : BotWorkUi
    data class Current(val snapshot: BotWorkSnapshot) : BotWorkUi
    data class Closed(val last: BotWorkSnapshot?, val finalStateAvailable: Boolean) : BotWorkUi
}

/** The owner binds on the UI thread and releases on route, foreground or selection change. */
internal class BotWorkPresenter(private val post: (() -> Unit) -> Unit) {
    var state by mutableStateOf<BotWorkUi>(BotWorkUi.Hidden)
        private set

    private class Observation(val source: BotWorkSource) {
        var subscription: AutoCloseable? = null
        val pending = BotWorkInbox(source.pair)
        var drainPosted = false
    }

    private var observation: Observation? = null

    fun bind(source: BotWorkSource?) {
        if (source != null && observation?.source === source && source.stillCurrent()) return
        release(BotWorkUi.Hidden)
        if (source == null || !source.pair.valid() || !source.stillCurrent()) return

        val next = Observation(source)
        observation = next
        state = BotWorkUi.Loading
        val subscription = try {
            source.subscribe { report -> enqueue(next, report) }
        } catch (_: Exception) {
            enqueue(next, BotWorkMessage.Failed)
            return
        }
        if (observation === next) next.subscription = subscription else runCatching { subscription.close() }
    }

    fun close() = release(BotWorkUi.Hidden)

    /** Bounded coalescing continues through the UI handoff, including terminal ordering. */
    private fun enqueue(next: Observation, report: BotWorkMessage) {
        val schedule = synchronized(next) {
            if (!next.pending.offer(report) || next.drainPosted) false else {
                next.drainPosted = true
                true
            }
        }
        if (schedule) post { drain(next) }
    }

    private fun drain(next: Observation) {
        while (true) {
            val reports = synchronized(next) {
                next.pending.drain().also { if (it.isEmpty()) next.drainPosted = false }
            }
            if (reports.isEmpty()) return
            reports.forEach { publish(next, it) }
        }
    }

    private fun publish(next: Observation, report: BotWorkMessage) {
        if (observation !== next) return
        if (!next.source.stillCurrent()) {
            release(BotWorkUi.Hidden)
            return
        }
        val previous = (state as? BotWorkUi.Current)?.snapshot
        when (report) {
            is BotWorkMessage.Snapshot -> {
                val snapshot = report.value
                if (snapshot.pair != next.source.pair) return
                val samePlan = previous != null && previous.revision == snapshot.revision &&
                    previous.progressRevision == snapshot.progressRevision
                state = BotWorkUi.Current(if (samePlan) snapshot.copy(work = previous?.work) else snapshot)
            }
            is BotWorkMessage.Closed -> if (report.pair == next.source.pair) {
                val last = previous?.copy(activity = null)
                state = BotWorkUi.Closed(last, report.finalStateAvailable && last?.progress?.ended != null)
            }
            BotWorkMessage.Refused -> release(BotWorkUi.Hidden)
            BotWorkMessage.Failed -> release(BotWorkUi.Failed)
        }
    }

    private fun BotWorkSource.stillCurrent(): Boolean = runCatching { current() }.getOrDefault(false)

    private fun release(next: BotWorkUi) {
        val retired = observation
        observation = null
        state = next
        retired?.pending?.close()
        runCatching { retired?.subscription?.close() }
    }
}

internal data class BotWorkTierSettings(
    val smallPlanSteps: Int = 12,
    val maximumPlanSteps: Int = 100,
    val maximumKnownItems: Int = 10_000,
)

internal data class BotWorkPlanRef(val pair: BotWorkPair, val goalRevision: ULong, val reportRevision: ULong)

internal data class BotWorkChangeCounts(
    val done: Int? = null,
    val added: Int? = null,
    val failed: Int? = null,
    val skipped: Int? = null,
    val blocked: Int? = null,
    val removed: Int? = null,
)

/** A delta and its target must come from the transcript owner, as one accepted plan change. */
internal data class BotWorkAcceptedChange(
    val plan: BotWorkPlanRef,
    val target: BotWorkPlanRef,
    val changedStepIds: Set<String>,
    val counts: BotWorkChangeCounts,
)

internal data class BotWorkChangeCardModel(
    val target: BotWorkPlanRef,
    val counts: BotWorkChangeCounts,
    val steps: List<BotWorkStep>,
    // the plan's goal, and whether this report began it: a new goal shows whole, with no counts of what changed
    val goal: String = "",
    val newGoal: Boolean = false,
    val runningTogether: Int = 0,
)

/** The current-view presenter makes no cards. This projection requires separately supplied change evidence. */
internal fun projectBotWorkChange(
    snapshot: BotWorkSnapshot,
    change: BotWorkAcceptedChange,
    settings: BotWorkTierSettings = BotWorkTierSettings(),
): BotWorkChangeCardModel? {
    val work = snapshot.work ?: return null
    val plan = BotWorkPlanRef(snapshot.pair, work.goalRevision, snapshot.revision)
    if (!plan.pair.valid() || plan.goalRevision == 0uL || change.plan != plan || change.target != plan || !work.hasCompleteSteps() ||
        work.revision != plan.reportRevision || work.steps.size !in 1..settings.maximumPlanSteps ||
        !work.steps.map { it.id }.containsAll(change.changedStepIds)) return null
    val rows = if (work.steps.size <= settings.smallPlanSteps) work.steps else work.steps.filter { it.id in change.changedStepIds }
    return BotWorkChangeCardModel(
        change.target, change.counts, rows.toList(),
        runningTogether = work.steps.count { it.state == BotWorkStepState.Doing }.takeIf { it > 1 } ?: 0,
    )
}

/** Native wait rows from the member's own Work subscription. */
@Serializable
internal data class BotWorkWait(
    val row: String = "",
    val on: String = "",
    val holds: String = "",
    val call: String = "",
    @SerialName("duration_ms") val durationMs: Long = 0,
)

/** A call may receive a replacement request while the earlier one still has an answer. */
@Serializable
internal data class BotWorkParked(
    val parked: String = "",
    val call: String = "",
    val tool: String = "",
    @SerialName("waiting_on") val waitingOn: String = "",
    val outcome: String = "",
)

/** The job's private output is intentionally absent. */
@Serializable
internal data class BotWorkJob(val job: String = "", val tool: String = "", val call: String = "")

/** A non-interactive summary. The run's card never approves a displayed command. */
internal data class BotWaitRow(val kind: String, val target: String, val durationMs: Long? = null)

/** Keep each simultaneous hold, including two calls on the same key. */
internal fun botWaitRows(snapshot: BotWorkSnapshot): List<BotWaitRow> = buildList {
    snapshot.activity?.waits.orEmpty().forEach { wait ->
        if (wait.holds !in setOf("call", "agent", "run", "session") || wait.durationMs < 0) return@forEach
        val name = botSanitize(wait.on).trim().ifEmpty { return@forEach }
        val call = botSanitize(wait.call).trim()
        val text = if (call.isEmpty()) name else "$name · $call"
        add(BotWaitRow(wait.holds, text, wait.durationMs))
    }
    snapshot.parked.distinctBy { it.parked }.forEach { item ->
        if (item.parked.isBlank() || item.outcome !in setOf("", "changed")) return@forEach
        val text = listOf(item.tool, item.call, item.waitingOn).map { botSanitize(it).trim() }
        if (text.all { it.isNotEmpty() }) add(BotWaitRow("parked", text.joinToString(" · ")))
    }
    snapshot.jobs.distinctBy { it.job }.forEach { item ->
        val text = listOf(item.tool, item.call, item.job).map { botSanitize(it).trim() }
        if (text.all { it.isNotEmpty() }) add(BotWaitRow("job", text.joinToString(" · ")))
    }
}
