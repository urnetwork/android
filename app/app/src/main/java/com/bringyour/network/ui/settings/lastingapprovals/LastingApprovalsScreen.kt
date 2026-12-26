package com.bringyour.network.ui.settings.lastingapprovals

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.network.ui.kit.shown

internal interface LastingApprovalsActions {
    fun refresh() = Unit
    fun search(text: String) = Unit
    fun filter(groupId: String) = Unit
    fun more() = Unit
    fun moreEnded() = Unit
    // "" closes what is open
    fun select(key: String) = Unit
    // asks first: the question comes back in the snapshot
    fun askTakeBack(key: String) = Unit
    fun cancelReview() = Unit
    fun confirm(revision: String) = Unit
    fun dismissNotice() = Unit
}

/** Settings > Lasting approvals: everything the person allowed for longer than one time, and taking it back (1277). */
@Composable
internal fun LastingApprovalsScreen(viewModel: LastingApprovalsViewModel, onBack: () -> Unit) {
    val page = viewModel.approvals
    val actions = remember(page) {
        object : LastingApprovalsActions {
            override fun refresh() { page.controller?.refresh() }
            override fun search(text: String) { page.controller?.setQuery(text) }
            override fun filter(groupId: String) { page.controller?.setFilter(groupId) }
            override fun more() { page.controller?.loadMore() }
            override fun moreEnded() { page.controller?.loadMoreEnded() }
            override fun select(key: String) { page.controller?.select(key) }
            override fun askTakeBack(key: String) { page.controller?.askTakeBack(key) }
            override fun cancelReview() { page.controller?.cancelReview() }
            override fun confirm(revision: String) { page.controller?.confirm(revision) }
            override fun dismissNotice() { page.controller?.dismissNotice() }
        }
    }
    LastingApprovalsPage(page.shown(), viewModel.hostState.now(), actions, onBack)
}

/** The page from state alone: the list, the approval that is open beside or over it, and the question. */
@Composable
internal fun LastingApprovalsPage(
    ui: LastingApprovalsUi?,
    host: SidecarHostState,
    actions: LastingApprovalsActions,
    onBack: () -> Unit,
) {
    // one that ended, here or on another device, takes its page with it
    val gone = ui?.selectedGone == true
    LaunchedEffect(gone) { if (gone) actions.select("") }
    val selected = ui?.selected?.takeIf { !gone }
    KitPanes(
        detail = if (selected == null) null else ({ LastingApprovalFrame(selected, actions) }),
        onCloseDetail = { actions.select("") },
        list = { LastingApprovalsFrame(ui, host, actions, onBack) },
    )
    ui?.review?.let { review ->
        KitConfirm(
            title = stringResource(R.string.approvals_lasting_ask),
            body = lastingWhat(review.approval) + "\n" + lastingConsequence(review.approval),
            confirm = KitAction(stringResource(R.string.approvals_lasting_take_back), danger = true) { actions.confirm(review.revision) },
            onDismiss = actions::cancelReview,
        )
    }
}

