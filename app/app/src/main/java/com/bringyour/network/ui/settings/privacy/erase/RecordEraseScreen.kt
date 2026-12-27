package com.bringyour.network.ui.settings.privacy.erase

import androidx.activity.compose.BackHandler
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.storage.storageSize
import com.bringyour.network.ui.bot.sessions.botPage
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.storageWords
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** What the page asks for. Only [erase] erases, and only the person's tap on its button calls it. */
internal interface RecordEraseActions {
    fun refresh() = Unit
    fun setQuery(text: String) = Unit
    fun searchAgain() = Unit
    fun choose(key: String) = Unit
    fun chooseScope(scopeId: String) = Unit
    fun setHelpers(on: Boolean) = Unit
    fun takeSession() = Unit
    fun takeTeam() = Unit
    fun erase(revision: Long) = Unit
    fun retry() = Unit
    fun back() = Unit
}

/** Privacy's page that erases from the record, which a session's and a message's menu open too. */
internal fun NavGraphBuilder.recordEraseScreen(navController: NavHostController) {
    botPage<RecordEraseRoute> { RecordEraseScreen(hiltViewModel()) { navController.popBackStack() } }
}

@Composable
internal fun RecordEraseScreen(viewModel: RecordEraseViewModel, onBack: () -> Unit) {
    val host by viewModel.hostState.collectAsState()
    // of the controller whose plan is drawn, so that a yes reaches no other
    val controller = viewModel.page.controller
    val actions = remember(controller) {
        object : RecordEraseActions {
            override fun refresh() { controller?.refresh() }
            override fun setQuery(text: String) { controller?.setQuery(text) }
            override fun searchAgain() { controller?.searchAgain() }
            override fun choose(key: String) { controller?.choose(key) }
            override fun chooseScope(scopeId: String) { controller?.chooseScope(scopeId) }
            override fun setHelpers(on: Boolean) { controller?.setHelpers(on) }
            override fun takeSession() { controller?.takeSession() }
            override fun takeTeam() { controller?.takeTeam() }
            override fun erase(revision: Long) { controller?.erase(revision) }
            override fun retry() { controller?.retry() }
            override fun back() { controller?.back() }
        }
    }
    RecordErasePage(viewModel.page.shown(), host, viewModel.route.isForOne, actions, onBack)
}

/** The page from state alone. With [isForOne] it was opened for one thing, and the way back leaves it. */
@Composable
internal fun RecordErasePage(ui: RecordEraseUi?, host: SidecarHostState, isForOne: Boolean, actions: RecordEraseActions, onBack: () -> Unit) {
    // an erasure goes on without its page, so that can be left too
    val leaves = isForOne || ui == null || ui.step in LEAVES
    BackHandler(enabled = !leaves, onBack = actions::back)
    val text = eraseText()
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = stringResource(R.string.record_erase_empty), failed = stringResource(R.string.record_erase_error_failed))
    KitScreen(title = eraseTitle(ui), onBack = if (leaves) onBack else actions::back) {
        KitColumn {
            when {
                ui == null -> read(read.shown, words, onRetry = actions::refresh) {}
                ui.step == Sdk.SidecarRecordEraseStepFind -> find(ui, words, text, actions)
                ui.step == Sdk.SidecarRecordEraseStepPlanning -> {
                    block("counting") { Working(text.counting) }
                    ui.plan?.let { planned(it, counting = true, text, actions) }
                }
                ui.step == Sdk.SidecarRecordEraseStepReview -> ui.plan?.let { review(ui, it, text, actions) }
                ui.step == Sdk.SidecarRecordEraseStepErasing -> block("erasing") { Working(text.working) }
                ui.step == Sdk.SidecarRecordEraseStepChecking -> block("checking") { Working(text.checking) }
                else -> block("end") { End(ui, actions) }
            }
        }
    }
}

private val LEAVES = setOf(Sdk.SidecarRecordEraseStepFind, Sdk.SidecarRecordEraseStepErasing, Sdk.SidecarRecordEraseStepChecking)

/** The question while it is asked, else the page's name. Never the session's own name: a title can be read where the page isn't. */
@Composable
internal fun eraseTitle(ui: RecordEraseUi?): String = stringResource(
    when (ui?.plan?.subject.takeIf { ui?.step == Sdk.SidecarRecordEraseStepReview || ui?.step == Sdk.SidecarRecordEraseStepPlanning }) {
        Sdk.SidecarRecordEraseSession -> R.string.record_erase_session_title
        Sdk.SidecarRecordEraseMessage -> R.string.record_erase_message_title
        Sdk.SidecarRecordEraseEntry -> R.string.record_erase_entry_title
        else -> R.string.record_erase_title
    },
)

