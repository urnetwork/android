package com.bringyour.network.ui.settings.approvals

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.agentPersonName
import com.bringyour.network.ui.account.team.teamPersonName
import com.bringyour.network.ui.account.team.teamRole
import com.bringyour.network.ui.bot.balance.LocalPlanSheets
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.bot.balance.PlanRequestList
import com.bringyour.network.ui.bot.review.ApprovalFilesRows
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCodeText
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.text
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.settings.devices.signOutHint

/** What Pending approvals asks for. An item's version goes with what is said of it, so a decision is of what the person read. */
internal interface ApprovalsActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun atNewest(atNewest: Boolean) = Unit
    fun open(row: ApprovalRow) = Unit
    fun closeDetail() = Unit
    fun compare(detail: ApprovalDetail, compared: Boolean) = Unit
    fun setEvent(event: ApprovalEvent, on: Boolean) = Unit

    /** For how long a teammate gets what they asked for: one of the hours offered, 0 for as asked. */
    fun accessHours(detail: ApprovalDetail, hours: Long) = Unit
    fun decide(detail: ApprovalDetail, decision: String) = Unit
}

/**
 * Settings > Pending approvals: what waits for this device's decision, and one
 * of them whole. [openRemoval] takes an alarm's id and its device's key,
 * [openDevice] a waiting device's approval and its id.
 */
@Composable
internal fun ApprovalsScreen(
    viewModel: ApprovalsViewModel,
    onBack: () -> Unit,
    openRemoval: (String, String) -> Unit,
    openSession: (name: String) -> Unit,
    openDevice: (approvalId: String, sidecarId: String) -> Unit,
    // the approval that a notice named, which opens as it is read; "" for the list alone
    approvalId: String = "",
) {
    val page = viewModel.approvals
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : ApprovalsActions {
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

            override fun open(row: ApprovalRow) {
                page.controller?.open(row.key)
            }

            override fun closeDetail() {
                page.controller?.closeDetail()
            }

            override fun compare(detail: ApprovalDetail, compared: Boolean) {
                page.controller?.setCompared(detail.version, compared)
            }

            override fun setEvent(event: ApprovalEvent, on: Boolean) {
                page.controller?.setEventOn(event.index, on)
            }

            override fun accessHours(detail: ApprovalDetail, hours: Long) {
                page.controller?.setAccessHours(detail.version, hours)
            }

            override fun decide(detail: ApprovalDetail, decision: String) {
                page.controller?.decide(detail.version, decision)
            }
        }
    }
    val ui = page.shown()
    // once: the person may have closed it, or gone on to another, before the page is made again
    var opened by rememberSaveable(approvalId) { mutableStateOf(approvalId.isEmpty()) }
    val reads = ui?.detail != null
    val controller = page.controller
    LaunchedEffect(controller, approvalId, reads) {
        if (reads) opened = true
        if (!opened) controller?.openApproval(approvalId)
    }
    val plans = LocalPlanSheets.current
    // read here too: the list draws what members ask for only once there is some
    LifecycleResumeEffect(plans) {
        plans?.refresh()
        onPauseOrDispose {}
    }
    ApprovalToRemoval(ui, openRemoval)
    ApprovalsFrame(ui, host, actions, onBack, openSession, openDevice, memberAsks = plans?.ui?.requests.orEmpty().isNotEmpty()) {
        plans?.let { PlanRequestList(it.ui, it::openRequest) }
    }
}

/**
 * An alarm whose answer would lose files signed nothing: the removal of its
 * device shows them and asks again. It opens once for each such answer, not
 * again on the way back.
 */
