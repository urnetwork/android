package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.ui.bot.BotHarnessAgent
import com.bringyour.network.ui.bot.botContextPercent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * What the Bot's sessions (T9), Switch (T10) and harnesses (T2) are held to
 * (QD-702: no limit is a constant). Its defaults are [default]'s alone.
 */
internal data class BotSessionListSettings(
    // the sessions shown as one list before they are grouped by when they last ran: 12, the search's first tier
    // (BotSessionsPresentationSettings.plainResultLimit)
    val plainRowCount: Int,
    // the days "Past week" covers, today among them: 7
    val recentDayCount: Long,
    // how often the rows' times ("25 min ago") are drawn again while the list shows: 30 s
    val clockTickMillis: Long,
    // the share of the model's window at which the current session's meter warns: 90%, T1's (Q-UI-37)
    val contextWarnPercent: Int,
    // the characters of a run's id a session with no agent label shows: 8, as `ur` prints a short id
    val runIdShownCharCount: Int,
) {
    companion object {
        fun default() = BotSessionListSettings(
            plainRowCount = 12,
            recentDayCount = 7,
            clockTickMillis = 30_000,
            contextWarnPercent = 90,
            runIdShownCharCount = 8,
        )
    }
}

/** What a session's row offers. */
internal enum class BotSessionAction {
    // the current session, idle: T11 over the run (T1's sheet)
    COMPACT,

    // the current session while its agent works: nothing to do from here
    WORKING,

    // a session this device's Harness holds: it becomes the current one, nothing moves
    OPEN,

    // Only a currently verified, remote lease permits joining.
    JOIN,
    UNAVAILABLE,

    // Only a verified free run can enter T10 from the list.
    SWITCH,
}

/** One row of T9. */
internal data class BotSessionRow(
    val runId: String,
    // the agent's registered name as the record or this device's Harness names it, "" for none
    val label: String,
    // where it last ran: this device, or another of the member's
    val here: Boolean,
    // when it last ran, null for an agent of this device's Harness whose run the history doesn't list yet
    val lastMillis: Long?,
    // the agent of this device's Harness that holds it now, null where none does
    val agentId: String?,
    val current: Boolean,
    // the current session's share of its model's window, null where unknown
    val contextPercent: Int?,
    val contextTokens: Long,
    val contextWindow: Long,
    val action: BotSessionAction,
    val holder: String? = null,
) {
    // open in this device's Harness: this harness is using it now
    val inUseHere: Boolean get() = agentId != null

    override fun toString(): String = "BotSessionRow"
}

/**
 * T9's rows from Runs' answer, the agents of this device's Harness and T1's
 * current agent, newest first as Runs lists them. A run another listed run
 * continues is one conversation with it, so only the newest of a
 * conversation shows, unless this device's Harness holds it. An agent of
 * this device's Harness whose run the history doesn't list yet (its first
 * entries not written) shows first, from what Agents() names.
 */
internal fun botSessionRows(
    runs: List<BotSessionRun>,
    agents: List<BotHarnessAgent>,
    currentAgent: String?,
    device: String,
): List<BotSessionRow> {
    val byRun = agents.filter { it.run.isNotEmpty() }.associateBy { it.run }
    val listed = runs.map { it.runId }.toSet()
    val continued = runs.mapNotNull { it.continues }.toSet()
    val unlisted = agents.filter { it.run.isNotEmpty() && it.run !in listed }.map { agent ->
        botSessionRow(agent.run, agent.name, here = true, lastMillis = null, agent = agent, currentAgent = currentAgent)
    }
    val history = runs.filter { it.runId !in continued || it.runId in byRun || it.claim is BotSessionClaim.Held }.map { run ->
        val agent = byRun[run.runId]
        botSessionRow(
            runId = run.runId,
            label = run.agentLabel.ifEmpty { agent?.name.orEmpty() },
            here = device.isNotEmpty() && run.device == device,
            lastMillis = run.lastMillis,
            claim = run.claim,
            localDevice = device,
            agent = agent,
            currentAgent = currentAgent,
        )
    }
    return unlisted + history
}

/**
 * The row of T9 whose session holds [runId], a run another page names (an
 * agent's card, T8): the run's own row where it has one, else the newest row
 * whose run continues it through any number of continuations, since a run
 * and its continuations are one session. Null where no listed run is it or
 * continues it.
 */