@Composable
internal fun LastingApprovalsFrame(
    ui: LastingApprovalsUi?,
    host: SidecarHostState,
    actions: LastingApprovalsActions,
    onBack: () -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.approvals_lasting_empty),
        failed = stringResource(R.string.approvals_failed),
    )
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.query.orEmpty())) }
    KitSearchAgain(ui?.query?.takeIf { ui.large }, { query.text }, actions::search)
    val folds = rememberKitFolds((ui?.count ?: 0).toInt())
    val text = lastingText(ui)
    val selectedKey = ui?.selected?.key
    // the open approval's own page says what came of its Take back
    val notice = ui?.notice?.takeIf { it.approval == null || it.approval.key != selectedKey }?.let { notice ->
        listOfNotNull(notice.approval?.let { lastingWhat(it) }, lastingOutcome(notice.outcomeId, notice.approval)).joinToString("\n")
    }
    KitScreen(title = stringResource(R.string.approvals_lasting_title), onBack = onBack) {
        KitColumn {
            note(text.note, "note")
            if (notice != null) {
                block("notice") {
                    KitMessage(notice, action = KitAction(text.gotIt, onClick = actions::dismissNotice), inCard = true)
                }
            }
            if (ui?.someUnread == true) {
                block("unread") { KitMessage(text.someUnread, action = KitAction(text.retry, onClick = actions::refresh), inCard = true) }
            }
            if (ui?.large == true) {
                block("search") {
                    KitSearch(query, { query = it; actions.search(it.text) }, text.search)
                }
                block("filters") {
                    KitFilters(
                        options = ui.groups.map { KitOption(it.id, text.groups[it.id].orEmpty() + " " + kitCount(it.count)) },
                        selected = setOf(ui.filterId),
                        onToggle = { actions.filter(if (it == ui.filterId) "" else it) },
                    )
                }
            }
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (ui == null) return@read
                val row: @Composable (LastingApproval) -> Unit = { approval ->
                    LastingRow(approval, approval.key == selectedKey) { actions.select(approval.key) }
                }
                if (ui.grouped) {
                    val byGroup = ui.approvals.groupBy { it.groupId }
                    sections(
                        ui.groups.map { KitSection(it.id, text.groups[it.id].orEmpty(), byGroup[it.id].orEmpty()) },
                        folds, key = { it.key }, selected = { it.key == selectedKey }, row = row,
                    )
                } else {
                    if (ui.matchCount == 0L && ui.query.isNotEmpty()) note(text.none, "none")
                    rows(ui.approvals, key = { it.key }, row = row)
                }
                if (ui.more) showMore("more", text.more, actions::more)
                if (ui.cut) note(text.cut, "cut")
            }
            // also where nothing stands any more
            if (ui != null && ui.ended.isNotEmpty()) {
                title(text.ended, key = "ended")
                rows(ui.ended, key = { "ended:" + it.key }) { LastingEndedRow(it) }
                if (ui.moreEnded) showMore("more-ended", text.more, actions::moreEnded)
            }
        }
    }
}

/** The list's words, read before its column is laid out. */
private class LastingText(
    val note: String,
    val gotIt: String,
    val someUnread: String,
    val retry: String,
    val search: String,
    val none: String,
    val more: String,
    val cut: String,
    val ended: String,
    val groups: Map<String, String>,
)

@Composable
private fun lastingText(ui: LastingApprovalsUi?) = LastingText(
    note = stringResource(R.string.approvals_lasting_note),
    gotIt = stringResource(R.string.got_it),
    someUnread = stringResource(R.string.approvals_lasting_some_unread),
    retry = stringResource(R.string.retry),
    search = stringResource(R.string.approvals_lasting_search),
    none = stringResource(R.string.search_none_found, pageName(ui?.query.orEmpty())),
    more = stringResource(R.string.bot_run_show_more),
    cut = stringResource(R.string.approvals_lasting_cut),
    ended = stringResource(R.string.approvals_lasting_ended),
    groups = ui?.groups.orEmpty().associate { it.id to stringResource(lastingGroupWords(it.id)) },
)

private fun KitColumnScope.showMore(key: String, label: String, onMore: () -> Unit) =
    block(key) { KitButton(KitAction(label, onClick = onMore), KitWeight.Text) }

@Composable
private fun LastingRow(approval: LastingApproval, selected: Boolean, onOpen: () -> Unit) {
    KitRow(
        title = lastingTitle(approval),
        titleLines = 2,
        supporting = lastingFacts(approval),
        end = if (approval.takingBack) KitEnd.Busy(stringResource(R.string.approvals_lasting_take_back)) else KitEnd.Go(),
        selected = selected,
        onClick = onOpen,
    )
}