@Composable
internal fun ApprovalToRemoval(ui: ApprovalsUi?, openRemoval: (String, String) -> Unit) {
    var opened by rememberSaveable { mutableStateOf(false) }
    val toRemoval by rememberUpdatedState(openRemoval)
    LaunchedEffect(ui?.outcomeId, ui?.outcomeAlarmId, ui?.outcomeDeviceKey) {
        if (ui == null) return@LaunchedEffect
        val loses = ui.outcomeId == Sdk.SidecarApprovalsOutcomeLosesFiles && ui.outcomeAlarmId.isNotEmpty() && ui.outcomeDeviceKey.isNotEmpty()
        if (loses && !opened) toRemoval(ui.outcomeAlarmId, ui.outcomeDeviceKey)
        opened = loses
    }
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun ApprovalsFrame(
    ui: ApprovalsUi?,
    host: SidecarHostState,
    actions: ApprovalsActions,
    onBack: () -> Unit,
    openSession: (name: String) -> Unit = {},
    openDevice: (approvalId: String, sidecarId: String) -> Unit = { _, _ -> },
    // what members ask to buy, which the network's billing holds and this page's read does not
    memberAsks: Boolean = false,
    planRequests: @Composable () -> Unit = {},
) {
    val detail = ui?.detail
    KitPanes(
        detail = if (detail == null) null else ({ ApprovalDetailPane(ui, detail, actions, openDevice) }),
        onCloseDetail = actions::closeDetail,
        list = { ApprovalsList(ui, host, actions, onBack, openSession, memberAsks, planRequests) },
    )
}

@Composable
private fun ApprovalsList(
    ui: ApprovalsUi?,
    host: SidecarHostState,
    actions: ApprovalsActions,
    onBack: () -> Unit,
    openSession: (name: String) -> Unit,
    memberAsks: Boolean,
    planRequests: @Composable () -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.settings_approvals_empty),
        failed = stringResource(R.string.approvals_failed),
    )
    val outcome = ui?.let { approvalOutcome(it.outcomeId, it.outcomeReasonId, it.closedId, it.outcomePresenceId) }
    KitScreen(title = stringResource(R.string.settings_pending_approvals), onBack = onBack) {
        KitWindowList(
            window = ui?.rows ?: noApprovals,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            onFollowing = actions::atNewest,
            head = {
                outcome?.let { note(it, key = "outcome") }
                if (memberAsks) block("plan-requests") { planRequests() }
                val answers = ui?.answers.orEmpty()
                rows(answers, key = { "answer:" + it.id }) { ApprovalAnswerItem(it, openSession) }
                // these wait too, so with one the page doesn't say that nothing does
                if (!memberAsks && answers.isEmpty() || read.shown.body != KitBody.Empty || read.shown.stale != KitStale.None) read(read.shown, words, onRetry = actions::refresh) {}
            },
        ) { row -> ApprovalItem(row, selected = row.key == ui?.detail?.key) { actions.open(row) } }
    }
}

private val noApprovals = KitWindow<ApprovalRow>(emptyList(), KitNewest.First)

/** Says only that it waits. It is read whole, and sent or kept, on the session's own page. */
@Composable
private fun ApprovalAnswerItem(answer: ApprovalAnswer, openSession: (name: String) -> Unit) {
    KitRow(
        title = stringResource(R.string.agent_access_answer_ready, pageName(answer.agentName), agentPersonName(answer.personName)),
        titleLines = KIT_WHOLE,
        end = KitEnd.Go(),
        onClick = { openSession(answer.agentName) },
    )
}

@Composable
private fun ApprovalItem(row: ApprovalRow, selected: Boolean, onOpen: () -> Unit) {
    KitRow(
        title = approvalTitle(row.kindId, row.actionId),
        supporting = kitFacts(
            unnamedApprovalAct(row.kindId, row.actionId),
            row.subject.ifEmpty { null }?.let { pageName(it) },
            row.deviceName,
            if (row.atMillis == 0L) null else pageTime(row.atMillis),
            if (row.refused) stringResource(R.string.approval_refused_here) else null,
            if (row.retired) stringResource(R.string.approval_retired) else null,
        ),
        end = KitEnd.Go(),
        selected = selected,
        onClick = onOpen,
    )
}

