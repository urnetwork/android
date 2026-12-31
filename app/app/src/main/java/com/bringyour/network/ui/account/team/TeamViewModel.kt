package com.bringyour.network.ui.account.team

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.BuildConfig
import com.bringyour.network.DeviceManager
import com.bringyour.network.MainApplication
import com.bringyour.network.PendingAccountOffer
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitHolder
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.wallet.PayoutKeyDeletion
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarTeamDeletedListener
import com.bringyour.sdk.SidecarTeamGroupViewController
import com.bringyour.sdk.SidecarTeamLeaveViewController
import com.bringyour.sdk.SidecarTeamLeftListener
import com.bringyour.sdk.TeamRepairViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a person is in Team. Each but the first opens over the one it was opened from. */
internal enum class TeamPlace { Overview, Plan, Networks, People, Person, Projects, Project, ProjectFolders, Agents, Agent, Waiting, Add, Invites, AuthKeys, OauthClients, Roles, Role, OwnRole, Rights, Group, Rules, Rule, WaitingChange, Check, SignIn, GroupRoles, ProviderGroup, Domains, Domain, DomainMail, Audit, Webhooks }

private val PROJECT_PLACES = setOf(TeamPlace.Projects, TeamPlace.Project, TeamPlace.ProjectFolders)

/**
 * Team (TM1 to TM11): the pages' sdk controllers, each opened with its page,
 * and where the person is. What a role may do, every read and every change
 * are the controllers' (sdk, sidecar_team_*_view_controller.go).
 */
