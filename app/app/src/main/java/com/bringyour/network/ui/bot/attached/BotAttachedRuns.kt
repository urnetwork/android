package com.bringyour.network.ui.bot.attached

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotComposer
import com.bringyour.network.ui.bot.leftopen.botLeftOpenFailureWords
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChip
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.theme.TextPrimary

// the rows of the chat's card before it says how many more there are
private const val CARD_RUNS = 3

/**
 * T19's part of the chat: each prompt that waits for the person here, whole,
 * with Allow and Deny for it alone (T21), and under them a line for each of
 * the first other runs that has not ended. [onOpen] opens one, and [onAll]
 * the list. Nothing while there is no run.
 */
@Composable
internal fun BotAttachedCards(ui: BotAttachedUi?, actions: BotAttachedActions, onOpen: (BotAttachedRun) -> Unit, onAll: () -> Unit) {
    val open = ui?.open.orEmpty()
    if (open.isEmpty()) return
    val asking = open.filter { it.prompt?.state == "answer" }
    val others = open - asking.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        asking.forEach { BotAttachedAsk(it, actions, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) }
        if (others.isNotEmpty()) {
            KitGroup {
                others.takeLast(CARD_RUNS).forEach { run -> BotAttachedRow(run, onClick = { onOpen(run) }) }
                if (CARD_RUNS < others.size) {
                    KitRow(title = stringResource(R.string.bot_agents_show_all), end = KitEnd.Go(kitCount(open.size)), onClick = onAll)
                }
            }
        }
    }
}

/** T21: the prompt as its harness shows it, for this once. */
@Composable
private fun BotAttachedAsk(run: BotAttachedRun, actions: BotAttachedActions, modifier: Modifier = Modifier) {
    val prompt = run.prompt ?: return
    KitAttention(
        title = kitFacts(run.harness, prompt.device, run.session).orEmpty(),
        command = prompt.text,
        actions = listOf(KitAction(stringResource(R.string.hotspot_proxy_allow), enabled = prompt.canAnswer) { actions.answer(run, prompt, true) }),
        refuse = KitAction(stringResource(R.string.bot_run_deny), enabled = prompt.canAnswer) { actions.answer(run, prompt, false) },
        modifier = modifier,
        // why an answer wasn't taken, on the card it was pressed on
        details = run.failedReason.takeIf { it.isNotEmpty() }?.let { reason -> { KitNote(stringResource(botAttachedFailureWords(reason)), tone = KitTone.Danger) } },
    )
}

@Composable
private fun BotAttachedRow(run: BotAttachedRun, selected: Boolean = false, onClick: () -> Unit) {
    KitRow(
        selected = selected,
        title = run.task.ifEmpty { run.session },
        pill = tierPill(run.tierId),
        supporting = kitFacts(run.device, run.harness, run.tool.takeIf { run.state == "working" }),
        supportingLines = 1,
        end = KitEnd.Status(botAttachedDot(run), botAttachedStateWords(run)),
        onClick = onClick,
    )
}

private fun botAttachedDot(run: BotAttachedRun): KitDot = when {
    run.state == "failed" -> KitDot.Failed
    run.state == "waiting" || run.away -> KitDot.Caution
    run.state == "working" -> KitDot.Working
    else -> KitDot.Idle
}

/** Where a run is, in a word. */
@Composable
private fun botAttachedStateWords(run: BotAttachedRun): String = when (run.state) {
    "queued" -> stringResource(R.string.attached_queued)
    "working" -> stringResource(R.string.bot_agent_status_working)
    "waiting" -> stringResource(R.string.bot_agent_status_waiting)
    "finished" -> stringResource(R.string.bot_work_step_done)
    "failed" -> stringResource(R.string.bot_run_tool_failed)
    "stopped" -> stringResource(R.string.bot_run_stopped)
    else -> stringResource(R.string.bot_agent_status_unknown)
}