/** What the item warns of. What one of its events warns of stands with the event. */
@Composable
private fun approvalWarnings(detail: ApprovalDetail): List<ApprovalNote> {
    val outside = stringResource(R.string.private_outside)
    val agent = detail.agent?.let { approvalAgentWarnings(it) }.orEmpty()
    return remember(detail, outside, agent) {
        listOfNotNull(ApprovalNote(outside).takeIf { detail.page.tainted && !detail.page.saysOutside }) + agent + detail.page.warnings
    }
}

/** The warnings again where the page scrolls: nobody presses Approve without a sign of them. The rest of a long one is in the page. */
@Composable
private fun ApprovalWarningsAtFoot(warnings: List<ApprovalNote>) {
    val words = warnings.map { approvalSentence(it) ?: it.text }.filter { it.isNotBlank() }.distinct()
    if (words.isEmpty()) return
    Text(
        words.joinToString("\n"),
        style = KitType.detail,
        color = KitTone.Caution.text,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(bottom = KitSpace.s),
    )
}

@Composable
private fun ApprovalDetailPane(
    ui: ApprovalsUi,
    detail: ApprovalDetail,
    actions: ApprovalsActions,
    openDevice: (approvalId: String, sidecarId: String) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val promises = approvalPromises(detail)
    ApprovalDetailPage(ui, detail, promises, atFoot = approvalPromisesFit(promises, maxWidth, maxHeight), actions, openDevice)
}

