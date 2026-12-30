package com.bringyour.network.ui.account.team

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.mail.rememberDays
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamAuditRow
import com.bringyour.sdk.SidecarTeamAuditSnapshot
import com.bringyour.sdk.SidecarTeamAuditViewController
import java.time.ZonedDateTime

/** The Team's audit log, newest first, and an Owner's webhooks (sidecar_team_audit_view_controller.go). */
@Immutable
internal data class TeamAuditUi(
    val read: PageRead,
    val events: KitWindow<TeamAuditEvent>,
    // null for a role that has no webhooks
    val webhooksRead: PageRead?,
    val webhooks: List<TeamWebhook>,
    val webhooksReasonId: String,
    val webhooksFull: Boolean,
    val change: TeamWebhookChangeUi?,
    // for an Owner: what this device took from a shortened log, empty where there is nothing to show
    val decided: List<TeamAuditDecided> = emptyList(),
)

/** A signed change of which the log's own list alone says whether it took effect (SidecarTeamAuditDecidedRow). */
@Immutable
internal data class TeamAuditDecided(
    val key: String,
    // Sdk.SidecarTeamDecided*
    val kindId: String,
    val took: Boolean,
    val deviceId: String = "",
    val deviceName: String = "",
    val personId: String = "",
    val personName: String = "",
    // both ids empty: signed with a recovery key
    val signerDeviceId: String = "",
    val signerDeviceName: String = "",
    val signerPersonId: String = "",
    val signerPersonName: String = "",
    val listDeviceId: String = "",
    val listDeviceName: String = "",
    val listPersonId: String = "",
    val listPersonName: String = "",
    val listMillis: Long = 0,
)

/** Who did it, or whom or what it was done to. */
@Immutable
internal data class TeamAuditParty(
    // Sdk.SidecarTeamAuditActor* for who did it, else the server's word
    val kindId: String,
    val id: String,
    // the address of one of the Team's people, "" for none known
    val email: String,
)

/** One event of the log. */
@Immutable
internal data class TeamAuditEvent(
    override val key: String,
    val eventMillis: Long,
    // Sdk.SidecarTeamAudit*, "" for one that is not known, which shows [actionId]
    val wordId: String,
    val actor: TeamAuditParty,
    // the server's word for it, such as member.add
    val actionId: String,
    val target: TeamAuditParty,
    // [target] is more than the network itself or who did it
    val targetShown: Boolean,
    // the server's word for how it ended
    val resultId: String,
    // [wordId] says how it ended
    val resultTold: Boolean,
    // the day it was on, by its id
    override val group: String = "",
) : KitRowValue

@Immutable
internal data class TeamWebhook(val id: String, val url: String, val failMillis: Long)

/** A webhook added or removed. Its signing key is a secret, so this is no data class: the key is in no toString. */
@Immutable
internal class TeamWebhookChangeUi(
    val id: Long,
    // Sdk.SidecarTeamWebhook*
    val actId: String,
    val stateId: String,
    val url: String,
    val urlErrorId: String,
    val canSend: Boolean,
    val sendReasonId: String,
    val secret: String,
    val error: TeamRefusal?,
)

