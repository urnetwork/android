package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.intent.PlanIntent
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** A person action always refers to the exact confirmed agent, run and read revision. */
internal data class BotDeadlineAction(
    val pair: BotWorkPair,
    val revision: Long,
    val choice: Choice,
    val due: Instant? = null,
    val move: PlanMove? = null,
) {
    enum class Choice { ADD_QUARTER, ADD_HOUR, CHANGE, REMOVE, STOP, REVIEW, MOVE }
    data class PlanMove(val workRevision: Long, val step: String, val before: String, val restore: Boolean)

    fun json(): String = buildJsonObject {
        require(pair.valid() && revision > 0)
        put("revision", revision)
        when (choice) {
            Choice.ADD_QUARTER -> put("extend", 900_000_000_000L)
            Choice.ADD_HOUR -> put("extend", 3_600_000_000_000L)
            Choice.CHANGE -> put("due", requireNotNull(due).toString())
            Choice.REMOVE -> put("remove", true)
            Choice.STOP -> put("stop", true)
            Choice.REVIEW, Choice.MOVE -> error("Plan and review actions have separate methods")
        }
    }.toString()
}

/** Reject a daylight-saving gap or repeated wall time instead of guessing its offset. */
internal fun botDeadlineDate(text: String, zone: ZoneId): Instant? = runCatching {
    val format = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
    val local = LocalDateTime.parse(text.trim(), format)
    local.toInstant(zone.rules.getValidOffsets(local).single())
}.getOrNull()

/** The quantities the person can check, without launch arguments or credentials. */
internal data class BotDeadlineCard(
    val pair: BotWorkPair,
    val revision: Long,
    val observed: Instant,
    val due: Instant?,
    val ready: Instant?,
    val phase: String,
    val tier: String,
    val source: String,
    val estimate: Long,
    val done: Long,
    val total: Long,
    val later: Long,
    val laterTotal: Long,
    val skeleton: Boolean,
    val reviewed: Boolean,
    val cuts: List<Cut>,
    val steps: List<Step>,
    val results: List<Result>,
    val hosts: List<Host>,
    val workRevision: Long = 0,
    val intent: PlanIntent? = null,
) {
    data class Cut(val step: String, val why: String)
    data class Step(
        val title: String,
        val estimate: Long,
        val later: Boolean,
        val skeleton: Boolean,
        val id: String = "",
        val state: String = "",
    )
    data class Result(
        val index: Long,
        val stage: String,
        val check: String,
        val detail: String,
        val review: String,
        val notice: Boolean = false,
        val delivered: Instant? = null,
    )
    data class Host(val id: String, val load: Double, val cores: Double, val used: Long, val total: Long, val volumes: List<Pair<Long, Long>>)

    /** Only the authenticated card can release a content-free first-pass notice. */
    fun canNotify(requested: BotWorkPair): Boolean = requested == pair && pair.valid() && !reviewed && ready != null &&
        results.singleOrNull { it.index == 0L }?.let {
            it.stage == "delivered" && it.check == "passed" && it.notice && it.delivered == ready
        } == true

    val overdueMinutes: Long
        get() = if (phase == "Overdue" && due != null) {
            val elapsed = java.time.Duration.between(due, observed).toMillis()
            (elapsed.coerceAtLeast(0) + 59_999) / 60_000
        } else 0

    val cpu: Int?
        get() {
            val totalCores = hosts.sumOf { it.cores }
            if (totalCores == 0.0) return null
            return Math.round(100 * hosts.sumOf { it.load * it.cores } / totalCores).toInt()
        }

    /** Only pending items in the current plan are drag targets. */
    val movable: List<Step>
        get() = if (ready == null && workRevision > 0 && phase !in listOf("stop", "Overdue", "wrap-up")) {
            steps.filter { it.later && it.state == "todo" && it.id.isNotBlank() }
        } else emptyList()

    /** Keep the target id stable even when the source moves downward. */
    fun move(step: String, destination: Int? = null): BotDeadlineAction? {
        val rows = movable
        val index = rows.indexOfFirst { it.id == step }
        if (index < 0 || rows.count { it.id == step } != 1) return null
        val before = if (destination == null) {
            if (cuts.none { it.step == step }) return null
            ""
        } else {
            if (destination !in rows.indices || destination == index) return null
            rows.getOrNull(if (destination > index) destination + 1 else destination)?.id.orEmpty()
        }
        return BotDeadlineAction(
            pair, revision, BotDeadlineAction.Choice.MOVE,
            move = BotDeadlineAction.PlanMove(workRevision, step, before, destination == null),
        )
    }

    fun action(choice: BotDeadlineAction.Choice, instant: Instant? = null) = BotDeadlineAction(pair, revision, choice, instant)
}