/** One item whole. What it does stands before its decisions, which stay in view under it. */
@Composable
private fun ApprovalDetailPage(
    ui: ApprovalsUi,
    detail: ApprovalDetail,
    promises: List<ApprovalPromise>,
    atFoot: Boolean,
    actions: ApprovalsActions,
    openDevice: (approvalId: String, sidecarId: String) -> Unit,
) {
    var revoking by remember(detail.key) { mutableStateOf(false) }
    val outcome = approvalOutcome(ui.outcomeId, ui.outcomeReasonId, closedId = "", ui.outcomePresenceId)
    // what the person can do here says that another device decides too
    val elsewhere = detail.page.instead?.let { approvalSentence(it) ?: it.text } ?: if (detail.elsewhereId.isEmpty()) null else {
        stringResource(presenceText(detail.elsewhereId) ?: R.string.other_device_no_key_here)
    }
    val ids = approvalIds(detail)
    // the ids for support stand after the request, in two blocks
    val asked = rememberKitAskedPage(remember(detail) { detail.asked }, after = if (ids.isEmpty()) 0 else 2)
    val scrolls by remember(asked.scroll) { derivedStateOf { asked.scroll.canScrollForward || asked.scroll.canScrollBackward } }
    val warnings = approvalWarnings(detail)
    KitScreen(
        title = approvalTitle(detail.kindId, detail.actionId),
        onBack = actions::closeDetail,
        foot = if (!detail.decides && detail.page.reasons.isEmpty() && !detail.retired) null else {
            {
                // where Approve would be
                if (detail.page.reasons.isNotEmpty()) {
                    Column(
                        Modifier.padding(bottom = if (detail.decides) KitSpace.s else KitSpace.none),
                        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
                    ) { ApprovalNotes(detail.page.reasons, KitTone.Caution) }
                }
                if (scrolls && detail.offersApprove) ApprovalWarningsAtFoot(warnings + detail.events.flatMap { it.warnings })
                if (atFoot && promises.isNotEmpty()) ApprovalPromises(promises, Modifier.padding(bottom = KitSpace.s))
                if (detail.retired) KitNote(stringResource(R.string.approval_retired), Modifier.padding(bottom = KitSpace.s), KitTone.Caution)
                // a yes to this device is a yes to its person too
                if (detail.offersApprove && detail.letsPersonIn) {
                    KitNote(
                        stringResource(R.string.team_waiting_invited_note, teamPersonName(detail.invitedEmail), stringResource(teamRole(detail.givesRoleId))),
                        Modifier.padding(bottom = KitSpace.s),
                        KitTone.Caution,
                    )
                }
                if (detail.decides) ApprovalDecisions(ui, detail, read = asked.read, actions, openDevice) { revoking = true }
            }
        },
    ) {
        val about = approvalAbout(detail)
        val claims = approvalClaims(detail)
        val unchecked = stringResource(R.string.approval_claims_note)
        val safety = stringResource(R.string.team_wait_number)
        val devices = stringResource(R.string.approval_old_devices)
        val support = stringResource(R.string.approval_for_support)
        val wants = detail.access?.let { approvalAccessWants(it) } ?: detail.agent?.let { approvalAgentWants(it) }
        val howLong = stringResource(R.string.repo_access_how_long)
        val askedTime = detail.access?.let { approvalAccessAsked(it) }.orEmpty()
        KitAskedPage(asked, asks = detail.offersApprove) {
            outcome?.let { note(it, key = "outcome") }
            elsewhere?.let { note(it, key = "elsewhere") }
            wants?.let { note(it, key = "wants") }
            notes("meanings", detail.page.meanings)
            // before the lines, or they stand under all of what they are about
            notes("warnings", warnings, KitTone.Caution)
            if (about.isNotEmpty()) group("about") { ApprovalFieldsCard(about) }
            detail.access?.let { access ->
                accessTimes(access, howLong, askedTime, offers = detail.offersApprove, enabled = ui.decidingId.isEmpty()) { actions.accessHours(detail, it) }
            }
            if (claims.isNotEmpty()) {
                note(unchecked, key = "claims-note")
                group("claims") { ApprovalFieldsCard(claims) }
            }
            if (detail.safetyNumber.isNotEmpty()) {
                title(safety, key = "safety-title")
                group("safety") {
                    ApprovalText(detail.safetyNumber, code = true)
                    if (detail.asksCompare) {
                        KitRow(
                            title = stringResource(R.string.team_wait_compare),
                            titleLines = KIT_WHOLE,
                            end = KitEnd.Switch(detail.compared, onChange = { actions.compare(detail, it) }, busy = ui.decidingId.isNotEmpty()),
                        )
                    }
                }
            }
            // the core's own text, in English, unless the rest of the page says all that it does
            if (detail.text.isNotEmpty() && !detail.page.worded) group("text") { ApprovalText(detail.text) }
            // a message to support is approved only once each of its files was seen whole
            detail.files?.let { block("files") { ApprovalFilesRows(detail.approvalId, it) } }
            events(detail, enabled = ui.decidingId.isEmpty(), actions)
            if (detail.devices.isNotEmpty()) {
                title(devices, key = "devices-title")
                rows(detail.devices, key = { "device:" + it.deviceId }) { ApprovalOldDeviceRow(it) }
            }
            // the request's last words, which Approve waits for
            if (!atFoot) block("promises") { ApprovalPromises(promises) }
            if (ids.isNotEmpty()) {
                title(support, key = "ids-title")
                group("ids") { ApprovalFieldsCard(ids) }
            }
        }
    }
    if (revoking) {
        KitConfirm(
            title = stringResource(R.string.approval_revoke_title),
            body = listOfNotNull(
                stringResource(R.string.other_device_lost_effect),
                signOutHint(detail.signOutHintId),
            ).joinToString("\n\n"),
            confirm = KitAction(
                stringResource(R.string.agent_prefs_revoke),
                danger = true,
                onClick = {
                    revoking = false
                    actions.decide(detail, Sdk.SidecarDecisionRevoke)
                },
            ),
            onDismiss = { revoking = false },
        )
    }
}

