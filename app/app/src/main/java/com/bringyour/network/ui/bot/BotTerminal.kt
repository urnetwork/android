package com.bringyour.network.ui.bot

import com.bringyour.network.ui.bot.amplifiers.AmplifierMeter
import com.bringyour.network.ui.bot.amplifiers.RunCheck

/*
 * One session's run as T1 shows it: the Harness's events folded into the
 * terminal's entries, as the core's terminal renderer folds them
 * (harness_render_terminal.go): the person's prompt, the agent's text, a
 * card for each tool call, the approvals and dialogs inline, and after each
 * answer a status line with its model, badge and cost. Immutable: each event
 * makes the next terminal, so the screen draws what one event left.
 */

/** One entry of the terminal. [key] stays the entry's own as it changes. */
internal sealed interface BotTerminalEntry {
    val key: Long

    // the person's message, as the run took it
    data class Prompt(override val key: Long, val text: String) : BotTerminalEntry

    // the agent's answer; writing while its deltas come
    data class Assistant(
        override val key: Long,
        val text: String,
        val thinking: String,
        val writing: Boolean,
    ) : BotTerminalEntry

    data class Tool(
        override val key: Long,
        val callId: String,
        val toolName: String,
        val summary: String,
        val state: BotToolState,
        // -1 while running, or where the event gave none
        val durationMs: Long,
        val output: BotOutput,
        val diff: BotDiff,
        val search: BotWebSearch?,
    ) : BotTerminalEntry

    // after each answer: its model, the badge's label, the calls' charge and the run's cost
    data class Status(
        override val key: Long,
        val model: String,
        val label: String,
        val chargeNanoUsd: Long,
        val runNanoUsd: Long,
        val meter: AmplifierMeter? = null,
    ) : BotTerminalEntry

    data class Approval(
        override val key: Long,
        val approvalId: String,
        val kind: String,
        // the action as the daemon built it
        val text: String,
        val tainted: Boolean,
        // "" while it waits, else approval_resolved's state
        val state: String,
        val automatic: Boolean,
    ) : BotTerminalEntry

    data class Request(
        override val key: Long,
        val request: BotUiRequest,
        // still waiting for an answer, here or in another view
        val open: Boolean,
    ) : BotTerminalEntry

    data class Line(
        override val key: Long,
        val kind: BotLineKind,
        val text: String = "",
        val first: Long = 0,
        val second: Long = 0,
        val detail: String = "",
    ) : BotTerminalEntry

    data class Review(override val key: Long, val check: BotEvent.Review) : BotTerminalEntry

    // the agent changed its plan (T26): what changed, or a new goal whole
    data class Plan(override val key: Long, val card: BotWorkChangeCardModel) : BotTerminalEntry
}

internal enum class BotToolState { RUNNING, DONE, FAILED }

/** A line of its own in the terminal. */
internal enum class BotLineKind {
    // Advisory from the chosen worker's capability check, visible once in this run.
    PICK_WARNING,
    PLAN_CUT,

    // the context is being compacted
    COMPACTING,

    // first: the tokens before; second: about how many after
    COMPACTED,

    // text: why, as the core said
    COMPACT_FAILED,

    // the person stopped the run
    ABORTED,

    // A problem from the run's structured result. Its title remains data.
    PROBLEM,
    UNTRUSTED_PROBLEM,

    // A measured wait on the result. The target is untrusted text.
    WAITED,

    // text: the error the run ended on
    FAILED,

    // first: the attempt; second: of how many
    RETRYING,

    // text: the sub-agent's name
    SPAWNED,
    EXITED,

    // the Sidecar closed under the session: its agent ended with it
    ENDED,
}

