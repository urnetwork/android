package com.bringyour.network.ui.bot.leftopen

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.bot.run.BotRunIndicator
import com.bringyour.network.ui.bot.run.withReason
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChip
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageHostAction
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageStale
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** Where an item that is decided on its own page opens. Null where this device can't. */
internal class BotLeftOpenPages(
    // what the redactor asks (T38)
    val privacy: (() -> Unit)? = null,
    // a draft in the editor
    val editor: ((BotLeftOpenItem) -> Unit)? = null,
)

/**
 * T35 (DESIGN-UI T35) over [viewModel], with an item, and the review of its
 * Finish (T36), Drop (T37) or Restore, in the pane beside it. [aside] stands
 * over the list: what else waits on the person.
 */
@Composable
internal fun BotLeftOpenPage(
    viewModel: BotLeftOpenViewModel,
    pages: BotLeftOpenPages,
    onBack: () -> Unit,
    aside: (@Composable () -> Unit)? = null,
) {
    val ui = viewModel.sidecar.shown()
    val host by viewModel.host.collectAsStateWithLifecycle()
    val actions = viewModel.actions
    val holder = viewModel.sidecar.holder
    LifecycleResumeEffect(holder) {
        actions.setLooking(true)
        onPauseOrDispose { actions.setLooking(false) }
    }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.query.orEmpty())) }
    // a new controller is told again what the page holds
    LaunchedEffect(holder) { if (query.text.isNotEmpty()) actions.search("", query.text) }
    BotLeftOpenPanes(
        ui = ui,
        host = host.takeIf { ui == null },
        query = query,
        actions = actions,
        pages = pages,
        onQuery = {
            query = it
            actions.search(ui?.groupKey.orEmpty(), it.text)
        },
        onBack = onBack,
        aside = aside,
    )
}

/** T35 to T37 drawn from state alone. */
@Composable
internal fun BotLeftOpenPanes(
    ui: BotLeftOpenUi?,
    host: SidecarHostState?,
    query: TextFieldValue,
    actions: BotLeftOpenActions,
    pages: BotLeftOpenPages,
    onQuery: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
    aside: (@Composable () -> Unit)? = null,
) {
    val review = ui?.review
    val item = ui?.item
    val detail: (@Composable () -> Unit)? = when {
        ui == null -> null
        review != null -> ({ BotLeftOpenReviewFrame(review, actions) })
        item != null || ui.opening || ui.gone -> ({ BotLeftOpenItemFrame(item, ui.opening, ui.shown, actions, pages) })
        else -> null
    }
    KitPanes(detail = detail, onCloseDetail = actions::back) {
        BotLeftOpenFrame(ui, host, query, actions, onQuery, onBack, aside)
    }
}