internal fun teamAuditController(controller: SidecarTeamAuditViewController) =
    object : KitController<SidecarTeamAuditSnapshot, TeamAuditUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamAuditSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamAuditSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamAuditSnapshot, previous: TeamAuditUi?): TeamAuditUi {
            val rows = snapshot.list.rows(previous?.events?.rows, snapshot.rows::get, ::teamAuditEvent)
            val days = sdkValues(snapshot.days.len(), snapshot.days::get) { it.day to it.count.toInt() }
            val decided = snapshot.decided
            return TeamAuditUi(
                decided = if (!snapshot.showDecided) emptyList() else sdkValues(decided.len(), decided::get) {
                    TeamAuditDecided(
                        it.key, it.kindId, it.took, it.deviceId, it.deviceName, it.personId, it.personName,
                        it.signerDeviceId, it.signerDeviceName, it.signerPersonId, it.signerPersonName,
                        it.listDeviceId, it.listDeviceName, it.listPersonId, it.listPersonName, it.listMillis,
                    )
                },
                read = snapshot.read.toPage(),
                events = snapshot.list.toWindow(teamAuditDays(rows, days), KitNewest.First, snapshot.version),
                webhooksRead = if (snapshot.showWebhooks) snapshot.webhooksRead.toPage() else null,
                webhooks = sdkValues(snapshot.webhooks.len(), snapshot.webhooks::get) { TeamWebhook(it.id, it.url, it.failMillis) },
                webhooksReasonId = snapshot.webhooksReasonId,
                webhooksFull = snapshot.webhooksFull,
                change = snapshot.change?.let {
                    TeamWebhookChangeUi(
                        id = it.id,
                        actId = it.actId,
                        stateId = it.stateId,
                        url = it.url,
                        urlErrorId = it.urlErrorId,
                        canSend = it.canSend,
                        sendReasonId = it.sendReasonId,
                        secret = it.secret,
                        error = teamRefusal(it.errorId, it.errorMessage),
                    )
                },
            )
        }
    }

/** [events] under their days, which count them from the first. One that stays under its day stays itself. */
internal fun teamAuditDays(events: List<TeamAuditEvent>, days: List<Pair<String, Int>>): List<TeamAuditEvent> {
    val named = days.flatMap { (day, count) -> List(count) { day } }
    return events.mapIndexed { index, event ->
        val day = named.getOrElse(index) { "" }
        if (event.group == day) event else event.copy(group = day)
    }
}

private fun teamAuditEvent(row: SidecarTeamAuditRow) = TeamAuditEvent(
    key = row.key,
    eventMillis = row.eventMillis,
    wordId = row.wordId,
    actor = TeamAuditParty(row.actorKindId, row.actorId, row.actorName),
    actionId = row.actionId,
    target = TeamAuditParty(row.targetKindId, row.targetId, row.targetName),
    targetShown = row.targetShown,
    resultId = row.resultId,
    resultTold = row.resultTold,
)

internal interface TeamAuditActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun atNewest(atNewest: Boolean) = Unit
    fun openWebhooks() = Unit
    fun openAdd() = Unit
    fun openRemove(webhookId: String) = Unit
    fun url(id: Long, url: String) = Unit
    fun urlLeft(id: Long) = Unit
    fun confirm(id: Long) = Unit
    fun close(id: Long) = Unit
}

/** The log, or an Owner's webhooks, by [place]. */
@Composable
internal fun TeamAuditPage(viewModel: TeamViewModel, place: TeamPlace, onBack: () -> Unit) {
    val page = viewModel.audit
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamAuditActions {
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

            override fun openWebhooks() = viewModel.open(TeamPlace.Webhooks)

            override fun openAdd() {
                page.controller?.openAddWebhook()
            }

            override fun openRemove(webhookId: String) {
                page.controller?.openRemoveWebhook(webhookId)
            }

            override fun url(id: Long, url: String) {
                page.controller?.setWebhookUrl(id, url)
            }

            override fun urlLeft(id: Long) {
                page.controller?.leaveWebhookUrl(id)
            }

            override fun confirm(id: Long) {
                page.controller?.confirmChange(id)
            }

            override fun close(id: Long) {
                page.controller?.closeChange(id)
            }
        }
    }
    // the events' days are this device's
    val controller = page.controller
    LifecycleStartEffect(controller) {
        val zone = ZonedDateTime.now()
        controller?.setTimeZone(zone.zone.id, zone.offset.totalSeconds.toLong())
        onStopOrDispose {}
    }
    val host = viewModel.hostState.now()
    if (place == TeamPlace.Webhooks) {
        TeamWebhooksFrame(ui, host, actions, onBack)
    } else {
        TeamAuditFrame(ui, host, actions, onBack)
    }
    ui?.change?.let { TeamWebhookStep(it, actions) }
}