/** One session's terminal. */
internal data class BotTerminal(
    val entries: List<BotTerminalEntry> = listOf(),
    // the agent is at work
    val running: Boolean = false,
    // the run's cost so far, from its last usage event
    val runNanoUsd: Long = 0,
    // what the session's steering and follow-up queues hold
    val steering: List<String> = listOf(),
    val followUp: List<String> = listOf(),
    val compacting: Boolean = false,
    // the label each model's last attestation gave
    val labels: Map<String, String> = mapOf(),
    // the calls' charge and model since the last status line
    val pendingChargeNanoUsd: Long = 0,
    val pendingModel: String = "",
    // the entries made, for the next one's key
    val made: Long = 0,
    // the entries dropped from the front
    val trimmed: Long = 0,
    // the last plan report of the agent's run, the next plan card's baseline; null before its first
    val work: BotWorkCursor? = null,
    val pickWarningShown: Boolean = false,
    val result: RunCheck? = null,
    val resultOwner: BotWorkPair? = null,
    val meter: AmplifierMeter? = null,
) {
    /** The approvals still waiting. */
    val pendingApprovals: List<BotTerminalEntry.Approval>
        get() = entries.filterIsInstance<BotTerminalEntry.Approval>().filter { it.state.isEmpty() }

    /** The dialogs still waiting. */
    val openRequests: List<BotTerminalEntry.Request>
        get() = entries.filterIsInstance<BotTerminalEntry.Request>().filter { it.open }

    /** The terminal after [event]. */
    fun apply(event: BotEvent, settings: BotRunSettings): BotTerminal = when (event) {
        is BotEvent.AgentStart -> if (pickWarningShown || event.pickWarning.isBlank()) {
            copy(running = true, result = null, resultOwner = null, meter = null)
        } else {
            copy(running = true, pickWarningShown = true, result = null, resultOwner = null, meter = null).add(settings) {
                BotTerminalEntry.Line(it, BotLineKind.PICK_WARNING, botKeepEnd(event.pickWarning, settings.blockMaxCharCount))
            }
        }
        is BotEvent.Problems -> event.issues.fold(finishWriting().copy(
            result = event.result?.copy(lastAttempt = meter?.attempt ?: 0),
            resultOwner = null,
        )) { terminal, problem ->
            val kind = if (problem.untrusted) BotLineKind.UNTRUSTED_PROBLEM else BotLineKind.PROBLEM
            terminal.add(settings) {
                BotTerminalEntry.Line(it, kind, botKeepEnd(problem.title, settings.blockMaxCharCount))
            }
        }.let { reported ->
            event.longWaits.fold(reported) { terminal, wait ->
                terminal.add(settings) {
                    BotTerminalEntry.Line(
                        it, BotLineKind.WAITED, botKeepEnd(wait.target, settings.blockMaxCharCount), wait.durationMs,
                    )
                }
            }
        }
        is BotEvent.Settled -> {
            var next = finishWriting().copy(running = false, steering = listOf(), followUp = listOf())
            if (event.aborted) {
                next = next.add(settings) { BotTerminalEntry.Line(it, BotLineKind.ABORTED) }
            } else if (event.errorMessage.isNotEmpty()) {
                next = next.add(settings) { BotTerminalEntry.Line(it, BotLineKind.FAILED, event.errorMessage) }
            }
            next
        }
        is BotEvent.MessageStart -> when (event.role) {
            ROLE_USER -> add(settings) { BotTerminalEntry.Prompt(it, botKeepEnd(event.text, settings.blockMaxCharCount)) }
            ROLE_ASSISTANT -> finishWriting().add(settings) { BotTerminalEntry.Assistant(it, "", "", writing = true) }
            else -> this
        }
        is BotEvent.Delta -> {
            val last = entries.lastOrNull()
            val writing = (last as? BotTerminalEntry.Assistant)?.takeIf { it.writing }
            if (writing == null) {
                add(settings) {
                    BotTerminalEntry.Assistant(
                        it,
                        text = if (event.thinking) "" else botKeepEnd(event.delta, settings.blockMaxCharCount),
                        thinking = if (event.thinking) botKeepEnd(event.delta, settings.blockMaxCharCount) else "",
                        writing = true,
                    )
                }
            } else {
                replaceLast(
                    if (event.thinking) {
                        writing.copy(thinking = botKeepEnd(writing.thinking + event.delta, settings.blockMaxCharCount))
                    } else {
                        writing.copy(text = botKeepEnd(writing.text + event.delta, settings.blockMaxCharCount))
                    },
                )
            }
        }
        is BotEvent.MessageEnd -> if (event.role == ROLE_ASSISTANT) endAnswer(event, settings) else this
        is BotEvent.ToolStart -> finishWriting().add(settings) {
            BotTerminalEntry.Tool(
                key = it,
                callId = event.callId,
                toolName = event.toolName,
                summary = botToolSummary(event.args, settings.toolSummaryMaxCharCount),
                state = BotToolState.RUNNING,
                durationMs = -1,
                output = BotOutput(listOf(), 0),
                diff = BotDiff(listOf(), 0, 0, 0),
                search = null,
            )
        }
        is BotEvent.ToolUpdate -> changeTool(event.callId) {
            it.copy(output = botOutputTail(event.output, settings.toolOutputMaxLineCount))
        }
        is BotEvent.ToolEnd -> changeTool(event.callId) {
            it.copy(
                state = if (event.isError) BotToolState.FAILED else BotToolState.DONE,
                durationMs = event.durationMs,
                output = botOutputTail(event.output, settings.toolOutputMaxLineCount),
                diff = botDiff(event.diff, settings.diffMaxLineCount),
                search = event.search?.let { search ->
                    search.copy(results = search.results.take(settings.searchResultMaxCount))
                },
            )
        }
        is BotEvent.Queue -> copy(steering = event.steering, followUp = event.followUp)
        is BotEvent.CompactionStart ->
            copy(compacting = true).add(settings) { BotTerminalEntry.Line(it, BotLineKind.COMPACTING) }
        is BotEvent.CompactionEnd -> {
            val next = copy(compacting = false, entries = entries.filterNot {
                it is BotTerminalEntry.Line && it.kind == BotLineKind.COMPACTING
            })
            when {
                event.aborted -> next
                event.errorMessage.isNotEmpty() -> next.add(settings) {
                    BotTerminalEntry.Line(it, BotLineKind.COMPACT_FAILED, event.errorMessage)
                }
                else -> next.add(settings) {
                    BotTerminalEntry.Line(it, BotLineKind.COMPACTED, first = event.tokensBefore, second = event.tokensAfter)
                }
            }
        }
        is BotEvent.RetryStart -> add(settings) {
            BotTerminalEntry.Line(it, BotLineKind.RETRYING, first = event.attempt, second = event.maxAttempts)
        }
        is BotEvent.ApprovalPending -> finishWriting().add(settings) {
            BotTerminalEntry.Approval(it, event.approvalId, event.kind, event.text, event.tainted, state = "", automatic = false)
        }
        is BotEvent.ApprovalResolved -> copy(entries = entries.map { entry ->
            if (entry is BotTerminalEntry.Approval && entry.approvalId == event.approvalId) {
                entry.copy(state = event.state.ifEmpty { STATE_RESOLVED }, automatic = event.automatic)
            } else {
                entry
            }
        })
        is BotEvent.Attestation -> {
            val labels = labels + (event.model to event.label)
            val last = entries.lastOrNull() as? BotTerminalEntry.Status
            if (last != null && last.model == event.model) {
                copy(labels = labels).replaceLast(last.copy(label = event.label))
            } else {
                copy(labels = labels)
            }
        }
        is BotEvent.Usage -> {
            val last = entries.lastOrNull() as? BotTerminalEntry.Status
            if (last != null) {
                copy(runNanoUsd = event.runNanoUsd, meter = event.meter ?: meter).replaceLast(
                    last.copy(
                        chargeNanoUsd = last.chargeNanoUsd + event.chargeNanoUsd,
                        runNanoUsd = event.runNanoUsd,
                        meter = event.meter ?: last.meter,
                    ),
                )
            } else {
                copy(
                    runNanoUsd = event.runNanoUsd,
                    pendingChargeNanoUsd = pendingChargeNanoUsd + event.chargeNanoUsd,
                    pendingModel = event.model.ifEmpty { pendingModel },
                    meter = event.meter ?: meter,
                )
            }
        }
        is BotEvent.Spawned -> add(settings) { BotTerminalEntry.Line(it, BotLineKind.SPAWNED, event.name) }
        is BotEvent.Exited -> add(settings) { BotTerminalEntry.Line(it, BotLineKind.EXITED, event.name) }
        is BotEvent.UiRequest -> finishWriting().add(settings) { BotTerminalEntry.Request(it, event.request, open = true) }
        is BotEvent.UiResponse -> copy(entries = entries.map { entry ->
            if (entry is BotTerminalEntry.Request && entry.request.id == event.id) entry.copy(open = false) else entry
        })
        // Keep both the first verdict and the retry. The separate usage event
        // owns the running total, even when this check includes a malformed call.
        is BotEvent.Review -> finishWriting().add(settings) { BotTerminalEntry.Review(it, event) }
        is BotEvent.WorkUpdate -> changePlan(event, settings)
        is BotEvent.Questions -> this
        is BotEvent.CardChanged -> event.cut?.let { cut ->
            finishWriting().add(settings) {
                BotTerminalEntry.Line(
                    it, BotLineKind.PLAN_CUT,
                    botKeepEnd(cut.step, settings.blockMaxCharCount),
                    detail = botKeepEnd(cut.why, settings.blockMaxCharCount),
                )
            }
        } ?: this
    }

    // a card for a report that follows the last one seen of the same run, the run's first report among them;
    // the report becomes the next one's baseline either way
    private fun changePlan(event: BotEvent.WorkUpdate, settings: BotRunSettings): BotTerminal {
        val cursor = work
        if (cursor != null && cursor.run == event.run && event.revision <= cursor.revision) {
            // a progress sample of the report already seen, or an older one
            return this
        }
        val next = copy(work = BotWorkCursor(event.run, event.revision, event.work))
        val previous = when {
            cursor != null && cursor.run == event.run && event.revision == cursor.revision + 1uL -> cursor.report
            event.revision == 1uL -> null
            // past a gap, what changed in this report is not known
            else -> return next
        }
        val card = botWorkChangeCard(BotWorkPair(event.agent, event.run), previous, event.work, settings.workTiers)
            ?: return next
        return next.finishWriting().add(settings) { BotTerminalEntry.Plan(it, card) }
    }

    /** The session's agent ended with the Sidecar: what waited on it waits no more. */
    fun ended(settings: BotRunSettings): BotTerminal = finishWriting().copy(
        running = false,
        compacting = false,
        steering = listOf(),
        followUp = listOf(),
        entries = entries.map { entry ->
            when (entry) {
                is BotTerminalEntry.Request -> entry.copy(open = false)
                is BotTerminalEntry.Tool ->
                    if (entry.state == BotToolState.RUNNING) entry.copy(state = BotToolState.FAILED) else entry
                else -> entry
            }
        },
    ).add(settings) { BotTerminalEntry.Line(it, BotLineKind.ENDED) }

    // an answer ended: its text as the message has it, then its status line
    private fun endAnswer(event: BotEvent.MessageEnd, settings: BotRunSettings): BotTerminal {
        val text = botKeepEnd(event.text, settings.blockMaxCharCount)
        val thinking = botKeepEnd(event.thinking, settings.blockMaxCharCount)
        val last = entries.lastOrNull()
        val writing = (last as? BotTerminalEntry.Assistant)?.takeIf { it.writing }
        var next = when {
            writing != null && text.isEmpty() && thinking.isEmpty() -> copy(entries = entries.dropLast(1))
            writing != null -> replaceLast(writing.copy(text = text, thinking = thinking, writing = false))
            text.isEmpty() && thinking.isEmpty() -> this
            else -> add(settings) { BotTerminalEntry.Assistant(it, text, thinking, writing = false) }
        }
        val model = event.model.ifEmpty { pendingModel }
        next = next.copy(pendingChargeNanoUsd = 0, pendingModel = "")
        return next.add(settings) {
            BotTerminalEntry.Status(
                key = it,
                model = model,
                label = labels[model].orEmpty(),
                chargeNanoUsd = pendingChargeNanoUsd,
                runNanoUsd = runNanoUsd,
                meter = meter,
            )
        }
    }

    private fun finishWriting(): BotTerminal {
        val writing = (entries.lastOrNull() as? BotTerminalEntry.Assistant)?.takeIf { it.writing } ?: return this
        return if (writing.text.isEmpty() && writing.thinking.isEmpty()) {
            copy(entries = entries.dropLast(1))
        } else {
            replaceLast(writing.copy(writing = false))
        }
    }

    private fun changeTool(callId: String, change: (BotTerminalEntry.Tool) -> BotTerminalEntry.Tool): BotTerminal {
        val index = entries.indexOfLast { it is BotTerminalEntry.Tool && it.callId == callId }
        if (index < 0) {
            return this
        }
        return copy(entries = entries.toMutableList().also { it[index] = change(it[index] as BotTerminalEntry.Tool) })
    }

    private fun replaceLast(entry: BotTerminalEntry): BotTerminal =
        copy(entries = entries.dropLast(1) + entry)

    // a new entry, the oldest dropped past the terminal's bound
    private fun add(settings: BotRunSettings, make: (Long) -> BotTerminalEntry): BotTerminal {
        val added = entries + make(made)
        val over = (added.size - settings.terminalEntryMaxCount).coerceAtLeast(0)
        return copy(entries = if (over == 0) added else added.drop(over), made = made + 1, trimmed = trimmed + over)
    }

    companion object {
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"

        // approval_resolved without a state
        const val STATE_RESOLVED = "resolved"
        const val STATE_APPROVED = "approved"
    }
}