@Composable
private fun BotLeftOpenFrame(
    ui: BotLeftOpenUi?,
    host: SidecarHostState?,
    query: TextFieldValue,
    actions: BotLeftOpenActions,
    onQuery: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
    aside: (@Composable () -> Unit)?,
) {
    val unavailable = stringResource(if (host != null) sidecarStateWords(host).lineId else R.string.sidecar_state_unavailable)
    val words = KitReadWords(
        empty = stringResource(R.string.bot_thr_zero),
        failed = stringResource(R.string.something_went_wrong),
        unavailable = unavailable,
        notAllowed = unavailable,
        stale = ui?.let { pageStale(it.shown, it.updatedAtMillis) },
        unavailableAction = host?.let { pageHostAction(it) },
    )
    val shown = if (host != null) pageReadOf(host).shown else ui?.let(::botLeftOpenShown) ?: KitShown(KitBody.Skeleton)
    val titles = ui?.groups.orEmpty().associate { group ->
        group.key to stringResource(R.string.bot_sessions_group_count, botLeftOpenGroupName(group), group.rowCount)
    }
    val searchLabel = stringResource(R.string.bot_thr_search)
    val noMatch = stringResource(R.string.bot_agents_no_match)
    val finishAll = stringResource(R.string.bot_thr_all)
    val outcome = ui?.outcome?.let { botLeftOpenOutcomeWords(it) }
    val narrowed = ui != null && (ui.query.isNotEmpty() || ui.groupKey.isNotEmpty())
    // a batch takes a whole group, so it is offered only while all of it is listed; one group's is the page's own
    val batches = if (ui == null || narrowed) emptyList() else ui.groups.filter { it.canDropAll || 1 < it.finishCount && it.finishCount < ui.finishCount }
    KitScreen(
        title = stringResource(R.string.bot_thr_title),
        onBack = onBack,
        foot = if (host != null || ui == null || narrowed || ui.finishCount < 2) null else {
            {
                val label = stringResource(R.string.bot_sessions_group_count, finishAll, ui.finishCount)
                KitButton(KitAction(label, onClick = { actions.finishAll("") }), KitWeight.Secondary, fill = true)
            }
        },
    ) {
        KitWindowList(
            window = ui?.window.takeIf { host == null && shown.body == KitBody.Content } ?: KitWindow(emptyList(), KitNewest.First),
            failed = words.failed,
            onOlder = actions::loadOlder,
            onNewer = actions::loadNewer,
            onFollowing = actions::setAtNewest,
            groupTitle = { titles[it].orEmpty() },
            head = {
                if (outcome != null) block("outcome") { KitNote(outcome, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                if (aside != null && !narrowed) block("aside") { aside() }
                if (ui != null && shown.body == KitBody.Content) {
                    if (ui.canSearch) {
                        block("search") { KitSearch(query, onQuery, searchLabel) }
                        block("groups") {
                            KitFilters(
                                ui.groups.map { KitOption(it.key, titles[it.key].orEmpty()) },
                                setOf(ui.groupKey),
                                onToggle = { actions.search(if (it == ui.groupKey) "" else it, query.text) },
                            )
                        }
                    }
                    if (ui.noMatch) block("none") { KitMessage(noMatch) }
                    if (batches.isNotEmpty()) group("batches") { batches.forEach { BotLeftOpenBatchRow(it, actions) } }
                }
                read(shown, words, onRetry = actions::retry, skeletonRows = 5) {}
            },
        ) { row -> BotLeftOpenListRow(row, selected = row.key == ui?.item?.row?.key, onClick = { actions.openItem(row.key) }) }
    }
}

/** What can be done with a whole group at once, which is reviewed first. */
@Composable
private fun BotLeftOpenBatchRow(group: BotLeftOpenGroup, actions: BotLeftOpenActions) {
    val action = if (group.canDropAll) {
        KitAction(stringResource(R.string.bot_thr_drop), onClick = { actions.dropAll(group.key) })
    } else {
        KitAction(stringResource(R.string.bot_thr_all), onClick = { actions.finishAll(group.key) })
    }
    val count = if (group.canDropAll) group.rowCount else group.finishCount
    KitRow(
        title = stringResource(R.string.bot_sessions_group_count, botLeftOpenGroupName(group), count),
        end = KitEnd.Act(action),
    )
}

@Composable
private fun botLeftOpenGroupName(group: BotLeftOpenGroup): String = when (group.kind) {
    "waiting" -> stringResource(R.string.bot_thr_waiting)
    "others" -> stringResource(R.string.bot_thr_others)
    "closed" -> stringResource(R.string.bot_thr_closed)
    "dropped" -> stringResource(R.string.bot_thr_dropped)
    "backlog" -> stringResource(R.string.bot_thr_backlog, group.repository)
    else -> group.repository.ifEmpty { stringResource(R.string.plan_other) }
}

/** One item: its words, where it is, and since when it waits on the person. */
@Composable
private fun BotLeftOpenListRow(row: BotLeftOpenRow, selected: Boolean, onClick: () -> Unit) {
    KitRow(
        title = row.title,
        // a question or a problem is what the person has to answer
        titleLines = if (row.kind == "work") 0 else 2,
        selected = selected,
        supporting = withReason(kitFacts(
            stringResource(R.string.bot_thr_untrusted).takeIf { row.untrusted },
            botLeftOpenState(row),
            if (row.kind == "problem") pluralStringResource(R.plurals.bot_thr_run_reports, row.runCount, row.runCount) else null,
            row.branch,
            row.deviceName,
            row.fromName,
        ).orEmpty(), botLeftOpenDropLine(row)?.let { stringResource(it) }),
        end = when {
            row.amber && 0 < row.sinceMillis -> KitEnd.Go(pageTime(row.sinceMillis), KitDot.Caution)
            0 < row.closedMillis -> KitEnd.Go(pageTime(row.closedMillis))
            0 < row.sinceMillis -> KitEnd.Go(pageTime(row.sinceMillis))
            else -> KitEnd.Go()
        },
        onClick = onClick,
    )
}

/** What it is besides open; null for that. */
@Composable
private fun botLeftOpenState(row: BotLeftOpenRow): String? = when (row.state) {
    "finishing" -> stringResource(R.string.bot_thr_finishing)
    "gone" -> stringResource(R.string.bot_thr_lost)
    else -> null
}

/** What became of an action that the person dropped: taken back, too late, or not confirmed by its device yet. Null for another item. */
@StringRes
internal fun botLeftOpenDropLine(row: BotLeftOpenRow): Int? = when {
    row.dropUnconfirmed -> R.string.bot_thr_drop_unconfirmed
    row.closedBy == "taken_back" -> R.string.bot_thr_drop_taken
    row.closedBy == "started" -> R.string.bot_thr_drop_late
    else -> null
}

/** One item whole, and what can be done with it. */
@Composable
internal fun BotLeftOpenItemFrame(
    item: BotLeftOpenItem?,
    opening: Boolean,
    listShown: KitShown,
    actions: BotLeftOpenActions,
    pages: BotLeftOpenPages,
) {
    val row = item?.row
    val runsTitle = pluralStringResource(R.plurals.bot_thr_run_reports, row?.runCount ?: 0, row?.runCount ?: 0)
    KitScreen(
        title = stringResource(R.string.bot_thr_title),
        onBack = actions::back,
        foot = if (item == null || !hasActions(item.row, pages)) null else {
            { BotLeftOpenItemActions(item, actions, pages) }
        },
    ) {
        KitColumn {
            if (item == null || row == null) {
                block("none") {
                    when {
                        opening && listShown.body == KitBody.Failed -> KitMessage(
                            stringResource(R.string.something_went_wrong),
                            action = KitAction(stringResource(R.string.retry), onClick = actions::retry),
                        )
                        opening -> KitSkeleton(4)
                        else -> KitMessage(stringResource(R.string.bot_thr_gone))
                    }
                }
                return@KitColumn
            }
            if (row.untrusted) block("untrusted") { KitChip(stringResource(R.string.bot_thr_untrusted), KitTone.Caution) }
            block("title") { SelectionContainer { Text(row.title, style = KitType.heading, color = TextPrimary) } }
            botLeftOpenDropLine(row)?.let { line -> block("drop") { KitMessage(stringResource(line), inCard = true) } }
            group("facts") { KitFacts(botLeftOpenFacts(item)) }
            if (!hasActions(row, pages) && row.closedMillis <= 0) {
                block("held") { KitMessage(stringResource(R.string.sidecar_state_unavailable), inCard = true) }
            }
            if (row.kind == "problem" && item.runIds.isNotEmpty()) {
                title(runsTitle, key = "runs:title")
                rows(item.runIds.distinct(), key = { "run:$it" }) { KitRow(title = it) }
            }
            rows(item.paths.distinct(), key = { "path:$it" }) { KitRow(title = it, titleStyle = KitType.command) }
        }
    }
}

@Composable
private fun botLeftOpenFacts(item: BotLeftOpenItem): List<KitFact> = buildList {
    val row = item.row
    fun add(label: String, value: String?) {
        if (!value.isNullOrBlank()) add(KitFact(label, value))
    }
    add(stringResource(R.string.bot_thr_why), item.why)
    add(stringResource(R.string.next), kitFacts(botLeftOpenState(row), item.next))
    add(stringResource(R.string.bot_thr_goes_on), item.standing)
    add(stringResource(R.string.bot_agents_closed), if (0 < row.closedMillis) kitFacts(item.closed, pageTime(row.closedMillis)) else null)
    if (row.canRestore) add(stringResource(R.string.bot_thr_restore), stringResource(R.string.bot_thr_until, dateOf(row.restoreUntilMillis)))
    add(stringResource(R.string.programs_repository), row.repository)
    add(stringResource(R.string.templates_branch), row.branch)
    add(stringResource(R.string.bot_thr_folder), item.worktree)
    add(stringResource(R.string.device), row.deviceName)
    add(stringResource(R.string.bot_sessions_switch_from), row.fromName)
    if (0 < row.sinceMillis) {
        add(KitFact(stringResource(R.string.bot_thr_waiting), pageTime(row.sinceMillis), if (row.amber) KitTone.Caution else null))
    }
}

/** A day, for how long a thing is kept: "21 Jan". */
@Composable
internal fun dateOf(millis: Long): String =
    DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)

private fun hasActions(row: BotLeftOpenRow, pages: BotLeftOpenPages): Boolean = row.canFinish || row.canDrop || row.canRestore ||
    row.pageId == "privacy" && pages.privacy != null || row.pageId == "editor" && pages.editor != null

@Composable
private fun BotLeftOpenItemActions(item: BotLeftOpenItem, actions: BotLeftOpenActions, pages: BotLeftOpenPages) {
    val row = item.row
    val open = when {
        row.pageId == "privacy" && pages.privacy != null -> KitAction(stringResource(R.string.bot_thr_privacy), onClick = pages.privacy)
        row.pageId == "editor" && pages.editor != null -> KitAction(stringResource(R.string.bot_thr_editor), onClick = { pages.editor.invoke(item) })
        row.canRestore -> KitAction(stringResource(R.string.bot_thr_restore), onClick = { actions.restore(row) })
        row.canFinish -> KitAction(stringResource(botLeftOpenFinish(row.kind)), onClick = { actions.finish(row) })
        else -> null
    }
    val drop = if (row.canDrop) KitAction(stringResource(R.string.bot_thr_drop), onClick = { actions.drop(row) }) else null
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (row.canRecommend) {
            KitButton(KitAction(stringResource(R.string.bot_thr_recommended), onClick = { actions.finishRecommended(row) }), KitWeight.Secondary, fill = true)
        }
        when {
            open != null && drop != null -> KitButtonPair(
                secondary = { KitButton(drop, KitWeight.Secondary, fill = true) },
                primary = { KitButton(open, KitWeight.Primary, fill = true) },
            )
            open != null -> KitButton(open, KitWeight.Primary, fill = true)
            drop != null -> KitButton(drop, KitWeight.Secondary, fill = true)
        }
    }
}