/** The words that the column needs before it is laid out. */
private class EraseText(val line: String, val counting: String, val working: String, val checking: String, val noMatch: String, val team: String, val whole: String, val undone: String)

@Composable
private fun eraseText() = EraseText(
    line = stringResource(R.string.record_erase_line),
    counting = stringResource(R.string.record_erase_counting),
    working = stringResource(R.string.record_erase_working),
    checking = stringResource(R.string.record_erase_checking),
    noMatch = stringResource(R.string.record_erase_no_match),
    team = stringResource(R.string.record_erase_team_line),
    whole = stringResource(R.string.record_erase_message_whole),
    undone = stringResource(R.string.record_erase_undone),
)

private fun KitColumnScope.find(ui: RecordEraseUi, words: KitReadWords, text: EraseText, actions: RecordEraseActions) {
    note(text.line, "line")
    val body = ui.read.shown.body
    val isRead = body == KitBody.Content || body == KitBody.Empty
    val searches = ui.search == Sdk.SidecarSessionSearchRunning
    if (isRead) {
        block("search") {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                Box(contentAlignment = Alignment.CenterEnd) {
                    KitListSearch(ui.query, stringResource(R.string.record_erase_search), actions::setQuery)
                    // before the field's own way to clear it
                    if (searches) KitSpinner(stringResource(R.string.record_erase_search), Modifier.padding(end = KitSpace.target))
                }
                when (ui.search) {
                    Sdk.SidecarSessionSearchPartial -> KitNote(stringResource(R.string.record_erase_search_partial))
                    Sdk.SidecarSessionSearchFailed, Sdk.SidecarSessionSearchUnavailable ->
                        KitStaleLine(stringResource(R.string.record_erase_search_failed), onRetry = actions::searchAgain)
                }
            }
        }
    }
    if (isRead && ui.rows.isEmpty() && ui.query.isNotEmpty()) {
        if (!searches) note(text.noMatch, "no-match")
        return
    }
    // an entry's id finds it where no session is listed too
    val shown = if (ui.rows.isEmpty()) ui.read.shown else ui.read.shown.copy(body = KitBody.Content)
    read(shown, words, onRetry = actions::refresh, skeletonRows = 5) {
        rows(ui.rows, { "row:" + it.key }) { row -> KitRow(eraseRowTitle(row), supporting = eraseRowFacts(row), end = KitEnd.Go(), onClick = { actions.choose(row.key) }) }
        if (0 < ui.moreCount) block("more") { KitNote(counted(R.plurals.record_erase_more, ui.moreCount)) }
    }
}

@Composable
internal fun eraseRowTitle(row: RecordEraseRow): String =
    if (row.isEntry) stringResource(R.string.record_erase_entry, pageAddress(row.key)) else eraseLabel(row.label) ?: stringResource(R.string.record_erase_session_unnamed)

@Composable
internal fun eraseRowFacts(row: RecordEraseRow): String? = kitFacts(
    pageName(row.deviceName),
    if (row.lastMillis == 0L) null else pageTime(row.lastMillis),
    if (row.byteCount == 0L) null else storageSize(row.byteCount),
    if (row.helper) stringResource(R.string.record_erase_helper) else null,
    if (row.inUse) stringResource(R.string.record_erase_in_use) else null,
)

private val BREAKS = Regex("[\\s\\p{Cntrl}\\u2028\\u2029]+")

/** A session's name, a person's or a model's text, on one line and in its own direction. Null for none. */
internal fun eraseLabel(label: String): String? = label.replace(BREAKS, " ").trim().ifEmpty { null }?.let(::pageName)

private fun KitColumnScope.review(ui: RecordEraseUi, plan: RecordErasePlan, text: EraseText, actions: RecordEraseActions) {
    planned(plan, counting = false, text, actions)
    // after all of what goes and stays
    block("erase") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
            KitNote(text.undone)
            if (ui.canErase) {
                // one yes for one count: a second tap isn't another
                var said by remember(plan) { mutableStateOf(false) }
                KitButton(
                    KitAction(stringResource(R.string.record_erase_yes), danger = true, enabled = !said) {
                        if (!said) {
                            said = true
                            actions.erase(plan.revision)
                        }
                    },
                    KitWeight.Primary,
                    fill = true,
                )
            }
        }
    }
}

