package com.bringyour.network.ui.account.team

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedWords
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitDotMark
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.approvals.ApprovalFields
import com.bringyour.network.ui.settings.approvals.ApprovalNote
import com.bringyour.network.ui.settings.approvals.approvalSentence
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamWaitingViewController

/** What the waiting list and an open request ask for. */
internal interface TeamWaitingActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun atNewest(atNewest: Boolean) = Unit
    fun open(key: String) = Unit
    fun close(id: Long) = Unit
    fun approve(id: Long) = Unit
    fun noMatch(id: Long) = Unit

    /** Asks first whether to refuse the device. */
    fun openRefusal(id: Long) = Unit
    fun cancelRefusal(id: Long) = Unit
    fun refuse(id: Long) = Unit

    /** The page shows what a browser can do and which ones it signs out ([TeamWaitingRequest.browserNoteId], [TeamWaitingRequest.signsOut]), which its yes waits for. */
    fun browserNoteShown(id: Long) = Unit
}

/** The waiting devices (TM3), and the request of the one that is open in their place. */
@Composable
internal fun TeamWaitingPage(viewModel: TeamViewModel, onBack: () -> Unit) {
    val page = viewModel.waiting
    val ui = page.shown()
    val actions = remember(page) { teamWaitingActions(page) }
    val host = viewModel.hostState.now()
    val request = ui?.request
    // the list keeps its place while a request stands over it
    val list = rememberSaveableStateHolder()
    if (request == null) {
        list.SaveableStateProvider(LIST) { TeamWaitingFrame(ui, host, actions, onBack) }
    } else {
        BackHandler { actions.close(request.id) }
        TeamWaitingRequestFrame(request, actions, onBack = { actions.close(request.id) })
    }
}

private const val LIST = "list"

private fun teamWaitingActions(page: SidecarPage<*, SidecarTeamWaitingViewController, TeamWaitingUi>) = object : TeamWaitingActions {
    override fun refresh() {
        page.controller?.refresh()
    }

    override fun older() {
        page.controller?.loadOlder()
    }

    override fun newer() {
        page.controller?.loadNewer()
    }

    override fun atNewest(atNewest: Boolean) {
        page.controller?.setAtNewest(atNewest)
    }

    override fun open(key: String) {
        page.controller?.openRequest(key)
    }

    override fun close(id: Long) {
        page.controller?.closeRequest(id)
    }

    override fun approve(id: Long) {
        page.controller?.approve(id)
    }

    override fun noMatch(id: Long) {
        page.controller?.sayMismatch(id)
    }

    override fun openRefusal(id: Long) {
        page.controller?.openRefusal(id)
    }

    override fun cancelRefusal(id: Long) {
        page.controller?.cancelRefusal(id)
    }

    override fun refuse(id: Long) {
        page.controller?.refuse(id)
    }

    override fun browserNoteShown(id: Long) {
        page.controller?.sayBrowserNoteShown(id)
    }
}

/**
 * The same request for the person's own new device, opened from Other devices
 * as [approvalId], what the sdk's approvals answered for [sidecarId]. It
 * leaves once the device is approved.
 */
@Composable
internal fun DeviceApprovalScreen(viewModel: DeviceApprovalViewModel, approvalId: String, sidecarId: String, onBack: () -> Unit) {
    val open by viewModel.shellOpen.collectAsState()
    val page = viewModel.waiting
    val ui = page.shown()
    val approved = ui?.approvedId.orEmpty().isNotEmpty()
    LaunchedEffect(open, approved) { if (!open || approved) onBack() }
    if (!open) return

    val controller = page.controller
    // the controller forgets the device with each stop, so that a number is compared while it shows
    LifecycleStartEffect(controller, approvalId, sidecarId) {
        controller?.openDevice(approvalId, sidecarId)
        onStopOrDispose {}
    }
    DeviceApprovalFrame(ui, viewModel.hostState.now(), remember(page) { teamWaitingActions(page) }, onBack)
}