/** What finishing an item of a kind is called: a question is answered, a problem is fixed. */
@StringRes
internal fun botLeftOpenFinish(kind: String): Int = when (kind) {
    "problem" -> R.string.bot_thr_fixed
    "question" -> R.string.bot_thr_reply
    else -> R.string.bot_thr_finish
}

/** What came of a decision whose review closed. */
@Composable
internal fun botLeftOpenOutcomeWords(outcome: BotLeftOpenOutcome): String = if (outcome.outcomeId == "done") {
    stringResource(
        when (outcome.verb) {
            "drop" -> R.string.bot_thr_done_drop
            "restore" -> R.string.bot_thr_done_restore
            else -> R.string.bot_thr_done_finish
        },
        outcome.title,
    )
} else {
    kitFacts(outcome.title, stringResource(botLeftOpenFailureWords(outcome.outcomeId))).orEmpty()
}

/** Why a decision wasn't made, by its SidecarLeftOpenOutcome* id. */
@StringRes
internal fun botLeftOpenFailureWords(outcomeId: String): Int = when (outcomeId) {
    "changed" -> R.string.bot_thr_changed
    "offline" -> R.string.bot_thr_offline
    "unknown" -> R.string.bot_thr_unsure
    else -> R.string.bot_thr_refused
}