/** Every run (T19 past the chat's first), with one beside the list where there is room. */
@Composable
internal fun BotAttachedPage(viewModel: BotAttachedViewModel, onBack: () -> Unit) {
    val ui = viewModel.sidecar.shown()
    val host by viewModel.host.collectAsStateWithLifecycle()
    val holder = viewModel.sidecar.holder
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.query.orEmpty())) }
    LaunchedEffect(holder) { if (query.text.isNotEmpty()) viewModel.actions.search("", query.text) }
    BotAttachedPanes(ui, host, query, viewModel.actions, onBack) {
        query = it
        viewModel.actions.search(ui?.filter.orEmpty(), it.text)
    }
}

@Composable
internal fun BotAttachedPanes(
    ui: BotAttachedUi?,
    host: SidecarHostState,
    query: TextFieldValue,
    actions: BotAttachedActions,
    onBack: () -> Unit,
    onQuery: (TextFieldValue) -> Unit,
) {
    val run = ui?.run
    KitPanes(detail = run?.let { { BotAttachedRunFrame(it, actions) } }, onCloseDetail = actions::closeRun) {
        BotAttachedFrame(ui, host, query, actions, onBack, onQuery)
    }
}

@Composable
private fun BotAttachedFrame(
    ui: BotAttachedUi?,
    host: SidecarHostState,
    query: TextFieldValue,
    actions: BotAttachedActions,
    onBack: () -> Unit,
    onQuery: (TextFieldValue) -> Unit,
) {
    val read = if (ui == null) pageReadOf(host) else PageRead(ui.shown, ui.updatedAtMillis)
    val words = pageWords(
        read, host,
        empty = stringResource(R.string.attached_none),
        failed = stringResource(R.string.something_went_wrong),
    )
    val searchLabel = stringResource(R.string.bot_sessions_search_action)
    val noMatch = stringResource(R.string.bot_agents_no_match)
    val filters = if (ui == null) emptyList() else botAttachedFilters(ui)
    KitScreen(title = stringResource(R.string.attached_title), onBack = onBack) {
        KitWindowList(
            window = ui?.window ?: KitWindow(emptyList(), KitNewest.First),
            failed = words.failed,
            onOlder = actions::loadOlder,
            onNewer = actions::loadNewer,
            onFollowing = actions::setAtNewest,
            head = {
                if (ui != null && ui.canSearch) {
                    block("search") { KitSearch(query, onQuery, searchLabel) }
                    block("filters") {
                        KitFilters(filters, setOf(ui.filter), onToggle = { actions.search(if (it == ui.filter) "" else it, query.text) })
                    }
                }
                if (ui?.noMatch == true) block("none") { KitMessage(noMatch) }
                read(read.shown, words, onRetry = actions::retry, skeletonRows = 4) {}
            },
        ) { run -> BotAttachedRow(run, selected = run.key == ui?.run?.key, onClick = { actions.openRun(run) }) }
    }
}

@Composable
private fun botAttachedFilters(ui: BotAttachedUi): List<KitOption<String>> = listOfNotNull(
    KitOption("needs_you", stringResource(R.string.bot_work_needs_you, ui.needsYouCount)).takeIf { 0 < ui.needsYouCount },
    option("working", R.string.bot_agent_status_working, ui.workingCount),
    option("queued", R.string.attached_queued, ui.queuedCount),
    option("ended", R.string.bot_work_step_done, ui.endedCount),
)

@Composable
private fun option(key: String, words: Int, count: Int): KitOption<String>? =
    if (count <= 0) null else KitOption(key, stringResource(R.string.bot_sessions_group_count, stringResource(words), count))

/** One run whole: what was asked, what it does, what it answered, and what can still be done with it. */
@Composable
internal fun BotAttachedRunFrame(run: BotAttachedRun, actions: BotAttachedActions) {
    val untrusted = stringResource(R.string.bot_run_untrusted_text)
    val facts = botAttachedFacts(run)
    val notes = botAttachedNotes(run)
    KitScreen(
        title = kitFacts(run.harness, run.device).orEmpty(),
        onBack = actions::closeRun,
        foot = if (run.ended || !run.canSteer && !run.canStop && run.switchTo.isEmpty() && run.sending.isEmpty()) null else ({ BotAttachedFoot(run, actions) }),
    ) {
        KitColumn {
            if (run.prompt?.state == "answer") block("ask") { BotAttachedAsk(run, actions) }
            block("task") { SelectionContainer { Text(run.task, style = KitType.body.merge(writtenText), color = TextPrimary) } }
            group("facts") { KitFacts(facts) }
            notes.forEachIndexed { index, words -> block("note:$index") { KitNote(words) } }
            for ((key, text) in listOf("words" to run.lastWords.takeIf { !run.ended }, "result" to run.result)) {
                if (text.isNullOrBlank()) continue
                block("$key:mark") { KitChip(untrusted, KitTone.Caution) }
                block(key) { SelectionContainer { Text(text, style = KitType.body.merge(writtenText), color = TextPrimary) } }
            }
        }
    }
}