/** [DeviceApprovalScreen] drawn from state alone. */
@Composable
internal fun DeviceApprovalFrame(ui: TeamWaitingUi?, host: SidecarHostState, actions: TeamWaitingActions, onBack: () -> Unit) {
    val request = ui?.request
    if (request != null) {
        TeamWaitingRequestFrame(request, actions, onBack)
        return
    }
    if (ui?.refused == true) {
        KitScreen(
            title = stringResource(R.string.waiting_for_approval),
            onBack = onBack,
            foot = { KitButton(KitAction(stringResource(R.string.done), onClick = onBack), KitWeight.Primary, fill = true) },
        ) { KitColumn { group("refused") { TeamRefusedRow() } } }
        return
    }
    // before the device is asked for there is nothing to say of it yet
    val read = ui?.opening ?: if (ui == null) pageReadOf(host) else PageRead(KitShown(KitBody.Skeleton))
    val words = pageWords(
        read = read,
        host = host,
        empty = "",
        failed = stringResource(R.string.team_failed),
        unavailable = teamSignInWords(read),
    )
    KitScreen(title = stringResource(R.string.waiting_for_approval), onBack = onBack) {
        KitColumn { read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {} }
    }
}

/** TM3's list in its frame, drawn from state alone. */
@Composable
internal fun TeamWaitingFrame(ui: TeamWaitingUi?, host: SidecarHostState, actions: TeamWaitingActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.team_wait_empty),
        failed = stringResource(R.string.team_failed),
        unavailable = teamSignInWords(read),
    )
    val approved = teamApprovedWords(ui?.approvedId.orEmpty())
    KitScreen(title = stringResource(R.string.waiting_for_approval), onBack = onBack) {
        KitWindowList(
            window = ui?.devices ?: noDevices,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            onFollowing = actions::atNewest,
            head = {
                // a card of its own: words alone would head the list of those who still wait
                if (approved != null) {
                    group("approved") {
                        KitRow(
                            title = approved.title,
                            supporting = approved.next,
                            titleLines = KIT_WHOLE,
                            leading = { KitDotMark(approved.dot) },
                        )
                    }
                }
                if (ui?.refused == true) group("refused") { TeamRefusedRow() }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {}
            },
        ) { device ->
            KitRow(
                title = device.name(),
                modifier = Modifier.semantics { isSensitiveData = true },
                supporting = device.facts(teamWaitingReason(device.reasonId)),
                end = KitEnd.Go(device.raisedMillis.takeIf { it != 0L }?.let { pageTime(it) }),
                onClick = { actions.open(device.key) },
            )
        }
    }
}

/** What came of a refusal: nothing was given, and the device may ask again. */
@Composable
private fun TeamRefusedRow() = KitRow(title = stringResource(R.string.team_wait_refused), titleLines = KIT_WHOLE, leading = { KitDotMark(KitDot.Idle) })

private val noDevices = KitWindow<TeamWaitingDevice>(emptyList(), KitNewest.First)

/** What the last approval did, and what is left to do. */
private class TeamApproved(val dot: KitDot, val title: String, val next: String? = null)

@Composable
private fun teamApprovedWords(id: String): TeamApproved? = when (id) {
    Sdk.SidecarTeamApprovedOwn -> TeamApproved(KitDot.Good, stringResource(R.string.bot_run_approved))
    Sdk.SidecarTeamApprovedColleague ->
        TeamApproved(KitDot.Good, stringResource(R.string.bot_run_approved), stringResource(R.string.team_wait_confirm_own))
    Sdk.SidecarTeamApprovedSigned -> TeamApproved(KitDot.Waiting, stringResource(R.string.other_device_pending))
    else -> null
}

/** Whose device it is: a person's own is called that where no address is known, never that the address is missing. */
@Composable
private fun TeamWaitingDevice.name(): String =
    if (mine && memberEmail.isEmpty()) stringResource(R.string.team_wait_own_device) else teamPersonName(memberEmail.ifEmpty { invitedEmail })

@Composable
private fun TeamWaitingDevice.facts(reason: String?): String? = kitFacts(
    if (mine && memberEmail.isNotEmpty()) stringResource(R.string.team_people_you) else null,
    if (mine) null else teamPersonId(memberEmail.ifEmpty { invitedEmail }, memberId),
    if (browser) stringResource(R.string.waiting_device_browser) else null,
    if (1 < signaturesNeeded) stringResource(R.string.other_device_signatures) + " " + signatures + "/" + signaturesNeeded else null,
    reason,
)

