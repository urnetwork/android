package com.bringyour.network.ui.bot.plan

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotWorkItemStates
import com.bringyour.network.ui.bot.BotWorkItems
import com.bringyour.network.ui.bot.BotWorkReport
import com.bringyour.network.ui.bot.BotWorkTierSettings
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Use the reported graph. A sibling of a failed step is still free to run. */
internal data class PlanLinks(val after: List<Int>, val critical: Boolean, val blockedBy: String?)

internal fun BotWorkReport.links(): Map<String, PlanLinks> {
    val positions = steps.mapIndexed { index, step -> step.id to index + 1 }.toMap()
    val names = steps.associate { it.id to it.title }
    val critical = graph?.criticalPath.orEmpty()
    return steps.associate { step ->
        val after = step.after.mapNotNull(positions::get).distinct()
        val blockedBy = graph?.blockedBy?.get(step.id)?.let(names::get)
        step.id to PlanLinks(after, step.id in critical, blockedBy)
    }
}

internal val itemFilters = listOf(
    BotWorkStepState.Failed, BotWorkStepState.Blocked, BotWorkStepState.Doing,
    BotWorkStepState.Todo, BotWorkStepState.Done, BotWorkStepState.Skipped,
)

internal fun BotWorkItemStates.count(state: BotWorkStepState): Long = when (state) {
    BotWorkStepState.Failed -> failed
    BotWorkStepState.Blocked -> blocked
    BotWorkStepState.Doing -> doing
    BotWorkStepState.Todo -> todo
    BotWorkStepState.Done -> done
    BotWorkStepState.Skipped -> skipped
}

@Serializable
internal data class PlanItem(val id: String, val name: String, val state: BotWorkStepState, val note: String? = null)

@Serializable
private data class PlanItemPage(val summary: BotWorkItems, val items: List<PlanItem>, val cursor: String? = null)

internal data class PlanFilter(val state: BotWorkStepState?, val search: String) {
    fun query(step: String, cursor: String?) = buildJsonObject {
        put("step", step)
        state?.let { put("state", it.name.lowercase()) }
        if (search.isNotBlank()) put("search", search)
        if (cursor != null) put("cursor", cursor)
    }.toString()
}

/** A cursor never crosses a revision, search or filter boundary. Unreported items have no invented state. */
internal data class PlanList(
    val filter: PlanFilter,
    val rows: List<PlanItem> = emptyList(),
    val next: String? = null,
    val complete: Boolean = false,
) {
    fun append(step: BotWorkStep, raw: String?, tiers: BotWorkTierSettings = BotWorkTierSettings()): PlanList? = runCatching {
        require(!complete)
        val page = SidecarJson.decodeFromString<PlanItemPage>(requireNotNull(raw))
        val summary = page.summary
        val known = requireNotNull(summary.known)
        val total = requireNotNull(summary.total)
        val counts = requireNotNull(summary.counts)
        require(summary == step.items && known in 0L..tiers.maximumKnownItems.toLong() && total >= known)
        require(itemFilters.all { counts.count(it) in 0L..known } && itemFilters.sumOf { counts.count(it) } == known)
        val combined = rows + page.items
        require(combined.size <= known && combined.map { it.id }.toSet().size == combined.size)
        require(page.items.all { it.id.isNotBlank() && it.name.isNotBlank() && (filter.state == null || it.state == filter.state) })
        itemFilters.forEach { state ->
            val number = combined.count { it.state == state }.toLong()
            require(number <= counts.count(state))
            if (page.cursor == null && filter.search.isBlank() && (filter.state == null || filter.state == state)) {
                require(number == counts.count(state))
            }
        }
        if (page.cursor != null) {
            require(page.items.isNotEmpty() && page.cursor.isNotBlank() && page.cursor != next && combined.size < known)
        }
        PlanList(filter, combined, page.cursor, page.cursor == null)
    }.getOrNull()
}

internal data class PlanCell(val range: IntRange, val state: BotWorkStepState)

/** A compressed cell shows the most urgent state in its group. Ranges are consecutive and disjoint. */
internal fun planCells(rows: List<PlanItem>, maximum: Int): List<PlanCell> {
    if (rows.isEmpty() || maximum <= 0) return emptyList()
    val count = minOf(rows.size, maximum)
    return List(count) { index ->
        val from = index * rows.size / count
        val end = (index + 1) * rows.size / count
        val state = rows.subList(from, end).minBy { itemFilters.indexOf(it.state) }.state
        PlanCell(from until end, state)
    }
}

@Serializable
internal data class EarlierGoal(
    val goal: String,
    @SerialName("goal_revision") val revision: ULong,
    @SerialName("closed_at") val closed: String,
    val counts: BotWorkItemStates,
)

@Serializable
private data class EarlierPage(
    val goals: List<EarlierGoal>?,
    @SerialName("next_before") val next: ULong? = null,
)

internal data class EarlierGoals(val goals: List<EarlierGoal> = emptyList(), val next: String? = "") {
    fun append(raw: String?): EarlierGoals? = runCatching {
        require(next != null)
        val reply = SidecarJson.decodeFromString<EarlierPage>(requireNotNull(raw))
        val batch = reply.goals.orEmpty()
        var before = next.toULongOrNull()
        for (goal in batch) {
            require(goal.goal.isNotBlank() && goal.revision > 0uL && (before == null || goal.revision < before))
            Instant.parse(goal.closed)
            require(itemFilters.all { goal.counts.count(it) >= 0 })
            before = goal.revision
        }
        if (reply.next != null) require(reply.next == batch.last().revision)
        EarlierGoals(goals + batch, reply.next?.toString())
    }.getOrNull()
}