/** What goes and what stays. While it is [counting] it is the count before, and what is chosen can be changed still. */
private fun KitColumnScope.planned(plan: RecordErasePlan, counting: Boolean, text: EraseText, actions: RecordEraseActions) {
    val dim = if (counting) Modifier.alpha(DIM) else Modifier
    val label = eraseLabel(plan.label)
    if (label != null || plan.deviceName.isNotEmpty() || plan.lastMillis != 0L) {
        block("what") {
            KitNote(kitFacts(label, pageName(plan.deviceName), if (plan.lastMillis == 0L) null else pageTime(plan.lastMillis)).orEmpty(), dim)
        }
    }
    if (plan.team) note(text.team, "team")
    if (plan.subject == Sdk.SidecarRecordEraseMessage) note(text.whole, "whole")
    if (plan.canChooseScope) {
        block("scope") {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                KitSectionTitle(stringResource(R.string.record_erase_scope))
                KitGroup {
                    eraseScopes.forEach { (id, words) ->
                        KitRow(stringResource(words), titleLines = KIT_WHOLE, end = KitEnd.Choice(id == plan.scopeId), onClick = { actions.chooseScope(id) })
                    }
                }
            }
        }
    }
    if (0 < plan.helperCount) {
        group("helpers") { KitRow(counted(R.plurals.record_erase_helpers, plan.helperCount), end = KitEnd.Switch(plan.withHelpers, actions::setHelpers)) }
    }
    block("goes") {
        Column(dim, verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitSectionTitle(stringResource(R.string.record_erase_goes))
            Lines(plan.goes, eraseGoes)
            if (0 < plan.othersCount) KitNote(counted(R.plurals.record_erase_others, plan.othersCount), tone = KitTone.Caution)
            if (0 < plan.beforeCount) KitNote(counted(R.plurals.record_erase_before, plan.beforeCount))
        }
    }
    block("stays") {
        Column(dim, verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitSectionTitle(stringResource(R.string.record_erase_stays))
            Lines(plan.stays, eraseStays)
        }
    }
    if (!counting && (plan.canTakeSession || plan.canTakeTeam)) {
        block("others") {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                if (plan.canTakeSession) KitButton(KitAction(stringResource(R.string.record_erase_take_session), onClick = actions::takeSession), KitWeight.Secondary, fill = true)
                if (plan.canTakeTeam) KitButton(KitAction(stringResource(R.string.record_erase_take_team), onClick = actions::takeTeam), KitWeight.Secondary, fill = true)
            }
        }
    }
}

private const val DIM = 0.5f

@Composable
private fun Lines(lines: List<RecordEraseLine>, words: Map<String, EraseWords>) = KitGroup {
    lines.forEach { line -> words[line.id]?.let { KitRow(it.of(line.count), titleLines = KIT_WHOLE) } }
}

/** What a line says: with how many it is about, or without. */
internal class EraseWords(@param:StringRes val plain: Int = 0, @param:PluralsRes val counted: Int = 0) {
    @Composable
    fun of(count: Long): String = if (counted == 0) stringResource(plain) else counted(counted, count)
}

@Composable
private fun counted(@PluralsRes id: Int, count: Long): String {
    val shown = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return pluralStringResource(id, shown, shown)
}

internal val eraseScopes: List<Pair<String, Int>> = listOf(
    Sdk.SidecarRecordEraseScopeAll to R.string.record_erase_scope_all,
    Sdk.SidecarRecordEraseScopeContext to R.string.record_erase_scope_context,
    Sdk.SidecarRecordEraseScopeFiles to R.string.record_erase_scope_blobs,
)

internal val eraseGoes: Map<String, EraseWords> = mapOf(
    Sdk.SidecarRecordEraseGoesMessages to EraseWords(counted = R.plurals.record_erase_goes_messages),
    Sdk.SidecarRecordEraseGoesFiles to EraseWords(counted = R.plurals.record_erase_goes_files),
    Sdk.SidecarRecordEraseGoesTools to EraseWords(counted = R.plurals.record_erase_goes_tools),
    Sdk.SidecarRecordEraseGoesModels to EraseWords(counted = R.plurals.record_erase_goes_models),
    Sdk.SidecarRecordEraseGoesOther to EraseWords(counted = R.plurals.record_erase_goes_other),
)

