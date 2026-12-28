package com.bringyour.network.ui.account.team

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.records.RecordsScreen
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStatus
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamDomainAct
import com.bringyour.sdk.SidecarTeamDomainsSnapshot
import com.bringyour.sdk.SidecarTeamDomainsViewController

/** The network's domains (TM9, sidecar_team_domains_view_controller.go): a Team's, or those of a network that is none. */
@Immutable
internal data class TeamDomainsUi(
    val read: PageRead,
    val domains: List<TeamDomain>,
    // every domain is here, not the verified ones alone
    val whole: Boolean,
    val changeReasonId: String,
    val full: Boolean,
    val form: TeamDomainFormUi?,
    val check: TeamDomainActUi?,
    val removal: TeamDomainActUi?,
)

@Immutable
internal data class TeamDomain(
    val domain: String,
    // Sdk.SidecarTeamDomain*
    val stateId: String,
    val checkMillis: Long,
    val dropMillis: Long,
    val records: List<TeamDomainRecord>,
    val recordsUnread: Boolean,
    // how the names that sign its mail are set, an Sdk.SidecarTeamMail*, and the ways there are; none where there is no choice
    val mailWayId: String = "",
    val mailWayIds: List<String> = emptyList(),
    // the zone is ours at the domain's own name servers, as last looked
    val zoneSet: Boolean = false,
)

@Immutable
internal data class TeamDomainRecord(val useId: String, val type: String, val name: String, val value: String)

@Immutable
internal data class TeamDomainFormUi(
    val id: Long,
    val stateId: String,
    val domain: String,
    val domainErrorId: String,
    val canSend: Boolean,
    val sendReasonId: String,
    val error: TeamRefusal?,
)

@Immutable
internal data class TeamDomainActUi(val id: Long, val domain: String, val stateId: String, val found: Boolean, val error: TeamRefusal?)

internal fun teamDomainsController(controller: SidecarTeamDomainsViewController) =
    object : KitController<SidecarTeamDomainsSnapshot, TeamDomainsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamDomainsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamDomainsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamDomainsSnapshot, previous: TeamDomainsUi?) = TeamDomainsUi(
            read = snapshot.read.toPage(),
            domains = sdkValues(snapshot.domains.len(), snapshot.domains::get) { row ->
                TeamDomain(
                    domain = row.domain,
                    stateId = row.stateId,
                    checkMillis = row.checkMillis,
                    dropMillis = row.dropMillis,
                    records = sdkValues(row.records.len(), row.records::get) { TeamDomainRecord(it.useId, it.type, it.name, it.value) },
                    recordsUnread = row.recordsUnread,
                    mailWayId = row.mailWayId,
                    mailWayIds = row.mailWayIds?.texts().orEmpty(),
                    zoneSet = row.zoneSet,
                )
            },
            whole = snapshot.whole,
            changeReasonId = snapshot.changeReasonId,
            full = snapshot.full,
            form = snapshot.form?.let {
                TeamDomainFormUi(it.id, it.stateId, it.domain, it.domainErrorId, it.canSend, it.sendReasonId, teamRefusal(it.errorId, it.errorMessage))
            },
            check = snapshot.check?.let(::teamDomainAct),
            removal = snapshot.removal?.let(::teamDomainAct),
        )
    }

private fun teamDomainAct(act: SidecarTeamDomainAct) =
    TeamDomainActUi(act.id, act.domain, act.stateId, act.found, teamRefusal(act.errorId, act.errorMessage))

internal interface TeamDomainsActions {
    fun refresh() = Unit
    fun open(domain: String) = Unit
    fun openMail() = Unit
    fun openAdd() = Unit
    fun domain(id: Long, domain: String) = Unit
    fun domainLeft(id: Long) = Unit
    fun add(id: Long) = Unit
    fun closeAdd(id: Long) = Unit
    fun check(domain: String) = Unit
    fun mailWay(domain: String, wayId: String) = Unit
    fun openRemoval(domain: String) = Unit
    fun confirmRemoval(id: Long) = Unit
    fun closeRemoval(id: Long) = Unit
}

/** The own domains of a network that is no Team, from the person's own pages: the Team's page, and what opens over it. */
@Composable
internal fun AccountDomainsScreen(viewModel: TeamViewModel, onBack: () -> Unit) {
    val open by viewModel.shellOpen.collectAsState()
    LaunchedEffect(open) { if (!open) onBack() }
    if (!open) return
    val place = viewModel.places.last()
    val back: () -> Unit = { if (!viewModel.back()) onBack() }
    BackHandler(enabled = 1 < viewModel.places.size, onBack = back)
    TeamDomainsPage(viewModel, if (place == TeamPlace.Overview) TeamPlace.Domains else place, back)
}