@HiltViewModel
internal class TeamViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val deviceManager: DeviceManager,
    private val gate: SidecarAppGate,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val shellOpen = gate.open
    val hostState = host.state

    val overview by lazy { page({ sidecar, api -> sidecar.openTeamViewController(api) }, ::teamController) { it.read } }
    // how the plan stands, for the row that opens its page
    val plan by lazy {
        page(
            { _, api -> api.openSidecarTeamPlanViewController().also { it.setBuild(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION, gate.testChannel) } },
            ::teamPlanController,
        ) { it.read }
    }
    val people by lazy { page({ sidecar, api -> sidecar.openTeamPeopleViewController(api) }, ::teamPeopleController) { it.read } }
    val projects by lazy { page({ sidecar, api -> sidecar.openTeamProjectsViewController(api) }, ::teamProjectsController) { it.read } }
    val agents by lazy { page({ sidecar, api -> sidecar.openTeamAgentsViewController(api) }, ::teamAgentsController) { it.read } }
    val waiting by lazy { page({ sidecar, api -> sidecar.openTeamWaitingViewController(api) }, ::teamWaitingController) { it.read } }

    val roles by lazy { page({ sidecar, api -> sidecar.openTeamRolesViewController(api) }, ::teamRolesController) { it.read } }

    val roleEdit by lazy { page({ sidecar, api -> sidecar.openTeamRoleEditViewController(api) }, ::teamRoleEditController) { it.read } }

    val rules by lazy { page({ sidecar, api -> sidecar.openTeamRulesViewController(api) }, ::teamRulesController) { it.read } }

    val groupRoles by lazy { page({ sidecar, api -> sidecar.openTeamGroupRolesViewController(api) }, ::teamGroupRolesController) { it.read } }

    val domains by lazy { page({ sidecar, api -> sidecar.openTeamDomainsViewController(api) }, ::teamDomainsController) { it.read } }

    val invites by lazy { page({ sidecar, api -> sidecar.openTeamInvitesViewController(api) }, ::teamInvitesController) { it.read } }

    // these can hold a made key, a client's secret, a sync token or a webhook's: nothing of them is kept over a background.
    // The ways in, the auth keys and the OAuth clients are one controller's
    val add by lazy { page({ sidecar, api -> sidecar.openTeamAddViewController(api) }, ::teamAddController) }
    val signIn by lazy { page({ sidecar, api -> sidecar.openTeamSignInViewController(api) }, ::teamSignInController) }
    val audit by lazy { page({ sidecar, api -> sidecar.openTeamAuditViewController(api) }, ::teamAuditController) }

    // a Team is its server's: these pages work before this device is enrolled
    private fun <C : Any, S : Any> page(open: (Sidecar, Api) -> C?, adapt: (C) -> KitController<*, S>, readOf: ((S) -> PageRead)? = null) =
        sidecarPage(host, access, open, adapt, enrolled = false, isLoading = readOf?.let { read -> { shown -> read(shown).isLoading } })

    /** The places under the one shown, which is the last. */
    var places by mutableStateOf(listOf(TeamPlace.Overview))
        private set

    // the controller that holds the person whose page is open
    private var personHolder: KitHolder<*, *>? = null

    fun openPerson(memberId: String) {
        people.controller?.openPerson(memberId) ?: return
        personHolder = people.holder
        open(TeamPlace.Person)
    }

    // the controller that holds the role whose page is open
    private var roleHolder: KitHolder<*, *>? = null

    fun openRole(key: String) {
        roles.controller?.openRole(key) ?: return
        roleHolder = roles.holder
        open(TeamPlace.Role)
    }

    // the controller that holds the role being changed
    private var roleEditHolder: KitHolder<*, *>? = null

    /** A new role, which the draft holds from then on, or first the question that turns own roles on. */
    fun newRole() {
        roleEdit.controller?.newRole() ?: return
        roleEditHolder = roleEdit.holder
        open(TeamPlace.OwnRole)
    }

    /** Opens the page of one of the Team's own roles that [place] names: what it is, or its rights. */
    fun editRole(key: String, place: TeamPlace) {
        roleEdit.controller?.openRole(key) ?: return
        roleEditHolder = roleEdit.holder
        open(place)
    }

    /** Leaves the page of a role that the controller which opened after a background doesn't hold. */
    fun roleEditOpened() {
        val edits = places.last() == TeamPlace.OwnRole || places.last() == TeamPlace.Rights
        if (edits && roleEdit.holder != null && roleEdit.holder !== roleEditHolder) places = places.dropLast(1)
    }

    // the controller that holds the provider's group whose page is open
    private var providerGroupHolder: KitHolder<*, *>? = null

    fun openProviderGroup(key: String) {
        groupRoles.controller?.openGroup(key) ?: return
        providerGroupHolder = groupRoles.holder
        open(TeamPlace.ProviderGroup)
    }

    /** Leaves the page of a provider's group that the controller which opened after a background doesn't hold. */
    fun groupRolesOpened() {
        val held = groupRoles.holder ?: return
        if (places.last() == TeamPlace.ProviderGroup && held !== providerGroupHolder) places = places.dropLast(1)
    }

    /** The people of the group whose page is open. */
    var group by mutableStateOf<SidecarPage<*, SidecarTeamGroupViewController, TeamGroupUi>?>(null, referentialEqualityPolicy())
        private set

    fun openGroup(roleKey: String) {
        group?.close()
        group = sidecarPage(
            viewModelScope,
            host,
            access,
            { sidecar, api -> sidecar.openTeamGroupViewController(api, roleKey) },
            ::teamGroupController,
            enrolled = false,
            isLoading = { it.read.isLoading },
        )
        open(TeamPlace.Group)
    }

    /** The sheet that leaves the Team, while it is open: each opening has a controller of its own. */
    var leaving by mutableStateOf<SidecarPage<*, SidecarTeamLeaveViewController, TeamLeaveUi>?>(null, referentialEqualityPolicy())
        private set

    fun openLeaving() {
        if (leaving != null) return
        // it keeps nothing over a background: what is confirmed then was read then
        leaving = sidecarPage(
            viewModelScope,
            host,
            access,
            { sidecar, api -> sidecar.openTeamLeaveViewController(api) },
            ::teamLeaveController,
            enrolled = false,
        )
    }

    fun closeLeaving() {
        leaving?.close()
        leaving = null
    }

    /**
     * An Owner's repair of another Team's sign-in, which the server gave when they
     * asked for it (RepairSignIn), null for none. It is kept over a background: the
     * new secret is made on the provider's own page.
     */
    var repair by mutableStateOf<TeamRepairViewController?>(null, referentialEqualityPolicy())
        private set

    fun openRepair() {
        val controller = access.sidecar.value?.let { access.teamSignIn(it)?.api()?.openTeamRepairViewController() }
        repair?.close()
        repair = controller
        if (controller == null) overview.controller?.stayHere()
    }

    fun closeRepair() {
        val open = repair ?: return
        repair = null
        open.close()
        overview.controller?.stayHere()
    }

    override fun onCleared() {
        repair?.close()
        group?.close()
        leaving?.close()
    }

    /** Sets up the Team's first device, which was refused for as long as nobody had bought the plan. */
    fun setUpPaid() {
        (hostState.value as? SidecarHostState.Unavailable)?.takeIf { it.teamUnpaid }?.retry?.invoke()
    }

    /** Leaves the page of a role that the controller which opened after a background doesn't hold. */
    fun rolesOpened() {
        if (places.last() == TeamPlace.Role && roles.holder != null && roles.holder !== roleHolder) places = places.dropLast(1)
    }

    /** The key of the role, group or tag whose rules alone are listed, "" for all. */
    var rulesOf by mutableStateOf("")
        private set

    /** The rule and the waiting change whose pages are open. */
    var ruleKey by mutableStateOf("")
        private set
    var changeKey by mutableStateOf("")
        private set

    fun listRules(of: String) {
        rulesOf = of
        rules.controller?.setRole(of)
    }

    /** Opens the access rules of one role, over its page. */
    fun openRules(of: String) {
        listRules(of)
        open(TeamPlace.Rules)
    }

    fun openRule(key: String) {
        ruleKey = key
        open(TeamPlace.Rule)
    }

    fun openWaitingChange(key: String) {
        changeKey = key
        open(TeamPlace.WaitingChange)
    }

    /** A controller that opened since lists the rules that were asked for before it. */
    fun rulesOpened() {
        if (rulesOf.isNotEmpty()) rules.controller?.setRole(rulesOf)
    }

    /** The domain whose page is open. */
    var domain by mutableStateOf("")
        private set

    fun openDomain(name: String) {
        domain = name
        open(TeamPlace.Domain)
    }

    /** Leaves the page of a domain that is the network's no more, and its mail's once this person may no longer change it. */
    fun domainLeft(place: TeamPlace) {
        if (place in places) places = places.takeWhile { it != place }
    }

    /** Leaves the Team's repositories, which the Team doesn't have any more. */
    fun leaveProjects() {
        while (places.last() in PROJECT_PLACES) if (!back()) return
    }

    /** The repository of the Team whose page is open, as the list had it then. */
    var project by mutableStateOf<TeamProject?>(null)
        private set

    fun openProject(of: TeamProject) {
        project = of
        open(TeamPlace.Project)
    }

    /** Leaves the page of a repository that the Team is shown no more. */
    fun projectGone() {
        if (places.last() == TeamPlace.Project) back()
    }

    /** The teammate's agent that is open, by its key in the list. */
    var agentKey by mutableStateOf("")
        private set

    fun openAgent(key: String) {
        agentKey = key
        open(TeamPlace.Agent)
    }

    /** Leaves a teammate's session that this person can't use any more. */
    fun agentGone() {
        if (places.last() == TeamPlace.Agent) back()
    }

    /** Leaves the Team's agents, which the Team doesn't have any more. */
    fun leaveAgents() {
        while (places.last() == TeamPlace.Agent || places.last() == TeamPlace.Agents) if (!back()) return
    }

    /** Leaves the page of a person whom the controller that opened after a background doesn't hold. */
    fun peopleOpened() {
        if (places.last() == TeamPlace.Person && people.holder != null && people.holder !== personHolder) places = places.dropLast(1)
    }

    /** Opens [place] over the one shown. */
    fun open(place: TeamPlace) {
        places = places.takeWhile { it != place } + place
    }

    /** Opens [place] from the Team page, in place of what stands beside it. */
    fun openFromTeam(place: TeamPlace) {
        leave(places.last())
        places = listOf(TeamPlace.Overview, place)
    }

    /** The network that another page leads to, until the person was asked whether to go there. */
    var wantedNetwork by mutableStateOf("")
        private set

    /** Opens the people of the Team [networkId], where removals are signed, or first the question that goes to that Team. */
    fun openTeam(networkId: String) {
        if (deviceManager.jwtFlow.value?.networkId?.idStr == networkId) {
            openFromTeam(TeamPlace.People)
        } else {
            openFromTeam(TeamPlace.Networks)
            wantedNetwork = networkId
        }
    }

    fun askedToSwitch() {
        wantedNetwork = ""
    }

    /** Whether there was a place to go back to. */
    fun back(): Boolean {
        if (places.size == 1) return false
        leave(places.last())
        places = places.dropLast(1)
        return true
    }

    /** The person stays in this network: the switch would sign them out of an account whose recovery phrase nobody saved. */
    var phraseUnsaved by mutableStateOf(false)
        private set

    /** Signs this device in to the network that the person chose, with the sign-in the sdk gave for it. */
    fun enter(byJwt: String) {
        viewModelScope.launch {
            phraseUnsaved = !enterNetwork(context, deviceManager, byJwt) { overview.controller?.stayHere() }
        }
    }

    private fun leave(place: TeamPlace) {
        when (place) {
            TeamPlace.Networks -> {
                closeRepair()
                wantedNetwork = ""
                phraseUnsaved = false
            }
            TeamPlace.Person -> people.controller?.closePerson()
            TeamPlace.Role -> roles.controller?.closeRole()
            TeamPlace.ProviderGroup -> groupRoles.controller?.closeGroup()
            // the next time it opens with every group
            TeamPlace.GroupRoles -> groupRoles.controller?.setQuery("")
            // a new one without a name goes with its page, and what was chosen of the rights
            TeamPlace.OwnRole, TeamPlace.Rights -> roleEdit.controller?.leaveRole()
            TeamPlace.Group -> {
                group?.close()
                group = null
            }
            // the next time it opens with every repository, and nothing half asked
            TeamPlace.Projects -> {
                projects.controller?.closeAsk()
                projects.controller?.setQuery("")
            }
            TeamPlace.Agents -> {
                agents.controller?.closeAsk()
                agents.controller?.setQuery("")
            }
            TeamPlace.Agent -> {
                agentKey = ""
                agents.controller?.closeAsk()
                agents.controller?.cancelEnd()
                agents.controller?.closeUse()
            }
            // the next time it opens with every rule
            TeamPlace.Rules -> {
                listRules("")
                rules.controller?.setQuery("")
            }
            else -> Unit
        }
    }

    /**
     * Sends the leaving that the person confirmed. It also ends the sign-in on
     * this device, whether or not the sheet still shows, but never another
     * sign-in made since.
     */
    fun confirmLeaving(leave: TeamLeaveUi) {
        val application = context as? MainApplication ?: return
        val device = deviceManager.device ?: return
        val main = ContextCompat.getMainExecutor(context)
        leaving?.controller?.confirm(
            leave.id,
            SidecarTeamLeftListener { networkId -> main.execute { application.leftTeam(device, networkId, leave.networkName) } },
        )
    }

    /**
     * Sends the deletion the person confirmed. The Team's end also ends the
     * sign-in on this device, whether or not this page still shows, but never
     * another sign-in made since.
     */
    fun confirmDeletion(deletion: TeamDeletionUi, keyReview: PayoutKeyDeletion?) {
        val application = context as? MainApplication ?: return
        val device = deviceManager.device ?: return
        val generation = deviceManager.deviceGeneration
        val signIn = deviceManager.jwtFlow.value
        val devices = deviceManager
        val main = ContextCompat.getMainExecutor(context)
        overview.controller?.confirmDeletion(
            deletion.id,
            SidecarTeamDeletedListener { networkId ->
                main.execute {
                    if (devices.device === device && devices.deviceGeneration == generation && devices.jwtFlow.value === signIn) {
                        application.deletedTeam(device, networkId, keyReview)
                    }
                }
            },
        )
    }
}