internal val eraseStays: Map<String, EraseWords> = mapOf(
    Sdk.SidecarRecordEraseStaysRest to EraseWords(R.string.record_erase_stays_rest),
    Sdk.SidecarRecordEraseStaysRuns to EraseWords(counted = R.plurals.record_erase_stays_runs),
    Sdk.SidecarRecordEraseStaysHelpers to EraseWords(counted = R.plurals.record_erase_stays_helpers),
    Sdk.SidecarRecordEraseStaysShared to EraseWords(counted = R.plurals.record_erase_stays_shared),
    Sdk.SidecarRecordEraseStaysCalls to EraseWords(counted = R.plurals.record_erase_stays_calls),
    Sdk.SidecarRecordEraseStaysSearch to EraseWords(counted = R.plurals.record_erase_stays_search),
    Sdk.SidecarRecordEraseStaysOpen to EraseWords(R.string.record_erase_stays_open),
    Sdk.SidecarRecordEraseStaysUnsent to EraseWords(R.string.record_erase_stays_unsent),
    Sdk.SidecarRecordEraseStaysTeam to EraseWords(R.string.record_erase_stays_team),
    Sdk.SidecarRecordEraseStaysAuthor to EraseWords(R.string.record_erase_stays_author),
    Sdk.SidecarRecordEraseStaysMemory to EraseWords(R.string.record_erase_stays_memory),
    Sdk.SidecarRecordEraseStaysWords to EraseWords(R.string.record_erase_stays_words),
    Sdk.SidecarRecordEraseStaysCopies to EraseWords(R.string.record_erase_stays_copies),
    Sdk.SidecarRecordEraseStaysFacts to EraseWords(R.string.record_erase_stays_facts),
)

internal val eraseErrors: Map<String, Int> = mapOf(
    Sdk.SidecarRecordEraseErrorOffline to R.string.record_erase_error_offline,
    Sdk.SidecarRecordEraseErrorNotAdmin to R.string.record_erase_error_not_admin,
    Sdk.SidecarRecordEraseErrorNotConfirmed to R.string.record_erase_error_not_confirmed,
    Sdk.SidecarRecordEraseErrorMissing to R.string.record_erase_error_missing,
    Sdk.SidecarRecordEraseErrorGone to R.string.record_erase_error_gone,
    Sdk.SidecarRecordEraseErrorForever to R.string.record_erase_error_forever,
    Sdk.SidecarRecordEraseErrorTooLarge to R.string.record_erase_error_too_large,
    Sdk.SidecarRecordEraseErrorIndex to R.string.record_erase_error_index_unavailable,
    Sdk.SidecarRecordEraseErrorFailed to R.string.record_erase_error_failed,
)

/** Why, null for nothing to say. One that this build doesn't know went wrong. */
@Composable
internal fun eraseError(errorId: String): String? =
    if (errorId.isEmpty()) null else eraseErrors[errorId]?.let { stringResource(it) } ?: storageWords(errorId) ?: stringResource(R.string.record_erase_error_failed)

@Composable
private fun Working(words: String) = Row(
    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(KitSpace.m),
) {
    KitSpinner(words)
    KitText(words, KitType.body, TextPrimary)
}

/** What came of it, by the step alone, and what can be done after it. */
@Composable
private fun End(ui: RecordEraseUi, actions: RecordEraseActions) = Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        eraseEnd(ui).forEach { KitText(it, KitType.body, TextPrimary) }
    }
    when (ui.step) {
        Sdk.SidecarRecordEraseStepDone -> if (ui.plan?.canTakeTeam == true) {
            KitButton(KitAction(stringResource(R.string.record_erase_take_team), onClick = actions::takeTeam), KitWeight.Secondary, fill = true)
        }
        Sdk.SidecarRecordEraseStepGoesOn -> Unit
        // neither erases anything: it counts anew, or looks again what became of it
        else -> if (ui.canRetry) {
            val again = if (ui.step == Sdk.SidecarRecordEraseStepUnsure) R.string.waiting_look_again else R.string.retry
            KitButton(KitAction(stringResource(again), onClick = actions::retry), KitWeight.Secondary, fill = true)
        }
    }
}

/** The sentences of a step that ended, in their order. A step that this build doesn't know says that it isn't known what was erased. */
@Composable
internal fun eraseEnd(ui: RecordEraseUi): List<String> {
    val erased = counted(R.plurals.record_erase_done, ui.erasedCount)
    val pending = counted(R.plurals.record_erase_goes_on, ui.pendingCount)
    val error = eraseError(ui.errorId)
    return when (ui.step) {
        Sdk.SidecarRecordEraseStepRefused -> listOf(error ?: stringResource(R.string.record_erase_error_failed))
        Sdk.SidecarRecordEraseStepDone -> listOf(erased)
        Sdk.SidecarRecordEraseStepGoesOn -> listOf(pending)
        Sdk.SidecarRecordEraseStepPartial -> listOfNotNull(
            stringResource(R.string.record_erase_partial),
            erased.takeIf { 0 < ui.erasedCount },
            pending.takeIf { 0 < ui.pendingCount },
            if (0 < ui.leftCount) counted(R.plurals.record_erase_left, ui.leftCount) else null,
            error,
        )
        Sdk.SidecarRecordEraseStepFailed -> listOfNotNull(stringResource(R.string.record_erase_failed), error)
        else -> listOfNotNull(stringResource(R.string.record_erase_unsure), error)
    }
}
