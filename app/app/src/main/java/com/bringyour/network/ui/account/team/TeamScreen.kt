package com.bringyour.network.ui.account.team

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.flow.StateFlow

/**
 * Account > Team (TM1 to TM11): the Team page, and each of its places over it
 * on a phone and beside it from medium width.
 */
@Composable
internal fun TeamScreen(
    viewModel: TeamViewModel,
    onBack: () -> Unit,
    onOpenDevices: () -> Unit,
    onJoin: () -> Unit,
    onAsk: () -> Unit,
    onOpenApprovals: () -> Unit,
    // for the page of the Team's plan: whether the sign-in can come back to what it pays for, and the pages a payment may need first
    balance: SubscriptionBalanceViewModel,
    onMoveStorage: () -> Unit,
    onSupport: () -> Unit,
    // the Team that another page leads to, once
    takeWanted: () -> String? = { null },
    // whether it leads to the page of the Team's plan, once
    takeWantedPlan: () -> Boolean = { false },
    // whether it leads to the Team's repositories, until they are open. It can come while another place is
    wantsProjects: Boolean = false,
    onProjectsOpened: () -> Unit = {},
    // the page of one of the person's own agents, in the Bot area
    onOpenAgent: (name: String) -> Unit = {},
    // "New repository", which is in Storage
    onNewRepository: () -> Unit = {},
) {
    val open by viewModel.shellOpen.collectAsState()
    LaunchedEffect(open) { if (!open) onBack() }
    LaunchedEffect(Unit) { takeWanted()?.let(viewModel::openTeam) }
    var wantsPlan by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (takeWantedPlan()) wantsPlan = true }
    // whoever can't buy it stays on the Team's own page, which has no row for it then
    val buysPlan = viewModel.overview.shown()?.buysPlan == true
    LaunchedEffect(wantsPlan, buysPlan) {
        if (!wantsPlan || !buysPlan) return@LaunchedEffect
        wantsPlan = false
        if (viewModel.places.last() == TeamPlace.Overview) viewModel.openFromTeam(TeamPlace.Plan)
    }
    // the Team's own page stays where it has no row for them
    val hasProjects = viewModel.overview.shown()?.hasRow(Sdk.SidecarTeamRowProjects) == true
    LaunchedEffect(wantsProjects, hasProjects) {
        if (!wantsProjects || !hasProjects) return@LaunchedEffect
        onProjectsOpened()
        if (viewModel.places.last() != TeamPlace.Projects) viewModel.openFromTeam(TeamPlace.Projects)
    }
    if (!open) return

    val place = viewModel.places.last()
    val back: () -> Unit = { if (!viewModel.back()) onBack() }
    // a place over another goes back to it first; in a phone's width the panes do the last step themselves
    BackHandler(enabled = 1 < viewModel.places.size, onBack = back)
    KitPanes(
        detail = if (place == TeamPlace.Overview) null else {
            {
                when (place) {
                    TeamPlace.Overview -> Unit
                    TeamPlace.Plan -> TeamPlanPage(
                        team = viewModel.overview.snapshot?.accountId == Sdk.SidecarTeamAccountMember,
                        balance = balance,
                        onMoveStorage = onMoveStorage,
                        onSupport = onSupport,
                        onChanged = { viewModel.overview.controller?.refresh() },
                        onPlanOn = viewModel::setUpPaid,
                        onBack = back,
                    )
                    TeamPlace.Networks -> TeamNetworksPage(viewModel, back)
                    TeamPlace.People, TeamPlace.Person -> TeamPeoplePage(viewModel, back)
                    TeamPlace.Projects, TeamPlace.Project, TeamPlace.ProjectFolders -> TeamProjectsPage(viewModel, place, onNewRepository, back)
                    TeamPlace.Agents, TeamPlace.Agent -> TeamAgentsPage(viewModel, place, onOpenAgent, back)
                    TeamPlace.Waiting -> TeamWaitingPage(viewModel, back)
                    TeamPlace.Add, TeamPlace.AuthKeys, TeamPlace.OauthClients -> TeamAddPage(viewModel, place, back)
                    TeamPlace.Invites -> TeamInvitesPage(viewModel, back)
                    TeamPlace.Roles, TeamPlace.Role -> TeamRolesPage(viewModel, back)
                    TeamPlace.OwnRole, TeamPlace.Rights -> TeamRoleEditPage(viewModel, place, back)
                    TeamPlace.Group -> TeamGroupPage(viewModel, back)
                    TeamPlace.Rules, TeamPlace.Rule, TeamPlace.WaitingChange, TeamPlace.Check -> TeamRulesPage(viewModel, place, onOpenApprovals, back)
                    TeamPlace.SignIn -> TeamSignInPage(viewModel, back)
                    TeamPlace.GroupRoles, TeamPlace.ProviderGroup -> TeamGroupRolesPage(viewModel, place, back)
                    TeamPlace.Domains, TeamPlace.Domain, TeamPlace.DomainMail -> TeamDomainsPage(viewModel, place, back)
                    TeamPlace.Audit, TeamPlace.Webhooks -> TeamAuditPage(viewModel, place, back)
                }
            }
        },
        onCloseDetail = back,
        list = { TeamOverviewPage(viewModel, onBack, onOpenDevices, onJoin, onAsk) },
    )
}