/**
 * One device's request (TM3): whose it is, its safety number, the question
 * whether the device shows the same, and what it can read once it is
 * approved. "It matches. Approve" is both the answer and the approval, and
 * "It doesn't match" only warns. A device the person doesn't know is refused,
 * after a question, and is told apart from both: it may ask again. One that
 * isn't the person's to approve or to refuse says who can, and one that no
 * longer waits says so.
 */
@Composable
internal fun TeamWaitingRequestFrame(request: TeamWaitingRequest, actions: TeamWaitingActions, onBack: () -> Unit) {
    val device = request.device
    val offered = device.reasonId.isEmpty() && !request.mismatch
    val refusable = request.refuseReasonId.isEmpty()
    val error = request.error?.let { if (request.refusing) teamRefusingError(it) else teamRefusalText(it) }
    val refuse: @Composable () -> Unit = {
        KitButton(
            KitAction(stringResource(R.string.team_wait_refuse), danger = true, enabled = request.canRefuse, onClick = { actions.openRefusal(request.id) }),
            KitWeight.Secondary,
            fill = true,
        )
    }
    if (request.asksRefusal || request.sending && request.refusing) {
        KitConfirm(
            title = stringResource(R.string.team_wait_refuse_title),
            body = stringResource(R.string.team_wait_refuse_effect),
            confirm = KitAction(stringResource(R.string.team_wait_refuse), danger = true, onClick = { actions.refuse(request.id) }),
            onDismiss = { actions.cancelRefusal(request.id) },
            busy = request.sending,
        )
    }
    // the whole number is compared, and what the device could read is known, before it is let in
    val asked = if (!offered) null else rememberKitAsked(
        remember(device, request.safetyNumber, request.readsId, request.browserNoteId, request.signsOut) {
            "$device\n${request.safetyNumber}\n${request.readsId}\n${request.browserNoteId}\n${request.signsOut}"
        },
    )
    KitScreen(
        title = stringResource(R.string.waiting_for_approval),
        onBack = onBack,
        foot = when {
            offered -> {
                {
                    TeamFootNote(error)
                    // a yes to this device is a yes to its person too
                    if (device.letsPersonIn) {
                        KitNote(
                            stringResource(
                                R.string.team_waiting_invited_note,
                                teamPersonName(device.invitedEmail.ifEmpty { device.memberEmail }),
                                stringResource(teamRole(device.givesRoleId)),
                            ),
                            Modifier.padding(bottom = KitSpace.s),
                            KitTone.Caution,
                        )
                    }
                    KitButtonPair(
                        secondary = {
                            KitButton(
                                KitAction(stringResource(R.string.team_wait_no_match), enabled = request.canApprove, onClick = { actions.noMatch(request.id) }),
                                KitWeight.Secondary,
                                fill = true,
                            )
                        },
                        primary = {
                            KitButton(
                                KitAction(stringResource(R.string.team_wait_matches), enabled = request.canApprove && asked?.read == true, onClick = { actions.approve(request.id) }),
                                KitWeight.Primary,
                                fill = true,
                                busy = request.sending && !request.refusing,
                            )
                        },
                    )
                    if (refusable) Box(Modifier.padding(top = KitSpace.s)) { refuse() }
                }
            }
            request.mismatch -> {
                {
                    TeamFootNote(error)
                    val done: @Composable () -> Unit = {
                        KitButton(KitAction(stringResource(R.string.done), onClick = onBack), KitWeight.Primary, fill = true)
                    }
                    if (refusable) KitButtonPair(secondary = refuse, primary = done) else done()
                }
            }
            // somebody else approves it, but it is this person's to refuse
            refusable -> {
                {
                    TeamFootNote(error)
                    refuse()
                }
            }
            else -> null
        },
    ) {
        val words: @Composable ColumnScope.() -> Unit = {
            KitRow(
                title = device.name(),
                supporting = device.facts(reason = null),
                end = if (device.raisedMillis == 0L) KitEnd.None else KitEnd.Value(pageTime(device.raisedMillis)),
            )
            if (request.mismatch) {
                KitRow(
                    title = stringResource(R.string.team_wait_no_match_warning),
                    titleLines = KIT_WHOLE,
                    leading = { KitDotMark(KitDot.Caution) },
                )
            } else {
                teamWaitingReason(device.reasonId)?.let { TeamWaitingNote(it) }
                if (request.safetyNumber.isNotEmpty()) TeamSafetyNumber(request.safetyNumber)
            }
            if (offered) {
                KitText(
                    stringResource(R.string.team_wait_question),
                    KitType.body,
                    TextPrimary,
                    modifier = Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
                )
                // the number of a colleague's device is on a screen this person can't see
                if (!device.mine) TeamWaitingNote(stringResource(R.string.team_wait_compare_person))
                teamDeviceReads(request.readsId)?.let { TeamWaitingNote(it) }
                if (request.browserNoteId.isNotEmpty() || request.signsOut != null) TeamBrowserNotes(request, actions)
            }
            if (request.refuseReasonId == Sdk.SidecarTeamWaitingOther) TeamWaitingNote(stringResource(R.string.team_wait_refuse_other))
        }
        val whole = Modifier.fillMaxWidth().semantics { isSensitiveData = true }
        if (asked == null) {
            Column(whole.verticalScroll(rememberScrollState()), content = words)
        } else {
            KitAskedWords(asked, PageBackground, Modifier.fillMaxSize(), whole, gap = 0.dp, words = words)
        }
    }
}