/** The page that approves the person's own new device ([DeviceApprovalScreen]): the waiting list's controller, for that one device. */
@HiltViewModel
internal class DeviceApprovalViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    gate: SidecarAppGate,
) : ViewModel() {
    val shellOpen = gate.open
    val hostState = host.state

    // nothing stays over a background: the number is compared anew
    val waiting = sidecarPage(host, access, { sidecar, api -> sidecar.openTeamWaitingViewController(api) }, ::teamWaitingController, enrolled = false)
}

/**
 * Leaves the network this device is signed in to for the one of [byJwt], as a
 * switch of accounts does, or [stayed] where the person keeps it once they hear
 * what they would lose of it here. Never one that was asked for under another
 * sign-in: the controller that gave it ends with that one. False, with the
 * person [stayed] and nothing asked, where nobody saved the recovery phrase of
 * the account it would sign out of: without it they can't come back to it.
 */
internal suspend fun enterNetwork(
    context: Context,
    deviceManager: DeviceManager,
    byJwt: String,
    // the invitation this person joined the Team of [byJwt] with, for the device to ask with there; "" for none
    invite: String = "",
    stayed: () -> Unit,
): Boolean {
    val application = context.applicationContext as? MainApplication ?: return true
    val device = deviceManager.device ?: return true
    val networkId = deviceManager.jwtFlow.value?.networkId?.toString()
    // the store opens a file that the Keystore seals
    val phraseUnsaved = withContext(Dispatchers.IO) {
        application.pendingAccounts.offer(networkId) == PendingAccountOffer.ShowRecoveryPhrase
    }
    if (phraseUnsaved) {
        stayed()
        return false
    }
    if (deviceManager.device === device) application.switchNetwork(device, byJwt, invite, stayed)
    return true
}