/** The host's state, for the words of a page that holds no controller. */
@Composable
internal fun StateFlow<SidecarHostState>.now(): SidecarHostState {
    val state by collectAsState()
    return state
}

/** The network runs, and this device is in it once an admin lets it in. */
internal val SidecarHostState.waitsForAdmin: Boolean
    get() = this is SidecarHostState.Waiting && by == Sdk.SidecarWaitingByAdmin

/** What the Team page asks for. */
internal interface TeamOverviewActions {
    fun refresh() = Unit
    fun open(rowId: String) = Unit
    fun add() = Unit
    fun join() = Unit
    fun ask() = Unit
    fun plan() = Unit
    fun networks() = Unit
    fun services() = Unit
    fun leaveTeam() = Unit
    fun deleteTeam() = Unit
    fun pay(allowed: Boolean) = Unit
    fun ownKeys(allowed: Boolean) = Unit
}

@Composable
private fun TeamOverviewPage(
    viewModel: TeamViewModel,
    onBack: () -> Unit,
    onOpenDevices: () -> Unit,
    onJoin: () -> Unit,
    onAsk: () -> Unit,
) {
    val ui = viewModel.overview.shown()
    val links = LocalUriHandler.current
    val actions = remember(viewModel, links, onOpenDevices, onJoin, onAsk) {
        object : TeamOverviewActions {
            override fun refresh() {
                viewModel.overview.controller?.refresh()
            }

            override fun open(rowId: String) {
                if (rowId == Sdk.SidecarTeamRowDevices) onOpenDevices() else teamRowPlace(rowId)?.let(viewModel::openFromTeam)
            }

            override fun add() = viewModel.openFromTeam(TeamPlace.Add)

            override fun join() = onJoin()

            override fun ask() = onAsk()

            override fun plan() = viewModel.openFromTeam(TeamPlace.Plan)

            override fun networks() = viewModel.openFromTeam(TeamPlace.Networks)

            override fun services() {
                // a device without a browser has nothing to open it with
                runCatching { links.openUri(SERVICES_URL) }
            }

            override fun leaveTeam() = viewModel.openLeaving()

            override fun deleteTeam() {
                viewModel.overview.controller?.openDeletion()
            }

            override fun pay(allowed: Boolean) {
                viewModel.overview.controller?.openCharges(allowed)
            }

            override fun ownKeys(allowed: Boolean) {
                viewModel.overview.controller?.openOwnKeys(allowed)
            }
        }
    }
    val plan = if (ui?.buysPlan == true) viewModel.plan.shown() else null
    TeamOverviewFrame(ui, viewModel.hostState.now(), selected = viewModel.places.getOrNull(1), actions, onBack, plan)
    viewModel.leaving?.let { page ->
        TeamLeaveSheet(
            leave = page.shown(),
            onConfirm = viewModel::confirmLeaving,
            onRetry = { page.controller?.retry() },
            onClose = viewModel::closeLeaving,
        )
    }
    ui?.deletion?.let { deletion ->
        TeamDeletionConfirm(
            deletion = deletion,
            onName = { viewModel.overview.controller?.setDeletionName(deletion.id, it) },
            onCancel = { viewModel.overview.controller?.cancelDeletion(deletion.id) },
            onConfirm = { viewModel.confirmDeletion(deletion, it) },
        )
    }
    ui?.charges?.change?.takeIf { it.stateId == Sdk.SidecarTeamStepConfirm }?.let { change ->
        KitConfirm(
            title = stringResource(R.string.team_charges_off_title),
            body = stringResource(R.string.team_charges_off_effect),
            confirm = KitAction(stringResource(R.string.turn_off), danger = true, onClick = { viewModel.overview.controller?.confirmCharges(change.id) }),
            onDismiss = { viewModel.overview.controller?.closeCharges(change.id) },
        )
    }
    ui?.ownKeys?.change?.takeIf { it.stateId == Sdk.SidecarTeamStepConfirm }?.let { change ->
        KitConfirm(
            title = stringResource(R.string.team_own_keys_off_title),
            body = stringResource(R.string.team_own_keys_off_effect),
            confirm = KitAction(stringResource(R.string.turn_off), danger = true, onClick = { viewModel.overview.controller?.confirmOwnKeys(change.id) }),
            onDismiss = { viewModel.overview.controller?.closeOwnKeys(change.id) },
        )
    }
}