@Composable
private fun ApprovalDecisions(
    ui: ApprovalsUi,
    detail: ApprovalDetail,
    read: Boolean,
    actions: ApprovalsActions,
    openDevice: (approvalId: String, sidecarId: String) -> Unit,
    onRevoke: () -> Unit,
) {
    val idle = ui.decidingId.isEmpty()
    val deny: @Composable () -> Unit = {
        // a no here would close the question on this device alone: the device is refused on the page of its own request
        if (detail.refusedOnItsPage) KitButton(
            KitAction(stringResource(R.string.team_wait_refuse), danger = true, enabled = idle) { openDevice(detail.approvalId, detail.deviceId) },
            KitWeight.Secondary,
            fill = true,
        ) else KitButton(
            KitAction(stringResource(R.string.bot_run_deny), enabled = detail.canDeny && idle) {
                actions.decide(detail, Sdk.SidecarDecisionDeny)
            },
            KitWeight.Secondary,
            fill = true,
            busy = ui.decidingId == Sdk.SidecarDecisionDeny,
        )
    }
    val approve: @Composable () -> Unit = {
        KitButton(
            KitAction(stringResource(if (detail.mailSession) R.string.approval_mail_send_one else R.string.bot_run_approve), enabled = detail.canApprove && read && idle) {
                actions.decide(detail, Sdk.SidecarDecisionApprove)
            },
            if (detail.mailSession) KitWeight.Secondary else KitWeight.Primary,
            fill = true,
            busy = ui.decidingId == Sdk.SidecarDecisionApprove,
        )
    }
    val revoke: @Composable () -> Unit = {
        KitButton(
            KitAction(stringResource(R.string.agent_prefs_revoke), danger = true, enabled = idle, onClick = onRevoke),
            KitWeight.Primary,
            fill = true,
            busy = ui.decidingId == Sdk.SidecarDecisionRevoke,
        )
    }
    when {
        detail.mailSession && detail.offersApprove -> Column {
            KitButtonPair(secondary = approve, primary = {
                KitButton(
                    KitAction(stringResource(R.string.burner_send), enabled = detail.canApprove && read && idle) {
                        actions.decide(detail, Sdk.SidecarDecisionMailSession)
                    },
                    KitWeight.Primary,
                    fill = true,
                    busy = ui.decidingId == Sdk.SidecarDecisionMailSession,
                )
            })
            if (detail.canDeny) deny()
        }
        detail.canRevoke && detail.canDeny -> KitButtonPair(secondary = deny, primary = revoke)
        detail.canRevoke && detail.offersApprove -> KitButtonPair(secondary = approve, primary = revoke)
        detail.canRevoke -> revoke()
        detail.canDeny && detail.offersApprove -> KitButtonPair(secondary = deny, primary = approve)
        detail.canDeny -> deny()
        else -> approve()
    }
}

/** What the page itself says of the item, and then the item's lines. */
@Composable
private fun approvalAbout(detail: ApprovalDetail): List<ApprovalField> = buildList {
    unnamedApprovalAct(detail.kindId, detail.actionId)?.let { add(aboutField(R.string.approval_field_act, it)) }
    // the device of a teammate that asks stands with what they ask for
    val saysDevice = detail.access?.isNamed == true && detail.access.deviceName == detail.deviceName ||
        detail.agent?.isNamed == true && detail.agent.deviceName == detail.deviceName
    if (detail.deviceName.isNotEmpty() && !saysDevice) {
        add(aboutField(R.string.device, detail.deviceName))
    }
    if (detail.atMillis != 0L) add(aboutField(R.string.approval_field_raised, pageTime(detail.atMillis)))
    if (detail.template || 1 < detail.useCount) add(aboutField(R.string.settings_approval_uses, kitCount(detail.useCount)))
    if (detail.asksPresence) add(aboutField(R.string.approval_field_confirm, stringResource(R.string.other_device_presence_required)))
    // that the run read outside content is a warning, and stands over all this
    val fields = detail.page.fields.filter { it.labelId != Sdk.SidecarApprovalFieldProposal && !it.taints }
    addAll(
        when {
            detail.access != null -> approvalAccessFields(detail.access, fields)
            detail.agent != null -> approvalAgentFields(detail.agent, fields)
            else -> fields
        },
    )
}

