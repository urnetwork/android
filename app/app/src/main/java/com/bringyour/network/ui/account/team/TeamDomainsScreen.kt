package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.actions.CustomDomainEntry
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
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

/** The Team's domains (TM9, sidecar_team_domains_view_controller.go). */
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
    fun openAdd() = Unit
    fun domain(id: Long, domain: String) = Unit
    fun domainLeft(id: Long) = Unit
    fun add(id: Long) = Unit
    fun closeAdd(id: Long) = Unit
    fun check(domain: String) = Unit
    fun openRemoval(domain: String) = Unit
    fun confirmRemoval(id: Long) = Unit
    fun closeRemoval(id: Long) = Unit
}

@Composable
internal fun TeamDomainsPage(viewModel: TeamViewModel, onBack: () -> Unit) {
    val page = viewModel.domains
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamDomainsActions {
            override fun refresh() {
                page.controller?.refresh()
            }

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
    // the domains' mail (TM10, TM11) is Burner's, for the role that may change a domain
    val mail: (@Composable () -> Unit)? = if (ui?.changeReasonId != "") null else {
        { CustomDomainEntry { page.holder?.snapshot?.changeReasonId == "" } }
    }
    TeamDomainsFrame(ui, viewModel.hostState.now(), actions, onBack, mail)
    ui?.form?.let { TeamDomainSheet(it, actions) }
    ui?.removal?.let { TeamDomainRemoval(it, actions) }
}

/** TM9 in its frame: each domain with whether the network holds it, and its records to copy. */
@Composable
internal fun TeamDomainsFrame(
    ui: TeamDomainsUi?,
    host: SidecarHostState,
    actions: TeamDomainsActions,
    onBack: () -> Unit,
    mail: (@Composable () -> Unit)? = null,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamWords(read, host, empty = stringResource(R.string.compute_breakdown_empty))
    val verifiedOnly = stringResource(R.string.team_domains_verified_only)
    val recordsUnread = stringResource(R.string.team_domain_records_unread)
    val copy = rememberKitCopy()
    KitScreen(
        title = stringResource(R.string.team_custom_domain),
        onBack = onBack,
        foot = if (ui == null || ui.changeReasonId == Sdk.SidecarTeamNotRole) null else {
            {
                KitButton(
                    KitAction(
                        stringResource(R.string.team_domain_add),
                        enabled = ui.changeReasonId.isEmpty() && !ui.full,
                        onClick = actions::openAdd,
                    ),
                    KitWeight.Primary,
                    fill = true,
                )
                teamReason(ui.changeReasonId)?.let { KitNote(it) }
            }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                ui?.domains.orEmpty().forEach { domain ->
                    group("domain:" + domain.domain) {
                        TeamDomainRow(domain, ui?.check?.takeIf { it.domain == domain.domain }, ui?.changeReasonId.orEmpty(), actions)
                        domain.records.forEach { record ->
                            val use = stringResource(teamRecordUse(record.useId))
                            KitRow(
                                title = use,
                                supporting = pageAddress(record.type + " " + record.name),
                                end = KitEnd.Act(KitAction(stringResource(R.string.copy), onClick = { copy(use, record.value, false) })),
                            )
                        }
                    }
                    if (domain.recordsUnread) note(recordsUnread, key = "unread:" + domain.domain)
                }
                if (ui?.whole == false) note(verifiedOnly, key = "verified-only")
                if (mail != null && ui?.domains?.any { it.stateId == Sdk.SidecarTeamDomainVerified } == true) {
                    block("mail") { mail() }
                }
            }
        }
    }
}

@Composable
private fun TeamDomainRow(domain: TeamDomain, check: TeamDomainActUi?, changeReasonId: String, actions: TeamDomainsActions) {
    val state = when (domain.stateId) {
        Sdk.SidecarTeamDomainVerified -> stringResource(R.string.burner_cleanup_verified)
        Sdk.SidecarTeamDomainFailing -> stringResource(R.string.team_domain_failing, pageTime(domain.dropMillis))
        Sdk.SidecarTeamDomainMissing -> stringResource(R.string.team_domain_missing)
        else -> stringResource(R.string.team_people_pending)
    }
    val checking = check?.stateId == Sdk.SidecarTeamStepSending
    KitRow(
        title = pageAddress(domain.domain),
        supporting = kitFacts(
            state,
            check?.error?.let { teamRefusalText(it) }
                ?: domain.checkMillis.takeIf { 0 < it }?.let { stringResource(R.string.burner_records_checked, pageTime(it)) },
        ),
        end = when {
            checking -> KitEnd.Busy(stringResource(R.string.burner_check_checking))
            changeReasonId.isEmpty() -> KitEnd.Menu(
                listOf(
                    KitAction(stringResource(R.string.burner_records_check), onClick = { actions.check(domain.domain) }),
                    KitAction(stringResource(R.string.remove), danger = true, onClick = { actions.openRemoval(domain.domain) }),
                ),
                label = pageAddress(domain.domain),
            )
            domain.stateId == Sdk.SidecarTeamDomainVerified -> KitEnd.None
            else -> KitEnd.Status(KitDot.Waiting, state)
        },
    )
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
        teamReason(form.sendReasonId)?.let { KitNote(it) }
        form.error?.let { KitNote(teamRefusalText(it)) }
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