/** TM1 in its frame, drawn from state alone. [ui] is null while no controller is open. */
@Composable
internal fun TeamOverviewFrame(
    ui: TeamUi?,
    host: SidecarHostState,
    // the place open beside the page
    selected: TeamPlace?,
    actions: TeamOverviewActions,
    onBack: () -> Unit,
    // how the Team's plan stands, null for whoever has no page for it
    plan: TeamPlanUi? = null,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamWords(read, host)
    val short = teamAdminsShort(ui?.adminsStandingId.orEmpty())
    val sections = mapOf(
        Sdk.SidecarTeamSectionAccess to stringResource(R.string.team_access),
        Sdk.SidecarTeamSectionSettings to stringResource(R.string.settings),
    )
    KitScreen(
        title = stringResource(R.string.account_team),
        onBack = onBack,
        foot = if (ui?.showAdd != true) null else {
            {
                TeamFootNote(teamReason(ui.addReasonId))
                KitButton(
                    KitAction(stringResource(R.string.team_add), enabled = ui.addReasonId.isEmpty(), onClick = actions::add),
                    KitWeight.Primary,
                    fill = true,
                )
            }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null) return@read
                if (ui.showJoin) {
                    group("join") { KitRow(stringResource(R.string.team_join), end = KitEnd.Go(), onClick = actions::join) }
                }
                // an invited person's first device: their network is there, and it waits for somebody of the Team
                if (ui.accountId == Sdk.SidecarTeamAccountMember && host.waitsForAdmin) {
                    group("ask") { KitRow(stringResource(R.string.team_ask), end = KitEnd.Go(), onClick = actions::ask) }
                }
                when (ui.accountId) {
                    Sdk.SidecarTeamAccountPersonal -> group("plan") {
                        KitRow(stringResource(R.string.team_plan_info), end = KitEnd.Go(), selected = selected == TeamPlace.Plan, onClick = actions::plan)
                    }
                    Sdk.SidecarTeamAccountStanding -> block("standing") { KitMessage(stringResource(R.string.team_standing)) }
                    Sdk.SidecarTeamAccountMember -> member(ui, sections, short, selected, actions, plan)
                }
                group("more") {
                    KitRow(
                        title = stringResource(R.string.team_network_switch),
                        end = KitEnd.Go(),
                        selected = selected == TeamPlace.Networks,
                        onClick = actions::networks,
                    )
                    if (ui.showServices) KitRow(stringResource(R.string.team_plan_services), end = KitEnd.Go(), onClick = actions::services)
                }
                if (ui.showLeave || ui.showDelete) {
                    group("end") {
                        if (ui.showLeave) {
                            KitRow(
                                title = stringResource(R.string.team_leave_action),
                                supporting = teamReason(ui.leaveReasonId),
                                enabled = ui.leaveReasonId.isEmpty(),
                                onClick = actions::leaveTeam,
                            )
                        }
                        if (ui.showDelete) {
                            KitRow(
                                title = stringResource(R.string.team_delete_action),
                                supporting = teamReason(ui.deleteReasonId),
                                enabled = ui.deleteReasonId.isEmpty(),
                                onClick = actions::deleteTeam,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** What a page says where the app's own sign-in is what is missing; null for any other reason. */
@Composable
internal fun teamSignInWords(read: PageRead): String? = when (read.errorId) {
    Sdk.SidecarTeamErrorSignedOut -> stringResource(R.string.sidecar_state_not_signed_in)
    Sdk.SidecarViewNotBuilt -> stringResource(R.string.coming_soon)
    Sdk.SidecarViewUpdateRequired -> stringResource(R.string.sidecar_update_required)
    else -> null
}

/** Changes that wait for this person's signature (plan/TEAM-ROLE-PAGES.md, section 2). */
private const val ATTENTION_CHANGES = "changes"

private val attentions = setOf(Sdk.SidecarTeamAttentionRemovals, Sdk.SidecarTeamAttentionWaiting, ATTENTION_CHANGES)

private fun KitColumnScope.member(
    ui: TeamUi,
    // the sections' names; the people's needs none
    names: Map<String, String>,
    // that too few admins are left to change the Team's
    short: String?,
    selected: TeamPlace?,
    actions: TeamOverviewActions,
    plan: TeamPlanUi?,
) {
    if (short != null) block("admins-short") { KitMessage(short, inCard = true) }
    // one that this app has no page for stays out, as a row does
    ui.attention.filter { it.id in attentions }.forEach { waits ->
        block("waits:" + waits.id) {
            val removals = waits.id == Sdk.SidecarTeamAttentionRemovals
            val name = stringResource(
                when (waits.id) {
                    Sdk.SidecarTeamAttentionRemovals -> R.string.team_removals_owed
                    ATTENTION_CHANGES -> R.string.team_sign_owed
                    else -> R.string.waiting_for_approval
                },
            )
            val row = when (waits.id) {
                Sdk.SidecarTeamAttentionRemovals -> Sdk.SidecarTeamRowPeople
                // the changes that wait stand on top of the access rules
                ATTENTION_CHANGES -> Sdk.SidecarTeamRowAccessRules
                else -> Sdk.SidecarTeamRowWaiting
            }
            KitAttention(
                title = kitFacts(name, kitCount(waits.count)).orEmpty(),
                body = if (removals) teamRemovalOwedLines(ui.adminsStandingId) else null,
                actions = listOf(KitAction(stringResource(R.string.other_device_review), onClick = { actions.open(row) })),
            )
        }
    }
    group("team") {
        KitRow(
            title = ui.networkName,
            supporting = kitFacts(
                stringResource(teamRole(ui.roleId)),
                teamTier(ui.tierId),
                ui.seats?.let { stringResource(R.string.team_seats_used, it.used, it.paid) },
            ),
        )
    }
    ui.sections.forEach { section ->
        // the sdk names every row that the role has, those without a page here too
        val shown = section.rows.filter {
            it.id == Sdk.SidecarTeamRowCharges || it.id == Sdk.SidecarTeamRowOwnKeys || teamRowTitle(it.id) != null
        }
        if (shown.isEmpty()) return@forEach
        names[section.id]?.let { title(it, key = "title:" + section.id) }
        rows(shown, key = { "row:" + it.id }) { row ->
            if (row.id == Sdk.SidecarTeamRowCharges) {
                ui.charges?.let { TeamChargesRow(it, actions::pay) }
                return@rows
            }
            if (row.id == Sdk.SidecarTeamRowOwnKeys) {
                ui.ownKeys?.let { TeamOwnKeysRow(it, actions::ownKeys) }
                return@rows
            }
            val title = teamRowTitle(row.id) ?: return@rows
            KitRow(
                title = stringResource(title),
                supporting = teamReason(row.reasonId) ?: if (row.id == Sdk.SidecarTeamRowBilling) plan?.let { teamPlanLine(it) } else null,
                end = if (row.enabled) KitEnd.Go(row.count?.let { if (row.countOver) "$it+" else "$it" }) else KitEnd.None,
                selected = selected != null && selected == teamRowPlace(row.id),
                enabled = row.enabled,
                onClick = { actions.open(row.id) },
            )
        }
    }
}

/** How the plan stands, so that a payment that failed is not first learned on the plan's own page. Null while that isn't read. */
@Composable
private fun teamPlanLine(plan: TeamPlanUi): String? = if (plan.read.shown.body != KitBody.Content) null else kitFacts(
    if (plan.planOn) null else stringResource(R.string.team_plan_none),
    plan.seats?.waitingCount?.takeIf { 0 < it }?.let { stringResource(R.string.team_seats_waiting, it) },
    if (plan.paymentDue) stringResource(R.string.team_plan_payment_due) else null,
)

/**
 * Whether the Team pays for its members' data on other people's sites. The
 * server says who may change it: for anyone else the row only shows it, and who can.
 */
@Composable
private fun TeamChargesRow(charges: TeamChargesUi, onPay: (Boolean) -> Unit) {
    val change = charges.change
    val now = when {
        change?.error != null -> teamRefusalText(change.error)
        change?.stateId == Sdk.SidecarTeamStepDone -> stringResource(R.string.team_charges_off_done)
        charges.reasonId == Sdk.SidecarTeamNotRole -> stringResource(R.string.team_charges_who)
        // the row's end says that a change is on its way
        charges.reasonId == Sdk.SidecarTeamNotBusy -> null
        else -> teamReason(charges.reasonId)
    }
    val title = stringResource(R.string.team_charges)
    KitRow(
        title = title,
        supporting = listOfNotNull(stringResource(R.string.team_charges_about), now).joinToString("\n"),
        titleLines = KIT_WHOLE,
        end = when (charges.reasonId) {
            "" -> KitEnd.Switch(charges.allowed, onPay)
            Sdk.SidecarTeamNotBusy -> KitEnd.Busy(title)
            // it couldn't be read: neither on nor off
            Sdk.SidecarTeamNotUnread -> KitEnd.None
            else -> KitEnd.Value(stringResource(if (charges.allowed) R.string.on else R.string.off))
        },
    )
}

/** Whether members may run agents on provider keys of their own. The sdk says who may change it: for anyone else the row only shows it. */
@Composable
private fun TeamOwnKeysRow(keys: TeamOwnKeysUi, onChange: (Boolean) -> Unit) {
    val error = keys.change?.error
    val now = when {
        error != null -> teamRefusalText(error)
        keys.reasonId == Sdk.SidecarTeamNotRole -> stringResource(R.string.team_own_keys_who)
        keys.reasonId == Sdk.SidecarTeamNotHere -> stringResource(R.string.team_own_keys_elsewhere)
        // the row's end says that a change is on its way
        keys.reasonId == Sdk.SidecarTeamNotBusy -> null
        else -> teamReason(keys.reasonId)
    }
    val some = if (keys.some && keys.reasonId != Sdk.SidecarTeamNotUnread) stringResource(R.string.team_own_keys_some) else null
    val title = stringResource(R.string.team_own_keys)
    KitRow(
        title = title,
        supporting = listOfNotNull(stringResource(R.string.team_own_keys_about), some, now).joinToString("\n"),
        titleLines = KIT_WHOLE,
        end = when (keys.reasonId) {
            "" -> KitEnd.Switch(keys.allowed, onChange)
            Sdk.SidecarTeamNotBusy -> KitEnd.Busy(title)
            // it couldn't be read: neither on nor off
            Sdk.SidecarTeamNotUnread -> KitEnd.None
            else -> KitEnd.Value(stringResource(if (keys.allowed) R.string.on else R.string.off))
        },
    )
}

/** The name of a row that has a page in this app; null for any other, which stays out. */
@StringRes
internal fun teamRowTitle(id: String): Int? = when (id) {
    Sdk.SidecarTeamRowPeople -> R.string.team_people
    Sdk.SidecarTeamRowProjects -> R.string.git_repositories
    Sdk.SidecarTeamRowAgents -> R.string.agent_access_title
    Sdk.SidecarTeamRowBilling -> R.string.team_billing
    Sdk.SidecarTeamRowDevices -> R.string.devices
    Sdk.SidecarTeamRowWaiting -> R.string.waiting_for_approval
    Sdk.SidecarTeamRowAuthKeys -> R.string.team_auth_keys
    Sdk.SidecarTeamRowOauthClients -> R.string.team_oauth_clients
    Sdk.SidecarTeamRowRoles -> R.string.team_roles
    Sdk.SidecarTeamRowAccessRules -> R.string.team_scope_policy
    Sdk.SidecarTeamRowIdentityProvider -> R.string.team_identity_provider
    Sdk.SidecarTeamRowCustomDomain -> R.string.team_custom_domain
    Sdk.SidecarTeamRowAuditLog -> R.string.team_audit_log
    else -> null
}

/** The place a row opens in Team; null for one that opens elsewhere in the app. */
private fun teamRowPlace(id: String): TeamPlace? = when (id) {
    Sdk.SidecarTeamRowPeople -> TeamPlace.People
    Sdk.SidecarTeamRowProjects -> TeamPlace.Projects
    Sdk.SidecarTeamRowAgents -> TeamPlace.Agents
    Sdk.SidecarTeamRowBilling -> TeamPlace.Plan
    Sdk.SidecarTeamRowWaiting -> TeamPlace.Waiting
    Sdk.SidecarTeamRowAuthKeys -> TeamPlace.AuthKeys
    Sdk.SidecarTeamRowOauthClients -> TeamPlace.OauthClients
    Sdk.SidecarTeamRowRoles -> TeamPlace.Roles
    Sdk.SidecarTeamRowAccessRules -> TeamPlace.Rules
    Sdk.SidecarTeamRowIdentityProvider -> TeamPlace.SignIn
    Sdk.SidecarTeamRowCustomDomain -> TeamPlace.Domains
    Sdk.SidecarTeamRowAuditLog -> TeamPlace.Audit
    else -> null
}

private const val SERVICES_URL = "https://ur.io/services"