@Composable
internal fun TeamDomainsPage(viewModel: TeamViewModel, place: TeamPlace, onBack: () -> Unit) {
    val page = viewModel.domains
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamDomainsActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun open(domain: String) = viewModel.openDomain(domain)

            override fun openMail() = viewModel.open(TeamPlace.DomainMail)

            override fun openAdd() {
                page.controller?.openAdd()
            }

            override fun domain(id: Long, domain: String) {
                page.controller?.setDomain(id, domain)
            }

            override fun domainLeft(id: Long) {
                page.controller?.leaveDomain(id)
            }

            override fun add(id: Long) {
                page.controller?.add(id)
            }

            override fun closeAdd(id: Long) {
                page.controller?.closeAdd(id)
            }

            override fun check(domain: String) {
                page.controller?.checkNow(domain)
            }

            override fun mailWay(domain: String, wayId: String) {
                page.controller?.setMailWay(domain, wayId)
            }

            override fun openRemoval(domain: String) {
                page.controller?.openRemoval(domain)
            }

            override fun confirmRemoval(id: Long) {
                page.controller?.confirmRemoval(id)
            }

            override fun closeRemoval(id: Long) {
                page.controller?.cancelRemoval(id)
            }
        }
    }
    val domain = ui?.domains?.firstOrNull { it.domain == viewModel.domain }
    val mayChange = ui?.changeReasonId == ""
    // a list that is read, and no longer has it: removed here, or by someone else
    val gone = ui != null && ui.read.shown.body == KitBody.Content && domain == null
    LaunchedEffect(gone) { if (gone) viewModel.domainLeft(TeamPlace.Domain) }
    LaunchedEffect(ui?.changeReasonId) { if (ui != null && !mayChange) viewModel.domainLeft(TeamPlace.DomainMail) }
    when (place) {
        // the domain's mail (TM10, TM11) is Burner's, for the role that may change a domain
        TeamPlace.DomainMail -> if (domain != null && mayChange) RecordsScreen(hiltViewModel(), onBack, domain = domain.domain)
        TeamPlace.Domain -> TeamDomainFrame(ui, domain, viewModel.hostState.now(), actions, onBack)
        else -> TeamDomainsFrame(ui, viewModel.hostState.now(), actions, onBack)
    }
    ui?.form?.let { TeamDomainSheet(it, actions) }
    ui?.removal?.let { TeamDomainRemoval(it, actions) }
}

/** TM9's list in its frame: each domain with whether the network holds it. */
@Composable
internal fun TeamDomainsFrame(ui: TeamDomainsUi?, host: SidecarHostState, actions: TeamDomainsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamWords(read, host, empty = stringResource(R.string.compute_breakdown_empty))
    val verifiedOnly = stringResource(R.string.team_domains_verified_only)
    KitScreen(
        title = stringResource(R.string.team_custom_domain),
        onBack = onBack,
        foot = if (ui == null || ui.changeReasonId == Sdk.SidecarTeamNotRole) null else {
            {
                // the read itself says that the plan isn't known
                if (ui.changeReasonId != Sdk.SidecarTeamNotUnread) TeamFootNote(teamReason(ui.changeReasonId))
                KitButton(
                    KitAction(
                        stringResource(R.string.team_domain_add),
                        enabled = ui.changeReasonId.isEmpty() && !ui.full,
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
                rows(ui?.domains.orEmpty(), key = { it.domain }) { domain ->
                    KitRow(
                        title = pageAddress(domain.domain),
                        supporting = teamDomainState(domain),
                        end = KitEnd.Go(),
                        onClick = { actions.open(domain.domain) },
                    )
                }
                if (ui?.whole == false) note(verifiedOnly, key = "verified-only")
            }
        }
    }
}

/** One domain (TM9): whether the network holds it, its records to copy, and its mail. */
@Composable
internal fun TeamDomainFrame(ui: TeamDomainsUi?, domain: TeamDomain?, host: SidecarHostState, actions: TeamDomainsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamWords(read, host)
    val recordsUnread = stringResource(R.string.team_domain_records_unread)
    val mayChange = ui?.changeReasonId == ""
    val copy = rememberKitCopy()
    KitScreen(
        title = pageAddress(domain?.domain.orEmpty()),
        onBack = onBack,
        overflow = if (!mayChange || domain == null) emptyList() else {
            listOf(KitAction(stringResource(R.string.remove), danger = true, onClick = { actions.openRemoval(domain.domain) }))
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 3) {
                if (domain == null) return@read
                group("ownership") {
                    TeamDomainOwnership(domain, ui?.check?.takeIf { it.domain == domain.domain }, mayChange, actions)
                }
                if (domain.mailWayIds.isNotEmpty()) block("mail-way") { TeamMailWay(domain, actions) }
                rows(domain.records, key = { it.type + " " + it.name + " " + it.value }) { record ->
                    val use = stringResource(teamRecordUse(record.useId))
                    KitRow(
                        title = use,
                        supporting = pageAddress(record.type + " " + record.name),
                        end = KitEnd.Act(KitAction(stringResource(R.string.copy), onClick = { copy(use, record.value, false) })),
                    )
                }
                if (domain.recordsUnread) note(recordsUnread, key = "unread")
                if (mayChange && domain.stateId == Sdk.SidecarTeamDomainVerified) {
                    group("mail") {
                        KitRow(title = stringResource(R.string.burner_records_title), end = KitEnd.Go(), onClick = actions::openMail)
                    }
                }
            }
        }
    }
}

@Composable
private fun teamDomainState(domain: TeamDomain): String = when (domain.stateId) {
    Sdk.SidecarTeamDomainVerified -> stringResource(R.string.burner_cleanup_verified)
    Sdk.SidecarTeamDomainFailing -> stringResource(R.string.team_domain_failing, pageTime(domain.dropMillis))
    Sdk.SidecarTeamDomainMissing -> stringResource(R.string.team_domain_missing)
    else -> stringResource(R.string.team_people_pending)
}

@Composable
private fun TeamDomainOwnership(domain: TeamDomain, check: TeamDomainActUi?, mayChange: Boolean, actions: TeamDomainsActions) {
    KitRow(
        title = teamDomainState(domain),
        supporting = check?.error?.let { teamRefusalText(it) }
            ?: domain.checkMillis.takeIf { 0 < it }?.let { stringResource(R.string.burner_records_checked, pageTime(it)) },
        end = when {
            check?.stateId == Sdk.SidecarTeamStepSending -> KitEnd.Busy(stringResource(R.string.burner_check_checking))
            mayChange -> KitEnd.Act(KitAction(stringResource(R.string.burner_records_check), onClick = { actions.check(domain.domain) }))
            else -> KitEnd.None
        },
    )
}

/** One record for all of the names that sign the Team's mail, or each by itself. It changes which records are shown. */
@Composable
private fun TeamMailWay(domain: TeamDomain, actions: TeamDomainsActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitNote(stringResource(R.string.team_mail_way))
        KitChoice(
            domain.mailWayIds.mapNotNull { id -> teamMailWay(id)?.let { KitOption(id, stringResource(it.first), detail = stringResource(it.second)) } },
            domain.mailWayId,
            onSelect = { actions.mailWay(domain.domain, it) },
        )
        if (domain.zoneSet) KitStatus(KitDot.Good, stringResource(R.string.team_mail_zone_set))
    }
}