/** The audit log in its frame: what was done, by whom and to what, newest first. An event opens its details. */
@Composable
internal fun TeamAuditFrame(ui: TeamAuditUi?, host: SidecarHostState, actions: TeamAuditActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamWords(read, host, empty = stringResource(R.string.compute_breakdown_empty))
    val days = rememberDays()
    var open by remember { mutableStateOf<TeamAuditEvent?>(null) }
    val decided = ui?.decided.orEmpty()
    val decidedTitle = stringResource(R.string.team_audit_decided_title)
    val decidedLine = stringResource(R.string.team_audit_decided_line)
    open?.let { event -> KitSheet(title = teamAuditTitle(event), onDismiss = { open = null }) { TeamAuditDetails(event) } }
    KitScreen(
        title = stringResource(R.string.team_audit_log),
        onBack = onBack,
        overflow = if (ui?.webhooksRead == null) emptyList() else {
            listOf(KitAction(stringResource(R.string.team_webhooks), onClick = actions::openWebhooks))
        },
    ) {
        KitWindowList(
            window = ui?.events ?: noEvents,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            onFollowing = actions::atNewest,
            groupTitle = days,
            head = { read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {} },
            // after the log, and no alarm: none of these gives anybody a role
            tail = {
                if (decided.isNotEmpty()) {
                    title(decidedTitle, key = "decided:title")
                    note(decidedLine, key = "decided:line")
                    rows(decided, key = { "decided:" + it.key }) { TeamAuditDecidedRow(it) }
                }
            },
        ) { event ->
            KitRow(
                title = teamAuditTitle(event),
                modifier = Modifier.semantics { isSensitiveData = true },
                supporting = kitFacts(
                    teamAuditActor(event.actor),
                    if (event.targetShown) teamAuditParty(event.target) else null,
                    event.resultId.takeIf { !event.resultTold },
                ),
                end = KitEnd.Value(teamAuditTime(LocalContext.current, event)),
                onClick = { open = event },
            )
        }
    }
}

// what it was in words, else the server's own word
@Composable
private fun teamAuditTitle(event: TeamAuditEvent): String = teamAuditWord(event.wordId)?.let { stringResource(it) } ?: event.actionId

// an address, else the start of the id
@Composable
private fun teamAuditParty(party: TeamAuditParty): String? = if (party.email.isEmpty()) teamShortId(party.id) else pageAddress(party.email)

// a person by their address, and what is no person by what it is
@Composable
private fun teamAuditActor(actor: TeamAuditParty): String? = when (actor.kindId) {
    Sdk.SidecarTeamAuditActorSystem -> stringResource(R.string.app_name)
    Sdk.SidecarTeamAuditActorDirectory -> stringResource(R.string.team_sync)
    Sdk.SidecarTeamAuditActorApiKey -> stringResource(R.string.sessions_kind_api_key_client)
    Sdk.SidecarTeamAuditActorClient, Sdk.SidecarTeamAuditActorSidecar -> stringResource(R.string.device)
    else -> teamAuditParty(actor)
}

/** All that the log holds of an event: whole ids, and the server's own words, which an export has too. */
@Composable
internal fun ColumnScope.TeamAuditDetails(event: TeamAuditEvent) {
    val time = DateUtils.formatDateTime(
        LocalContext.current,
        event.eventMillis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
    )
    KitNote(time)
    SelectionContainer(Modifier.semantics { isSensitiveData = true }) {
        KitGroup {
            KitFacts(
                listOfNotNull(
                    KitFact(stringResource(R.string.team_audit_event), pageAddress(event.actionId)),
                    teamAuditWhole(event.actor)?.let { KitFact(stringResource(R.string.team_audit_by), it) },
                    teamAuditWhole(event.target)?.let { KitFact(stringResource(R.string.team_audit_target), it) },
                    KitFact(stringResource(R.string.team_audit_result), pageAddress(event.resultId)),
                ),
            )
        }
    }
}

