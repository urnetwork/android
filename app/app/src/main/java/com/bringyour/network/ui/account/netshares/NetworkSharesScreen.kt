package com.bringyour.network.ui.account.netshares

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.account.name.reportNameAction
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What is shared with other networks, and what they share. [targetKey] is a row of Bridge that the person came to share, or "". */
@Composable
internal fun NetworkSharesScreen(viewModel: NetworkSharesViewModel, targetKey: String, openApprovals: () -> Unit, onBack: () -> Unit) {
    val ui = viewModel.page.shown()
    // once for this page, also over a rotation and a background
    var begun by rememberSaveable { mutableStateOf(targetKey.isEmpty()) }
    val controller = viewModel.page.controller
    LaunchedEffect(controller) {
        if (!begun && controller != null) {
            begun = true
            viewModel.startShare(targetKey)
        }
    }
    NetworkSharesFrame(ui, viewModel.host.now(), viewModel, openApprovals, onBack)
}

@Composable
internal fun NetworkSharesFrame(ui: NetworkSharesUi?, host: SidecarHostState, actions: NetworkSharesActions, openApprovals: () -> Unit, onBack: () -> Unit) {
    var entering by rememberSaveable { mutableStateOf(false) }
    val draft = ui?.draft
    if (draft != null) {
        BackHandler(onBack = actions::cancelShare)
        NetworkShareDraftPage(ui, draft, actions, openApprovals)
        return
    }
    val opened = ui != null && (ui.selected != null || ui.selectedGone)
    val leave = { actions.select("") }
    BackHandler(enabled = opened, onBack = leave)
    KitPanes(
        detail = if (!opened) null else ({ NetworkSharePage(ui, actions, openApprovals, leave) }),
        onCloseDetail = leave,
    ) { NetworkSharesList(ui, host, actions, onEnter = { entering = true }, openApprovals, onBack) }
    NetworkShareSheets(ui, entering, actions, openApprovals, onEntered = { entering = false })
}

/**
 * What came of the last act, and that one waits for an approval, each where it
 * is [about] this place's share. It stands on what the person has open, which
 * may cover the list: an act that failed leaves its page as it is.
 */
private fun KitColumnScope.shareNews(ui: NetworkSharesUi?, actions: NetworkSharesActions, openApprovals: () -> Unit, about: (key: String) -> Boolean) {
    if (ui == null) return
    if (ui.outcomeId.isNotEmpty() && about(ui.outcomeKey)) block("notice") { ShareOutcome(ui.outcomeId, actions) }
    if (ui.waiting && about(ui.waitingKey)) block("approval") { ShareWaits(openApprovals) }
}

@Composable
internal fun ShareOutcome(outcomeId: String, actions: NetworkSharesActions) = KitMessage(
    stringResource(shareOutcome(outcomeId)),
    action = KitAction(stringResource(R.string.got_it), onClick = actions::dismissNotice),
    inCard = true,
)

@Composable
internal fun ShareWaits(openApprovals: () -> Unit) =
    KitAttention(stringResource(R.string.netshare_waiting_approval), listOf(KitAction(stringResource(R.string.other_device_review), onClick = openApprovals)))

/** Both directions, each only where it has any, and the two ways to begin. */
@Composable
private fun NetworkSharesList(
    ui: NetworkSharesUi?,
    host: SidecarHostState,
    actions: NetworkSharesActions,
    onEnter: () -> Unit,
    openApprovals: () -> Unit,
    onBack: () -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = stringResource(R.string.netshare_empty), failed = stringResource(R.string.load_failed))
    val given = stringResource(R.string.netshare_given)
    val taken = stringResource(R.string.netshare_taken)
    val cut = stringResource(R.string.netshare_cut)
    val blocked = ui?.blockedId?.let(::shareBlocked)?.let { stringResource(it) }
    KitScreen(title = stringResource(R.string.netshare_title), onBack = onBack) {
        KitColumn {
            // all but what the open share's page says
            shareNews(ui, actions, openApprovals) { ui?.isOpen(it) != true }
            if (blocked != null) note(blocked, key = "blocked")
            if (ui?.mayShare == true) {
                group("begin") {
                    KitRow(stringResource(R.string.netshare_share), end = KitEnd.Go(), onClick = { actions.startShare() })
                    KitRow(stringResource(R.string.netshare_enter_code), end = KitEnd.Go(), onClick = onEnter)
                }
            }
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 3, inCard = true) {
                if (ui == null) return@read
                shares(given, "given", ui.given, actions)
                shares(taken, "taken", ui.taken, actions)
                if (ui.isCut) note(cut, key = "cut")
            }
        }
    }
}

private fun KitColumnScope.shares(title: String, key: String, shares: List<NetworkShareUi>, actions: NetworkSharesActions) {
    if (shares.isEmpty()) return
    title(title, key = "title:$key")
    rows(shares, { "$key:" + it.key }) { share ->
        val name = networkName(share.networkName)
        KitRow(
            title = name,
            supporting = listOfNotNull(
                shareState(share),
                kitFacts(share.targets.take(TARGETS_NAMED).map { targetName(it) }),
                networkIdLine(share.networkId),
            ).joinToString("\n"),
            end = if (share.isActing) KitEnd.Busy(name) else KitEnd.Go(),
            onClick = { actions.select(share.key) },
        )
    }
}

// a share's row says what it is about by its first targets; its page has them all
private const val TARGETS_NAMED = 3