/** Only the confirmed SDK card is decoded. Stream events request refreshes and never supply actions. */
internal object BotDeadlineJson {
    private fun JsonObject.str(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.number(key: String): Long = (get(key) as? JsonPrimitive)?.longOrNull ?: 0L
    private fun JsonObject.flag(key: String): Boolean = (get(key) as? JsonPrimitive)?.booleanOrNull == true
    private fun JsonObject.date(key: String): Instant? = str(key).takeIf { it.isNotEmpty() }?.let(Instant::parse)
    private fun JsonObject.rows(key: String): List<JsonObject> = (get(key) as? JsonArray).orEmpty().map { it as JsonObject }

    fun decode(agentId: String, encoded: String): BotDeadlineCard {
        val objectValue = SidecarJson.parseToJsonElement(encoded) as JsonObject
        val clock = objectValue.getValue("clock") as JsonObject
        val fit = objectValue.getValue("fit") as JsonObject
        val pair = BotWorkPair(objectValue.str("agent"), clock.str("run"))
        require(pair.valid() && pair.agent == agentId && clock.number("revision") > 0)
        val steps = objectValue.rows("steps").map {
            BotDeadlineCard.Step(
                it.str("title"), it.number("estimate"), it.flag("later"), it.flag("skeleton"),
                it.str("id"), it.str("state"),
            )
        }
        val results = objectValue.rows("results").map {
            BotDeadlineCard.Result(
                it.number("index"), it.str("stage"), it.str("checks"), it.str("detail"), it.str("review"),
                it.flag("notice"), it.date("at"),
            )
        }
        val hosts = objectValue.rows("hosts").map { row ->
            val physical = row.number("physical")
            val logical = row.number("logical")
            val load = (row["load"] as? JsonPrimitive)?.doubleOrNull
            require(physical > 0L && logical >= physical && load != null && load in 0.0..1.0)
            val total = row.number("total")
            val available = row.number("available")
            require(total > 0 && available in 0L..total)
            val volumes = row.rows("volumes").map {
                val size = it.number("total")
                val free = it.number("free")
                require(size > 0 && free in 0L..size)
                size - free to size
            }
            BotDeadlineCard.Host(row.str("sidecar_id"), load, physical + 0.25 * (logical - physical), total - available, total, volumes)
        }
        return BotDeadlineCard(
            pair = pair,
            revision = clock.number("revision"),
            observed = requireNotNull(objectValue.date("at")),
            due = clock.date("due"),
            ready = clock.date("first_ready"),
            phase = clock.str("phase"),
            tier = clock.str("tier"),
            source = clock.str("source"),
            estimate = clock.number("remaining_minutes"),
            done = clock.number("first_checked"),
            total = clock.number("first_count"),
            later = clock.number("later_kept"),
            laterTotal = clock.number("later_count"),
            skeleton = fit.flag("skeleton_working"),
            reviewed = objectValue.flag("reviewed"),
            cuts = fit.rows("cuts").map { BotDeadlineCard.Cut(it.str("step"), it.str("why")) },
            steps = steps,
            results = results,
            hosts = hosts,
            workRevision = objectValue.number("work_revision"),
            intent = PlanIntent.read(objectValue),
        )
    }
}