/** What the code served to a browser can do and which browsers it signs out, in full. Only now can it be let in, and the yes waits for the words' end besides. */
@Composable
private fun TeamBrowserNotes(request: TeamWaitingRequest, actions: TeamWaitingActions) {
    val within = Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.s)
    if (request.browserNoteId.isNotEmpty()) {
        KitNote(approvalSentence(ApprovalNote(request.browserNoteText, request.browserNoteId)) ?: request.browserNoteText, within, KitTone.Caution)
    }
    request.signsOut?.let {
        KitNote(approvalSentence(it.note) ?: it.note.text, within, KitTone.Caution)
        ApprovalFields(it.browsers, within)
    }
    // said again where another controller has the request, which knows nothing of it yet
    LaunchedEffect(request.id, request.canApprove) { if (!request.canApprove) actions.browserNoteShown(request.id) }
}

/** What the person's own device can read once it is approved; null for a colleague's. */
@Composable
private fun teamDeviceReads(id: String): String? = when (id) {
    Sdk.SidecarTeamDeviceReadsAll -> stringResource(R.string.team_wait_reads_all)
    Sdk.SidecarTeamDeviceReadsMailAndPasswords -> stringResource(R.string.team_wait_reads_mail)
    else -> null
}

/** Why a refusal didn't come about. */
@Composable
private fun teamRefusingError(error: TeamRefusal): String = when (error.id) {
    // it was let in before
    Sdk.SidecarTeamErrorWaitingSettled -> stringResource(R.string.team_wait_admitted)
    Sdk.SidecarTeamErrorWaitingGone -> stringResource(R.string.team_wait_gone)
    Sdk.SidecarTeamErrorWaitingForbidden -> stringResource(R.string.team_wait_refuse_other)
    else -> teamRefusalText(error)
}

@Composable
private fun TeamWaitingNote(text: String) = KitNote(text, Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.s))

/** Who can approve a device this person can't, or what it waits for; null where it is theirs to approve. */
@Composable
private fun teamWaitingReason(id: String): String? = when (id) {
    Sdk.SidecarTeamWaitingOther -> stringResource(R.string.team_wait_other)
    Sdk.SidecarTeamWaitingSigned -> stringResource(R.string.other_device_pending)
    Sdk.SidecarTeamWaitingNoNumber -> stringResource(R.string.team_wait_no_number)
    Sdk.SidecarTeamWaitingGone -> stringResource(R.string.team_wait_gone)
    Sdk.SidecarTeamWaitingAdmitted -> stringResource(R.string.team_wait_admitted)
    else -> teamReason(id)
}

/** The number both devices show: three lines of four groups, read left to right in every language. */
@Composable
internal fun TeamSafetyNumber(groups: List<String>) {
    val name = stringResource(R.string.team_wait_number)
    val number = remember(groups) { teamSafetyLines(groups) }
    KitText(
        number,
        KitType.code.copy(textDirection = TextDirection.Ltr),
        TextPrimary,
        modifier = Modifier
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.s)
            .semantics { contentDescription = listOf(name, number).joinToString(" ") },
    )
}

/** A safety number's twelve groups as every page of both devices lays them out, so that the two are compared line by line. */
internal fun teamSafetyLines(groups: List<String>): String = groups.chunked(GROUPS_PER_LINE).joinToString("\n") { it.joinToString(" ") }

private const val GROUPS_PER_LINE = 4