/** One share: where it stands, all that is in it, and what can be done with it. */
@Composable
private fun NetworkSharePage(ui: NetworkSharesUi?, actions: NetworkSharesActions, openApprovals: () -> Unit, onBack: () -> Unit) {
    val share = ui?.selected
    val network = stringResource(R.string.netshare_other_network)
    if (share == null) {
        val gone = stringResource(R.string.netshare_selected_gone)
        KitScreen(title = network, onBack = onBack) {
            KitColumn {
                shareNews(ui, actions, openApprovals) { ui?.isOpen(it) == true }
                block("gone") { KitMessage(gone, inCard = true) }
            }
        }
        return
    }
    val id = networkIdLine(share.networkId)
    val state = shareState(share)
    val checkLabel = stringResource(R.string.netshare_check_number)
    val due = if (share.dueAtMillis <= 0) null else {
        stringResource(R.string.netshare_due, pageDate(share.dueAtMillis, time = true), pageName(share.keyDeviceName))
    }
    val targets = stringResource(R.string.netshare_targets)
    val acts = share.actIds.filter { shareAct(it) != null }
    KitScreen(
        title = networkName(share.networkName),
        onBack = onBack,
        // one that somebody sent: the name is their word
        overflow = if (share.given || share.networkName.isBlank()) emptyList() else {
            listOfNotNull(reportNameAction(share.networkName, Sdk.SidecarNameReportPlaceShare))
        },
        foot = if (acts.isEmpty()) null else ({ NetworkShareFoot(share, acts, actions) }),
    ) {
        KitColumn {
            shareNews(ui, actions, openApprovals, ui::isOpen)
            note(state, key = "state")
            if (due != null) note(due, key = "due", tone = KitTone.Danger)
            if (id != null || share.checkNumber.isNotEmpty()) {
                group("facts") {
                    KitFacts(
                        listOfNotNull(
                            id?.let { KitFact(network, it) },
                            share.checkNumber.ifEmpty { null }?.let { KitFact(checkLabel, pageAddress(it)) },
                        ),
                    )
                }
            }
            if (share.targets.isNotEmpty()) {
                title(targets)
                rows(share.targets, { "target:" + it.key }) { TargetRow(it) }
            }
        }
    }
}

/** A target with all that is known of it, and where this network's devices reach what another one shares, to copy. */
@Composable
internal fun TargetRow(target: NetworkShareTargetUi) {
    val copy = rememberKitCopy()
    val here = stringResource(R.string.netshare_here)
    KitRow(
        title = targetName(target),
        supporting = listOfNotNull(
            targetLine(target),
            target.hereAddress.ifEmpty { null }?.let { kitFacts(here, pageAddress(it)) },
        ).joinToString("\n").ifEmpty { null },
        end = if (target.hereAddress.isEmpty()) KitEnd.None else {
            KitEnd.Act(KitAction(stringResource(R.string.copy)) { copy(here, target.hereAddress, false) })
        },
    )
}

/** What the sdk offers, in its order: the first is what the page is for. Each only opens its question. */
@Composable
private fun NetworkShareFoot(share: NetworkShareUi, acts: List<String>, actions: NetworkSharesActions) {
    val button: @Composable (String, KitWeight) -> Unit = { actId, weight ->
        shareAct(actId)?.let { label ->
            KitButton(
                KitAction(stringResource(label), danger = shareActEnds(actId), enabled = !share.isActing) { actions.ask(share.key, actId) },
                weight,
                fill = true,
                busy = share.isActing && weight == KitWeight.Primary,
            )
        }
    }
    if (acts.size == 1) button(acts[0], KitWeight.Secondary)
    else KitButtonPair(secondary = { button(acts[1], KitWeight.Secondary) }, primary = { button(acts[0], KitWeight.Primary) })
}

/** What a new share is of: any of the devices, services and subnets that this network has. */
@Composable
private fun NetworkShareDraftPage(ui: NetworkSharesUi, draft: NetworkShareDraftUi, actions: NetworkSharesActions, openApprovals: () -> Unit) {
    val pick = stringResource(R.string.netshare_pick)
    val loading = stringResource(R.string.netshare_look_reading)
    val none = if (draft.query.isEmpty()) stringResource(R.string.netshare_none) else stringResource(R.string.search_none_found, draft.query)
    KitScreen(
        title = stringResource(R.string.netshare_share_this),
        onBack = actions::cancelShare,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.netshare_make_code), enabled = draft.canMake && !draft.isMaking) { actions.makeInvite(draft.revision) },
                KitWeight.Primary,
                fill = true,
                busy = draft.isMaking,
            )
        },
    ) {
        KitColumn {
            shareNews(ui, actions, openApprovals, String::isEmpty)
            if (draft.large) block("search") { TargetSearch(draft.query, actions::setTargetQuery) }
            title(pick)
            if (draft.isReading) note(loading, key = "reading")
            else if (draft.candidates.isEmpty()) note(none, key = "none")
            rows(draft.candidates, { "candidate:" + it.key }) { target ->
                KitRow(
                    title = targetName(target),
                    supporting = targetLine(target),
                    end = KitEnd.Switch(target.isOn) { actions.setTarget(target.key, it) },
                    enabled = !draft.isMaking,
                )
            }
        }
    }
}

@Composable
private fun TargetSearch(query: String, onSearch: (String) -> Unit) {
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(query)) }
    KitSearchAgain(query, { typed.text }, onSearch)
    KitSearch(
        value = typed,
        onChange = {
            typed = it
            onSearch(it.text)
        },
        label = stringResource(R.string.netshare_search),
    )
}