// what the request says of a new device, over the number that the person compares
@Composable
private fun approvalClaims(detail: ApprovalDetail): List<ApprovalField> = buildList {
    if (detail.claimedDeviceName.isNotEmpty()) add(aboutField(R.string.name_label, detail.claimedDeviceName))
    val whose = if (detail.claimedMemberMine) stringResource(R.string.approval_claims_yours) else detail.claimedMemberEmail
    if (whose.isNotEmpty()) add(aboutField(R.string.approval_claims_whose, whose))
}

// an id tells a person nothing, and says to support which item it was
@Composable
private fun approvalIds(detail: ApprovalDetail): List<ApprovalField> = buildList {
    if (detail.approvalId.isNotEmpty()) add(idField(R.string.settings_approval_id, detail.approvalId))
    if (detail.deviceId.isNotEmpty()) add(idField(R.string.approval_field_device_id, detail.deviceId))
    if (detail.memberId.isNotEmpty()) add(idField(R.string.team_people_member_id, detail.memberId))
    addAll(detail.page.fields.filter { it.labelId == Sdk.SidecarApprovalFieldProposal })
    addAll(detail.page.support)
}

@Composable
private fun aboutField(@StringRes label: Int, text: String) = ApprovalField(labelId = "", text = text, name = stringResource(label))

@Composable
private fun idField(@StringRes label: Int, id: String) =
    aboutField(label, id).copy(values = listOf(ApprovalValue(id = "", kindId = Sdk.SidecarApprovalValueCode, text = id)))

/** Lines as one child of a group. */
@Composable
private fun ApprovalFieldsCard(fields: List<ApprovalField>) =
    ApprovalFields(fields, Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m))

@Composable
private fun ApprovalNotesOnCard(notes: List<ApprovalNote>, tone: KitTone) {
    Column(
        Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
    ) { ApprovalNotes(notes, tone) }
}

/** Sentences as a block of the page. */
private fun KitColumnScope.notes(key: Any, notes: List<ApprovalNote>, tone: KitTone? = null) {
    if (notes.isEmpty()) return
    block(key) { Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) { ApprovalNotes(notes, tone) } }
}

/** A calendar write's events, each a card of its own with the switch that says whether it goes. */
private fun KitColumnScope.events(detail: ApprovalDetail, enabled: Boolean, actions: ApprovalsActions) {
    for (event in detail.events) {
        group("event:" + event.index) {
            KitRow(
                title = event.title.ifEmpty { stringResource(R.string.none) },
                supporting = approvalOperation(event.operationId),
                end = if (detail.offersApprove && 1 < detail.events.size) KitEnd.Switch(event.on, onChange = { actions.setEvent(event, it) }, busy = !enabled) else KitEnd.None,
            )
            // before what they are about, as on the page itself
            if (event.warnings.isNotEmpty()) ApprovalNotesOnCard(event.warnings, KitTone.Caution)
            ApprovalFieldsCard(event.fields)
        }
    }
}

@Composable
private fun approvalOperation(operationId: String): String = when (operationId) {
    "add" -> stringResource(R.string.approval_event_add)
    "change" -> stringResource(R.string.approval_event_change)
    "remove" -> stringResource(R.string.approval_event_remove)
    else -> operationId
}

@Composable
private fun ApprovalOldDeviceRow(device: ApprovalOldDevice) {
    KitRow(
        title = pageAddress(device.deviceId),
        supporting = stringResource(R.string.approval_device_added, pageTime(device.admittedAtMillis)),
    )
}

/** Text whole on a card: the act as the core renders it, or a number to compare, which reads left to right in every language. */
@Composable
private fun ApprovalText(text: String, code: Boolean = false) {
    KitCodeText(text, Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m), if (code) KitType.command else KitType.detail)
}