@Composable
private fun LastingEndedRow(ended: LastingEnded) {
    val date = pageDate(ended.endedAtMillis, time = true)
    KitRow(
        title = lastingTitle(ended.approval),
        titleLines = 2,
        supporting = kitFacts(
            lastingUnnamedAct(ended.approval),
            lastingName(ended.approval),
            lastingSetting(ended.approval),
            ended.approval.hostName.ifEmpty { null }?.let { pageAddress(it) },
            lastingDevice(ended.approval),
            if (ended.endedOnName.isEmpty()) date else stringResource(R.string.approvals_lasting_ended_on, pageName(ended.endedOnName), date),
        ),
    )
}

/** One approval: what the person allowed, where, when and until when, and Take back. */
@Composable
internal fun LastingApprovalFrame(approval: LastingApproval, actions: LastingApprovalsActions) {
    val title = lastingTitle(approval)
    val setting = lastingSetting(approval)
    val name = lastingName(approval)?.let { kitFacts(it, setting) } ?: lastingUnnamedAct(approval) ?: setting
    val lines = listOfNotNull(lastingDevice(approval)) + lastingApproved(approval) + listOfNotNull(
        lastingUses(approval),
        lastingEnd(approval),
        if (approval.cloudComputers) stringResource(R.string.approvals_lasting_cloud) else null,
    )
    val facts = listOfNotNull(
        // the device that has the access, where the line above names the one it goes to
        approval.deviceName.takeIf { it.isNotEmpty() && approval.targetDeviceName.isNotEmpty() }
            ?.let { KitFact(stringResource(R.string.approval_field_device), pageName(it)) },
        // whose spending limit it is, else whose request it was
        approval.forAgentName.ifEmpty { approval.agentName }.ifEmpty { null }?.let { KitFact(stringResource(R.string.approval_field_agent), pageName(it)) },
    )
    val outside = if (approval.tainted) stringResource(R.string.approval_note_request_read_outside) else null
    val outcome = if (approval.outcomeId.isEmpty()) null else lastingOutcome(approval.outcomeId, approval)
    val takeBack = stringResource(R.string.approvals_lasting_take_back)
    // the words of a refusal can be those of the block: once is enough
    val blocked = if (approval.canTakeBack || approval.takingBack || approval.blockedId.isEmpty()) null else lastingBlocked(approval).takeIf { it != outcome }
    KitScreen(title = title, onBack = { actions.select("") }) {
        KitColumn {
            group("approval") {
                if (name != null) {
                    KitRow(title = name, titleLines = KIT_WHOLE, supporting = approval.hostName.ifEmpty { null }?.let { pageAddress(it) })
                }
                lines.forEach { KitRow(title = it, titleLines = KIT_WHOLE) }
                if (facts.isNotEmpty()) KitFacts(facts)
            }
            if (outside != null) note(outside, "outside", KitTone.Caution)
            if (outcome != null) block("outcome") { KitMessage(outcome, inCard = true) }
            if (approval.canTakeBack || approval.takingBack) {
                block("take-back") {
                    KitButton(
                        KitAction(takeBack, danger = true, enabled = !approval.takingBack) { actions.askTakeBack(approval.key) },
                        KitWeight.Secondary,
                        busy = approval.takingBack,
                    )
                }
            }
            if (blocked != null) note(blocked, "blocked")
        }
    }
}

/** Where and when the yes was given; or that nobody asked, where the person set it up. */
@Composable
private fun lastingApproved(approval: LastingApproval): List<String> {
    if (approval.approvedAtMillis == 0L) return listOf(stringResource(R.string.approvals_lasting_no_record))
    val date = pageDate(approval.approvedAtMillis, time = true)
    val where = when {
        approval.approvedOnName.isEmpty() -> null
        approval.ownKey -> stringResource(R.string.approvals_lasting_own_key, pageName(approval.approvedOnName))
        else -> stringResource(R.string.approvals_lasting_on, pageName(approval.approvedOnName))
    }
    return listOfNotNull(kitFacts(where, date))
}