@Composable
private fun botAttachedFacts(run: BotAttachedRun): List<KitFact> = buildList {
    fun add(label: String, value: String?) {
        if (!value.isNullOrBlank()) add(KitFact(label, value))
    }
    add(stringResource(R.string.bot_agent_status), kitFacts(botAttachedStateWords(run), run.tool.takeIf { !run.ended }))
    add(stringResource(R.string.bot_wait_holds_session), kitFacts(run.session, run.project))
    add(stringResource(R.string.bot_agent_model), kitFacts(run.model, run.effort))
    add(stringResource(R.string.claim_sent), if (0 < run.sentMillis) pageTime(run.sentMillis) else null)
}

/** Why the run waits or ended as it did, and what can't be done from here. */
@Composable
private fun botAttachedNotes(run: BotAttachedRun): List<String> = listOfNotNull(
    if (run.state == "queued" && 0 < run.position) stringResource(R.string.attached_position, run.position) else null,
    if (run.away) stringResource(R.string.attached_away, run.device) else null,
    if (run.afterTurn && !run.ended) stringResource(R.string.attached_turn) else null,
    run.reasonText.ifBlank { null },
    run.stopReason.ifBlank { null },
    when (run.prompt?.state) {
        "answered" -> stringResource(R.string.bot_run_request_answered)
        "elsewhere" -> stringResource(R.string.bot_run_request_elsewhere)
        "there" -> stringResource(R.string.attached_wait, run.prompt.device)
        else -> null
    },
    if (run.failedReason.isNotEmpty()) stringResource(botAttachedFailureWords(run.failedReason)) else null,
    if (!run.ended && !run.canStop && run.sending.isEmpty() && run.failedReason.isEmpty()) stringResource(R.string.attached_no_stop) else null,
)

/** Why something wasn't taken, by its SidecarAttachedFailed* id. */
internal fun botAttachedFailureWords(reason: String): Int = when (reason) {
    "offline", "changed" -> botLeftOpenFailureWords(reason)
    "unsure" -> R.string.attached_failed
    else -> botLeftOpenFailureWords("refused")
}

@Composable
private fun BotAttachedFoot(run: BotAttachedRun, actions: BotAttachedActions) {
    if (run.canSteer) {
        var text by rememberSaveable(run.key, run.unsentText, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(run.unsentText)) }
        BotComposer(
            value = text,
            onChange = { text = it },
            placeholder = stringResource(R.string.bot_run_placeholder),
            canSend = text.text.isNotBlank(),
            sending = run.sending == "steer",
            onSend = {
                actions.steer(run, text.text)
                text = TextFieldValue()
            },
        )
        if (run.switchTo.isNotEmpty() || run.canStop || run.sending == "stop") Spacer(Modifier.height(KitSpace.s))
    }
    if (run.switchTo.isNotEmpty()) {
        val words = if (run.switchTo == "queue") R.string.attached_switch_queue else R.string.attached_switch_now
        KitButton(KitAction(stringResource(words)) { actions.switchTo(run) }, KitWeight.Secondary, fill = true, busy = run.sending == "switch")
    }
    if (run.canStop || run.sending == "stop") {
        val words = if (run.state == "queued") R.string.attached_withdraw else R.string.bot_run_stop
        KitButton(KitAction(stringResource(words), danger = true) { actions.stop(run) }, KitWeight.Secondary, fill = true, busy = run.sending == "stop")
    }
}