internal fun botSessionRowFor(rows: List<BotSessionRow>, runs: List<BotSessionRun>, runId: String): BotSessionRow? {
    rows.firstOrNull { it.runId == runId }?.let { return it }
    val continues = runs.associate { it.runId to it.continues }
    return rows.firstOrNull { row ->
        var at = continues[row.runId]
        var steps = 0
        // no chain is longer than the runs listed, so a loop in what the record says ends the walk
        while (at != null && steps < runs.size) {
            if (at == runId) return@firstOrNull true
            at = continues[at]
            steps += 1
        }
        false
    }
}

private fun botSessionRow(
    runId: String,
    label: String,
    here: Boolean,
    lastMillis: Long?,
    agent: BotHarnessAgent?,
    currentAgent: String?,
    claim: BotSessionClaim = BotSessionClaim.Unknown,
    localDevice: String = "",
): BotSessionRow {
    val current = agent != null && agent.agent == currentAgent
    return BotSessionRow(
        runId = runId,
        label = label,
        here = here,
        lastMillis = lastMillis,
        agentId = agent?.agent,
        current = current,
        contextPercent = agent?.takeIf { current }?.let { botContextPercent(it.contextTokens, it.contextWindow) },
        contextTokens = agent?.contextTokens ?: 0,
        contextWindow = agent?.contextWindow ?: 0,
        holder = (claim as? BotSessionClaim.Held)?.harness,
        action = when {
            claim is BotSessionClaim.Held && claim.harness != "device:$localDevice" ->
                if (agent == null && localDevice.isNotEmpty()) BotSessionAction.JOIN else BotSessionAction.UNAVAILABLE
            current && agent.running -> BotSessionAction.WORKING
            current -> BotSessionAction.COMPACT
            agent != null -> BotSessionAction.OPEN
            claim == BotSessionClaim.Free -> BotSessionAction.SWITCH
            else -> BotSessionAction.UNAVAILABLE
        },
    )
}

/** The rows under one heading, or under none where the list is short. */
internal data class BotSessionGroup(val period: BotSessionsPeriod?, val rows: List<BotSessionRow>) {
    val key: String get() = "group:" + rows.first().runId
}

/**
 * T9's rows grouped by when they last ran, in their order: one list without a
 * heading through [BotSessionListSettings.plainRowCount], else Today,
 * Yesterday, Past week and Earlier. A row with no time yet is today's.
 */
internal fun botSessionGroups(
    rows: List<BotSessionRow>,
    today: LocalDate,
    zone: ZoneId,
    settings: BotSessionListSettings,
): List<BotSessionGroup> {
    if (rows.isEmpty()) return listOf()
    if (rows.size <= settings.plainRowCount) return listOf(BotSessionGroup(null, rows))
    val yesterday = today.minusDays(1)
    val oldestRecent = today.minusDays(settings.recentDayCount - 1)
    val groups = mutableListOf<BotSessionGroup>()
    var first = 0
    var period: BotSessionsPeriod? = null
    for ((index, row) in rows.withIndex()) {
        val date = row.lastMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today
        val next = when {
            today <= date -> BotSessionsPeriod.Today
            date == yesterday -> BotSessionsPeriod.Yesterday
            oldestRecent <= date -> BotSessionsPeriod.PastWeek
            else -> BotSessionsPeriod.Earlier
        }
        if (index == 0) {
            period = next
            continue
        }
        if (next != period) {
            groups.add(BotSessionGroup(period, rows.subList(first, index)))
            first = index
            period = next
        }
    }
    groups.add(BotSessionGroup(period, rows.subList(first, rows.size)))
    return groups
}

/** This device's harness as T2 lists it. */
internal data class BotHarnessSummary(
    // the run screen (T1) has opened it
    val open: Boolean,
    val agentCount: Int,
    // an agent of it is at work: T2's busy dot
    val working: Boolean,
)

internal fun botHarnessSummary(agents: List<BotHarnessAgent>?): BotHarnessSummary =
    if (agents == null) {
        BotHarnessSummary(open = false, agentCount = 0, working = false)
    } else {
        BotHarnessSummary(open = true, agentCount = agents.size, working = agents.any { it.running })
    }
