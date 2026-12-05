package com.bringyour.network.ui.bot

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import java.time.Instant
import java.util.UUID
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
    val done: Long? = null,
    val failed: Long? = null,
    val skipped: Long? = null,
    val blocked: Long? = null,
) {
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
)

@Serializable
internal data class BotWorkReport(
    val goal: String,
    @SerialName("goal_revision") val goalRevision: ULong,
    val revision: ULong,
    val steps: List<BotWorkStep>,
    val truncated: Boolean = false,
    @SerialName("omitted_steps") val omittedSteps: Int = 0,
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
) {
    val pair: BotWorkPair get() = BotWorkPair(agent, run)

    fun compareVersion(previous: BotWorkSnapshot): Int {
        val report = revision.compareTo(previous.revision)
        if (report != 0) return report
        val numbers = progressRevision.compareTo(previous.progressRevision)
        if (numbers != 0) return numbers
        return compareValues(progress?.sampledAt?.toWorkInstant(), previous.progress?.sampledAt?.toWorkInstant())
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
    BotWorkMessage.Snapshot(snapshot.copy(progress = progress))
}.getOrDefault(BotWorkMessage.Failed)

private fun String.toWorkInstant(): Instant? = runCatching { Instant.parse(this) }.getOrNull()

private fun reportedFinished(done: Long?, failed: Long?, skipped: Long?): Long? {
    if (done == null || failed == null || skipped == null || minOf(done, failed, skipped) < 0) return null
    if (Long.MAX_VALUE - done < failed || Long.MAX_VALUE - done - failed < skipped) return null
    return done + failed + skipped
}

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
            source.subscribe { report -> post { publish(next, report) } }
        } catch (_: Exception) {
            publish(next, BotWorkMessage.Failed)
            return
        }
        if (observation === next) next.subscription = subscription else runCatching { subscription.close() }
    }

    fun close() = release(BotWorkUi.Hidden)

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
                if (snapshot.pair != next.source.pair || (previous != null && snapshot.compareVersion(previous) < 0)) return
                val samePlan = previous != null && previous.revision == snapshot.revision &&
                    previous.progressRevision == snapshot.progressRevision
                state = BotWorkUi.Current(if (samePlan) snapshot.copy(work = previous?.work) else snapshot)
            }
            is BotWorkMessage.Closed -> if (report.pair == next.source.pair) {
                val last = previous?.copy(activity = null)
                release(BotWorkUi.Closed(last, report.finalStateAvailable && last?.progress?.ended != null))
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
        runCatching { retired?.subscription?.close() }
    }
}

internal data class BotWorkTierSettings(val smallPlanSteps: Int = 12, val maximumPlanSteps: Int = 100)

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
    return BotWorkChangeCardModel(change.target, change.counts, rows.toList())
}