/**
 * What the page of the list shows. A list with nothing on it isn't nothing left behind: folders with unsaved work have
 * their row in what else waits, and until it is known whether there are any, the page is still being read.
 */
internal fun botLeftOpenShown(ui: BotLeftOpenUi): KitShown = when {
    ui.shown.body != KitBody.Empty || ui.shown.stale != KitStale.None || ui.nothingLeft -> ui.shown
    ui.keptId == Sdk.SidecarLeftOpenKeptUnknown -> ui.shown.copy(body = KitBody.Skeleton)
    else -> ui.shown.copy(body = KitBody.Content)
}

/** T1's indicator: "2 questions · 3 unmerged · Unsaved work", or "Nothing left behind" where the sdk gives leave; null while nothing is known. */
@Composable
internal fun botLeftOpenIndicator(ui: BotLeftOpenUi?): BotRunIndicator? {
    if (ui == null) return null
    if (ui.nothingLeft) return BotRunIndicator(stringResource(R.string.bot_thr_zero), amber = ui.amber)
    val isRead = ui.shown.body == KitBody.Content || ui.shown.body == KitBody.Empty
    val kept = when (ui.keptId) {
        Sdk.SidecarLeftOpenKeptWork -> stringResource(R.string.kept_title)
        Sdk.SidecarLeftOpenKeptUnread -> stringResource(R.string.bot_thr_kept_unread)
        else -> null
    }
    if (!isRead || ui.openCount == 0) return kept?.let { BotRunIndicator(it, amber = false, onlyKept = true) }
    val open = pluralStringResource(R.plurals.bot_thr_open, ui.openCount, ui.openCount)
    val parts = kitFacts(
        if (0 < ui.questionCount) pluralStringResource(R.plurals.bot_thr_questions, ui.questionCount, ui.questionCount) else null,
        if (0 < ui.workCount) pluralStringResource(R.plurals.bot_thr_unmerged, ui.workCount, ui.workCount) else null,
        if (0 < ui.problemCount) pluralStringResource(R.plurals.bot_thr_problems, ui.problemCount, ui.problemCount) else null,
    ) ?: open
    return BotRunIndicator(kitFacts(parts, kept) ?: parts, amber = ui.amber, short = kitFacts(open, kept) ?: open)
}