// the address, the kind and the whole id, each where there is one
private fun teamAuditWhole(party: TeamAuditParty): String? =
    listOf(party.email, party.kindId, party.id).filter { it.isNotEmpty() }.joinToString("\n", transform = ::pageAddress).ifEmpty { null }

// when it was, as much of it as its day over the group doesn't say
private fun teamAuditTime(context: Context, event: TeamAuditEvent): String = DateUtils.formatDateTime(
    context,
    event.eventMillis,
    DateUtils.FORMAT_SHOW_TIME or when (event.group) {
        Sdk.SidecarDayToday, Sdk.SidecarDayYesterday -> 0
        Sdk.SidecarDayWeek -> DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
        else -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR
    },
)

@Composable
private fun TeamAuditDecidedRow(row: TeamAuditDecided) {
    val device = teamDecidedName("", row.deviceName, row.deviceId)
    val person = teamDecidedName(row.personName, "", row.personId)
    val title = when (row.kindId) {
        Sdk.SidecarTeamDecidedAddDevice -> stringResource(R.string.team_audit_decided_add_device, device)
        Sdk.SidecarTeamDecidedConfirmDevice -> stringResource(R.string.team_audit_decided_confirm_device, device)
        Sdk.SidecarTeamDecidedRemoveDevice -> stringResource(R.string.team_audit_decided_remove_device, device)
        Sdk.SidecarTeamDecidedRemovePerson -> stringResource(R.string.team_audit_decided_remove_person, person)
        else -> stringResource(R.string.team_audit_decided_other)
    }
    val signed = if (row.signerDeviceId.isEmpty() && row.signerPersonId.isEmpty()) {
        stringResource(R.string.team_audit_decided_recovery)
    } else {
        stringResource(
            R.string.team_audit_decided_signed,
            teamDecidedName(row.signerPersonName, row.signerDeviceName, row.signerDeviceId.ifEmpty { row.signerPersonId }),
        )
    }
    val list = stringResource(
        R.string.team_audit_decided_list,
        teamDecidedName(row.listPersonName, row.listDeviceName, row.listDeviceId.ifEmpty { row.listPersonId }),
        pageDate(row.listMillis, time = true),
    )
    KitRow(
        title = title,
        modifier = Modifier.semantics { isSensitiveData = true },
        titleLines = KIT_WHOLE,
        supporting = listOf(
            stringResource(if (row.took) R.string.team_audit_decided_took else R.string.team_audit_decided_not),
            signed,
            list,
        ).joinToString("\n"),
    )
}

// a person's address, else a device's name, else the id's start, as the log's own rows do
@Composable
private fun teamDecidedName(person: String, device: String, id: String): String = when {
    person.isNotEmpty() -> pageAddress(person)
    device.isNotEmpty() -> pageName(device)
    else -> teamShortId(id).orEmpty()
}

private val noEvents = KitWindow<TeamAuditEvent>(emptyList(), KitNewest.First)

// where the Team was read and its log is there, but no webhooks, the person is no Owner, or none any more
private fun teamWebhooksRead(ui: TeamAuditUi): PageRead = ui.webhooksRead ?: when (ui.read.shown.body) {
    KitBody.Content, KitBody.Empty -> PageRead(KitShown(KitBody.NotAllowed))
    else -> ui.read
}