/** A way's name and what it means; null for one of a newer sdk. */
private fun teamMailWay(id: String): Pair<Int, Int>? = when (id) {
    Sdk.SidecarTeamMailZone -> R.string.team_mail_way_zone to R.string.team_mail_way_zone_note
    Sdk.SidecarTeamMailNames -> R.string.team_mail_way_names to R.string.team_mail_way_names_note
    else -> null
}

@StringRes
private fun teamRecordUse(id: String): Int = when (id) {
    Sdk.SidecarTeamRecordOwnership -> R.string.team_record_ownership
    Sdk.SidecarTeamRecordCertificate -> R.string.team_record_certificate
    else -> R.string.team_record_mail
}

@Composable
private fun TeamDomainSheet(form: TeamDomainFormUi, actions: TeamDomainsActions) {
    val sending = form.stateId == Sdk.SidecarTeamStepSending
    KitSheet(
        title = stringResource(R.string.team_domain_add),
        onDismiss = { actions.closeAdd(form.id) },
        foot = {
            KitButtonPair(
                secondary = {
                    KitButton(
                        KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = { actions.closeAdd(form.id) }),
                        KitWeight.Secondary,
                        fill = true,
                    )
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.add), enabled = form.canSend, onClick = { actions.add(form.id) }),
                        KitWeight.Primary,
                        fill = true,
                        busy = sending,
                    )
                },
            )
        },
    ) {
        var domain by remember(form.id) { mutableStateOf(TextFieldValue(form.domain)) }
        URTextInput(
            value = domain,
            onValueChange = {
                domain = it
                actions.domain(form.id, it.text)
            },
            label = stringResource(R.string.team_custom_domain),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            isValid = form.domainErrorId.isEmpty(),
            enabled = !sending,
            modifier = Modifier.onFocusChanged { if (!it.isFocused && domain.text.isNotEmpty()) actions.domainLeft(form.id) },
        )
        KitNote(stringResource(R.string.team_domain_add_note))
        TeamFormNote(teamReason(form.sendReasonId))
        TeamFormNote(form.error?.let { teamRefusalText(it) })
    }
}

/** Asks once before a domain goes; what is lost with it is said in full. */
@Composable
internal fun TeamDomainRemoval(removal: TeamDomainActUi, actions: TeamDomainsActions) {
    val failed = removal.stateId == Sdk.SidecarTeamStepFailed
    if (removal.stateId == Sdk.SidecarTeamStepDone) return
    KitConfirm(
        title = stringResource(R.string.models_remove_title, pageAddress(removal.domain)),
        body = removal.error?.takeIf { failed }?.let { teamRefusalText(it) } ?: stringResource(R.string.team_domain_remove_effect),
        confirm = KitAction(
            stringResource(R.string.remove),
            danger = true,
            enabled = removal.stateId == Sdk.SidecarTeamStepConfirm,
            onClick = { actions.confirmRemoval(removal.id) },
        ),
        onDismiss = { actions.closeRemoval(removal.id) },
        busy = removal.stateId == Sdk.SidecarTeamStepSending,
    )
}