/** Where the log is sent, for an Owner. */
@Composable
internal fun TeamWebhooksFrame(ui: TeamAuditUi?, host: SidecarHostState, actions: TeamAuditActions, onBack: () -> Unit) {
    val read = if (ui == null) pageReadOf(host) else teamWebhooksRead(ui)
    val words = teamWords(read, host, empty = stringResource(R.string.compute_breakdown_empty))
    KitScreen(
        title = stringResource(R.string.team_webhooks),
        onBack = onBack,
        foot = if (ui?.webhooksRead == null) null else {
            {
                TeamFootNote(teamReason(ui.webhooksReasonId))
                KitButton(
                    KitAction(
                        stringResource(R.string.team_webhook_add),
                        enabled = ui.webhooksReasonId.isEmpty() && !ui.webhooksFull,
                        onClick = actions::openAdd,
                    ),
                    KitWeight.Primary,
                    fill = true,
                )
            }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                rows(ui?.webhooks.orEmpty(), key = { it.id }) { webhook ->
                    KitRow(
                        title = pageAddress(webhook.url),
                        supporting = if (webhook.failMillis == 0L) null else {
                            stringResource(R.string.team_webhook_failing, pageDate(webhook.failMillis, time = true))
                        },
                        end = if (ui?.webhooksReasonId != "") KitEnd.None else {
                            KitEnd.Act(KitAction(stringResource(R.string.remove), danger = true, onClick = { actions.openRemove(webhook.id) }))
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun TeamWebhookStep(change: TeamWebhookChangeUi, actions: TeamAuditActions) {
    val sending = change.stateId == Sdk.SidecarTeamStepSending
    if (change.actId == Sdk.SidecarTeamWebhookRemove) {
        if (change.stateId == Sdk.SidecarTeamStepDone) return
        KitConfirm(
            title = stringResource(R.string.models_remove_title, pageAddress(change.url)),
            body = change.error?.let { teamRefusalText(it) } ?: stringResource(R.string.team_webhook_remove_effect),
            confirm = KitAction(
                stringResource(R.string.remove),
                danger = true,
                enabled = change.stateId == Sdk.SidecarTeamStepConfirm,
                onClick = { actions.confirm(change.id) },
            ),
            onDismiss = { actions.close(change.id) },
            busy = sending,
        )
        return
    }
    val done = change.stateId == Sdk.SidecarTeamStepDone
    val over = done || change.stateId == Sdk.SidecarTeamStepFailed && change.error?.id == Sdk.SidecarTeamErrorUnknown
    // the new key is shown only once: a stray tap or Back keeps it until it was copied. Done closes it either way
    var taken by remember(change.id) { mutableStateOf(false) }
    KitSheet(
        title = stringResource(R.string.team_webhook_add),
        onDismiss = { if (!done || taken) actions.close(change.id) },
        foot = {
            if (over) {
                KitButton(KitAction(stringResource(R.string.done), onClick = { actions.close(change.id) }), KitWeight.Primary, fill = true)
                return@KitSheet
            }
            KitButtonPair(
                secondary = {
                    KitButton(
                        KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = { actions.close(change.id) }),
                        KitWeight.Secondary,
                        fill = true,
                    )
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.add), enabled = change.canSend, onClick = { actions.confirm(change.id) }),
                        KitWeight.Primary,
                        fill = true,
                        busy = sending,
                    )
                },
            )
        },
    ) {
        if (done) {
            val copy = rememberKitCopy()
            val name = stringResource(R.string.private_extender_secret)
            KitNote(stringResource(R.string.team_secret_once))
            KitGroup {
                KitRow(name, end = KitEnd.Act(KitAction(stringResource(R.string.copy), onClick = { copy(name, change.secret, true) { taken = true } })))
            }
            return@KitSheet
        }
        var url by remember(change.id) { mutableStateOf(TextFieldValue(change.url)) }
        URTextInput(
            value = url,
            onValueChange = {
                url = it
                actions.url(change.id, it.text)
            },
            label = stringResource(R.string.burner_address_label),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            isValid = change.urlErrorId.isEmpty(),
            enabled = !sending && !over,
            modifier = Modifier.onFocusChanged { if (!it.isFocused && url.text.isNotEmpty()) actions.urlLeft(change.id) },
        )
        TeamFormNote(teamReason(change.sendReasonId))
        TeamFormNote(change.error?.let { teamRefusalText(it) })
    }
}
