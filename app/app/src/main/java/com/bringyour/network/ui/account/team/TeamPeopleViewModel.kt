package com.bringyour.network.ui.account.team

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import com.bringyour.network.ui.wallet.PayoutKeyDeletion
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.MainApplication
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarCredentialScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarCredentialMatchesScope
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Api
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The current route and its resumed lifecycle are checked on the main thread. */
internal class TeamPeopleDestination(val teamDetails: Boolean = true, val current: () -> Boolean)

@HiltViewModel
internal class TeamPeopleViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val deviceManager: DeviceManager,
    gate: SidecarAppGate,
    @ApplicationContext private val context: Context,
) : ViewModel(), TeamScreenController {
    val shellOpen = gate.open

    private val visible = MutableStateFlow<TeamPeopleDestination?>(null)
    private val model = TeamPeopleModel(TeamPeopleProof::current)
    private val overview = TeamOverviewModel<TeamPeopleOrigin> { it.current() && it.hasCurrentCredential() }
    override val home: TeamOverviewUi
        get() = overview.ui.let { if (it.needsAdmin && !hasAdminStanding) it.overview() else it }
    private var origin: TeamPeopleOrigin? = null
    private var homeScope: SidecarCredentialScope? = null
    private val admissions = TeamAdmissionsModel()
    override val waiting: TeamAdmissionsUi get() = admissions.ui
    private var waitingJob: Job? = null
    private val ownRoles = TeamRolesModel()
    override val roles: TeamRolesUi get() = ownRoles.ui
    private var rolesJob: Job? = null
    override val rolesActions = object : TeamRolesActions {
        override fun reload() = reloadRoles()
        override fun show(role: TeamOwnRole) = onRoles { ownRoles.show(role) }
        override fun edit(role: TeamOwnRole?) = onRoles { ownRoles.edit(role) }
        override fun draft(draft: TeamRoleDraft) = onRoles { ownRoles.draft(draft) }
        override fun review() = askRoles { ownRoles.review() }
        override fun takeAway(role: TeamOwnRole) = askRoles { ownRoles.takeAway(role) }
        override fun save() = askRoles { ownRoles.save() }
    }
    private var standing: TeamAdminStanding<TeamPeopleProof>? = null
    private var adminProof by mutableStateOf<TeamPeopleProof?>(null)
    override val hasAdminStanding: Boolean get() = adminProof?.current() == true
    private var reader: Job? = null

    override val teamDeletion = TeamDeletion(
        current = { destinationCurrent() && home.section == TeamSection.Overview && hasAdminStanding },
        recheck = { granted ->
            val check = standing
            if (check == null) withdrawAdmin() else check.refresh(granted)
        },
        send = ::deleteTeam,
    )

    override val memberRemoval = TeamMemberRemoval(
        current = { destinationCurrent() && home.section == TeamSection.People && hasAdminStanding },
        recheck = { granted ->
            val check = standing
            if (check == null) withdrawAdmin() else check.refresh(granted)
        },
        plan = { person, finish -> removal(finish) { source, scope -> source.planRemoval(access, scope, person.id) } },
        send = { person, loseInboxes, finish ->
            removal(finish) { source, scope -> source.removeMember(access, scope, person.id, loseInboxes) }
        },
        changed = { request(model::reload) },
    )

    private fun removal(
        finish: (TeamRemovalAnswer) -> Unit,
        act: (TeamPeopleOrigin, SidecarCredentialScope) -> TeamRemovalAnswer,
    ) {
        val source = origin
        val scope = homeScope
        if (source == null || scope == null) {
            finish(TeamRemovalAnswer.Refused(""))
            return
        }
        viewModelScope.launch {
            val answer = withContext(Dispatchers.IO) { act(source, scope) }
            // another account's screen hears nothing of this one's removal
            if (origin === source) finish(answer)
        }
    }

    private fun deleteTeam(
        target: TeamDeleteTarget,
        keyReview: PayoutKeyDeletion?,
        finish: (TeamDeleteFailure?) -> Unit,
    ) {
        val source = origin
        val device = deviceManager.device
        val application = context as? MainApplication
        val proof = adminProof
        if (source == null || device == null || application == null || proof == null ||
            !target.sameOwner(proof.owner) || !proof.current() || !destinationCurrent()
        ) {
            finish(TeamDeleteFailure(null))
            return
        }
        val generation = deviceManager.deviceGeneration
        val signIn = deviceManager.jwtFlow.value
        val main = ContextCompat.getMainExecutor(context)
        source.deleteTeam(target) { failure ->
            main.execute {
                // A dismissed screen cannot retain a deleted Team. A new login must never be signed out.
                if (deviceManager.device !== device || generation != deviceManager.deviceGeneration ||
                    signIn !== deviceManager.jwtFlow.value || !source.sameSignIn()
                ) {
                    finish(TeamDeleteFailure(null))
                } else {
                    if (failure == null) application.deletedTeam(device, target.networkId, keyReview)
                    finish(failure)
                }
            }
        }
    }

    override val ui: TeamPeopleUi get() = model.ui

    init {
        viewModelScope.launch {
            combine(visible, host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _, _ -> Unit
            }.collect { bind() }
        }
        viewModelScope.launch {
            host.events.collect { event ->
                if (event.kind == "member_added" || event.kind == "member_removed") {
                    standing?.refresh()
                }
            }
        }
    }

    fun show(destination: TeamPeopleDestination) {
        if (shellOpen.value && destination.current()) visible.value = destination
    }

    fun hide(destination: TeamPeopleDestination) {
        if (visible.value !== destination) return
        visible.value = null
        release()
    }

    override fun openPeople() {
        if (!destinationCurrent() || !overview.open(TeamSection.People)) return
        request(model::start)
    }

    override fun openAdmin(section: TeamSection) {
        val opening = home
        if (!hasAdminStanding || !destinationCurrent()) return
        standing?.refresh {
            if (home === opening && overview.openAdmin(section, hasAdminStanding)) {
                if (section == TeamSection.Waiting) reloadWaiting()
                if (section == TeamSection.Roles) reloadRoles()
            }
        }
    }

    override fun openWaiting() {
        if (destinationCurrent() && overview.open(TeamSection.Waiting)) reloadWaiting()
    }

    override fun reloadWaiting() {
        val source = origin ?: return
        val scope = homeScope ?: return
        if (!destinationCurrent() || home.section != TeamSection.Waiting || waitingJob?.isActive == true) return
        admissions.clear()
        val opening = home
        waitingJob = viewModelScope.launch {
            val controller = withContext(Dispatchers.IO) { source.admissions(access, scope, opening.needsAdmin) }
            if (destinationCurrent() && origin === source && home === opening) admissions.open(controller)
        }
    }

    override fun compareAdmission(row: TeamAdmission, checked: Boolean) {
        if (destinationCurrent() && home.section == TeamSection.Waiting) admissions.compare(row, checked)
    }

    override fun decideAdmission(row: TeamAdmission?, decision: AdmissionDecision) {
        if (!destinationCurrent() || home.section != TeamSection.Waiting || waitingJob?.isActive == true) return
        waitingJob = viewModelScope.launch { admissions.decide(row, decision) }
    }

    private fun rolesCurrent(): Boolean =
        destinationCurrent() && home.section == TeamSection.Roles && hasAdminStanding

    private fun onRoles(act: () -> Unit) {
        if (rolesCurrent()) act()
    }

    /** One plan or save at a time. */
    private fun askRoles(ask: suspend () -> Unit) {
        if (!rolesCurrent() || rolesJob?.isActive == true) return
        rolesJob = viewModelScope.launch { ask() }
    }

    private fun reloadRoles() {
        val source = origin ?: return
        val scope = homeScope ?: return
        val opening = home
        askRoles {
            ownRoles.clear()
            val controller = withContext(Dispatchers.IO) { source.roles(access, scope) }
            if (destinationCurrent() && origin === source && home === opening) ownRoles.open(controller)
        }
    }

    private fun leaveRoles() {
        rolesJob?.cancel()
        rolesJob = null
        ownRoles.clear()
    }

    override fun openServices(open: () -> Unit) {
        val opening = home
        if (hasAdminStanding && opening.section == TeamSection.Overview && destinationCurrent()) {
            standing?.refresh { if (home === opening) open() }
        }
    }

    private fun watchAdmin(source: TeamPeopleOrigin, scope: SidecarCredentialScope) {
        if (visible.value?.teamDetails != true || scope.memberId == null) return
        standing = TeamAdminStanding(viewModelScope, read = {
            val proof = withContext(Dispatchers.IO) { source.adminStanding(access, scope) }
            proof?.takeIf { origin === source && destinationCurrent() && it.current() }
        }, publish = { proof ->
            if (proof == null) {
                withdrawAdmin()
            } else {
                adminProof = proof
                teamDeletion.observe(proof.owner)
            }
        }, visible = {
            destinationCurrent() && (home.section == TeamSection.Overview || home.section == TeamSection.People || overview.ui.needsAdmin)
        })
    }

    private fun withdrawAdmin() {
        adminProof = null
        teamDeletion.observe(null)
        memberRemoval.cancel()
        if (overview.ui.needsAdmin) {
            overview.leaveAdmin()
            waitingJob?.cancel()
            admissions.clear()
            leaveRoles()
        }
    }

    override fun openPlan() {
        if (destinationCurrent()) overview.open(TeamSection.Plan)
    }

    override fun back(): Boolean {
        if (!destinationCurrent()) return false
        if (home.section == TeamSection.Roles && ownRoles.back()) {
            // a plan the person left is dropped; a save under way goes on, on its page
            if (!ownRoles.ui.busy) rolesJob?.cancel()
            return true
        }
        if (!overview.back()) return false
        memberRemoval.clear()
        reader?.cancel()
        waitingJob?.cancel()
        admissions.clear()
        leaveRoles()
        model.reset(TeamPeopleStatus.Ready)
        return true
    }

    override fun next() = request(model::next)

    override fun previous() = request(model::previous)

    override fun retry() {
        if (!destinationCurrent()) return
        if (home.section == TeamSection.People && origin?.current() == true) request(model::retry) else bind()
    }

    private fun request(start: () -> TeamPeopleRequest<TeamPeopleProof>?) {
        if (!destinationCurrent()) return
        val source = origin ?: return
        if (!source.current()) {
            bind()
            return
        }
        val request = start() ?: return
        read(source, request)
    }

    private fun destinationCurrent(): Boolean = shellOpen.value && visible.value?.current?.invoke() == true

    private fun bind() {
        release()
        val destination = visible.value ?: return
        if (!shellOpen.value || !destination.current()) return
        val hostState = host.state.value
        val device = deviceManager.device
        val sidecar = access.sidecar.value

        if (!sidecarSurfaceRuns(hostState) && hostState !is SidecarHostState.Unenrolled) {
            val status = if (hostState == SidecarHostState.NotSignedIn && device != null && !currentNotice(device)) {
                TeamPeopleStatus.Unavailable
            } else {
                TeamPeopleStatus.Host(hostState)
            }
            model.reset(status)
            return
        }
        if (sidecar == null || device == null) {
            model.reset(TeamPeopleStatus.Unavailable)
            return
        }

        val signIn = access.teamSignIn(sidecar)
        val api = runCatching { signIn?.api() }.getOrNull()
        if (signIn == null || api == null) {
            val status = if (currentNotice(device)) {
                TeamPeopleStatus.Host(SidecarHostState.NotSignedIn)
            } else {
                TeamPeopleStatus.Unavailable
            }
            model.reset(status)
            return
        }

        val networkId = access.teamNetworkId(sidecar)
        if (networkId == null) {
            model.reset(TeamPeopleStatus.Unavailable)
            return
        }
        val source = TeamPeopleOrigin(sidecar, device, signIn, api, networkId) {
            visible.value === destination && shellOpen.value && host.state.value == hostState &&
                access.sidecar.value === sidecar && deviceManager.device === device
        }
        origin = source
        reader = viewModelScope.launch {
            val (identity, standing) = withContext(Dispatchers.IO) {
                val identity = source.credential()
                val standing = identity is TeamPeopleCredential.Network && identity.claim.memberId == null &&
                    source.hasStandingDirectory(identity.claim)
                identity to standing
            }
            if (origin !== source || !destinationCurrent() || !source.current()) return@launch
            when {
                identity == TeamPeopleCredential.SignedOut || source.hasSignInNotice() ->
                    model.reset(TeamPeopleStatus.Host(SidecarHostState.NotSignedIn))
                identity is TeamPeopleCredential.Network && source.hasCurrentCredential() -> {
                    val account = when {
                        identity.claim.memberId != null -> TeamOverviewAccount.Member(identity.networkName)
                        standing -> TeamOverviewAccount.Standing(identity.networkName)
                        else -> TeamOverviewAccount.Memberless
                    }
                    homeScope = identity.claim
                    overview.bind(source, account)
                    model.reset(TeamPeopleStatus.Ready)
                    watchAdmin(source, identity.claim)
                }
                else -> model.reset(TeamPeopleStatus.Unavailable)
            }
        }
    }

    private fun currentNotice(device: DeviceLocal): Boolean =
        runCatching { device.api.hasAccountSignInNotice() }.getOrDefault(false) && deviceManager.device === device

    private fun read(source: TeamPeopleOrigin, request: TeamPeopleRequest<TeamPeopleProof>) {
        reader?.cancel()
        reader = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { source.read(request, access) }
            if (!request.active) return@launch
            if (!destinationCurrent() || origin !== source || !source.current()) {
                if (origin === source) retireAccount()
                model.complete(request, TeamPeopleAnswer.ScopeLost)
                return@launch
            }
            // Observe the app's live binding even if its sign-in or enrollment flow is queued.
            val answer = when {
                source.hasSignInNotice() -> TeamPeopleAnswer.SignedOut
                result.answer == TeamPeopleAnswer.SignedOut && result.proof?.observationCurrent == false ->
                    TeamPeopleAnswer.ScopeLost
                result.answer != TeamPeopleAnswer.SignedOut && result.proof?.current() == false ->
                    TeamPeopleAnswer.ScopeLost
                else -> result.answer
            }
            val currentAnswer = if (source.current() && destinationCurrent()) answer else TeamPeopleAnswer.ScopeLost
            model.complete(request, currentAnswer, result.proof)
            if (currentAnswer == TeamPeopleAnswer.RoleRefused) {
                standing?.refresh()
            }
            if (currentAnswer == TeamPeopleAnswer.ScopeLost) {
                // Wipe the page before the local identity read. The request is retired now.
                // Enrollment, directory access and the local sign-in can disappear independently.
                val identity = withContext(Dispatchers.IO) { source.credential() } as? TeamPeopleCredential.Network
                if (reader !== coroutineContext[Job] || origin !== source || !destinationCurrent()) return@launch
                overview.directoryScopeLost(source, identity != null && identity.claim == homeScope)
            }
            if (currentAnswer is TeamPeopleAnswer.Page && home.section == TeamSection.People && !model.ui.peopleOpen) {
                model.openPeople()
            }
            if (currentAnswer == TeamPeopleAnswer.SignedOut || home.account == null) {
                retireAccount()
            }
        }
    }

    private fun retireAccount() {
        standing?.close()
        standing = null
        adminProof = null
        teamDeletion.observe(null)
        memberRemoval.clear()
        waitingJob?.cancel()
        waitingJob = null
        admissions.clear()
        leaveRoles()
        overview.clear()
        homeScope = null
        origin = null
    }

    private fun release() {
        retireAccount()
        model.reset(TeamPeopleStatus.Loading)
        reader?.cancel()
        reader = null
    }

    override fun onCleared() {
        visible.value = null
        release()
    }
}

private class TeamPeopleRead(
    val answer: TeamPeopleAnswer,
    val proof: TeamPeopleProof? = null,
)

private class TeamPeopleProof(
    val origin: TeamPeopleOrigin,
    val enrollment: SidecarMemberEnrollment,
    val owner: TeamDeleteTarget? = null,
) {
    // B11 R4 supplies the host's already-published observation without reading durable enrollment.
    val observationCurrent: Boolean get() = origin.current() && enrollment.observationCurrent

    fun current(): Boolean = observationCurrent && origin.hasCurrentCredential() && observationCurrent

    fun verified(request: TeamPeopleRequest<TeamPeopleProof>): Boolean =
        request.active && current() && enrollment.verifiedForRead() && current()
}

private class TeamPeopleOrigin(
    private val sidecar: Sidecar,
    private val device: DeviceLocal,
    private val signIn: SidecarSignInBinding<Api>,
    private val api: Api,
    private val networkId: String,
    private val sameOwner: () -> Boolean,
) {
    // DeviceLocal's API is fixed at construction. Its freshly returned JNI proxies cannot
    // be compared with Kotlin equality, so the exact device and sign-in own this captured API.
    fun current(): Boolean = sameOwner() && signIn.current

    fun hasSignInNotice(): Boolean = runCatching { api.hasAccountSignInNotice() }.getOrDefault(false)

    fun hasCurrentCredential(): Boolean =
        runCatching { api.hasNetworkCredential() && !api.hasAccountSignInNotice() }.getOrDefault(false)

    fun hasStandingDirectory(expected: SidecarCredentialScope): Boolean =
        current() && runCatching { sidecar.directory != null }.getOrDefault(false) &&
            current() && (credential() as? TeamPeopleCredential.Network)?.claim == expected

    private fun memberProof(access: SidecarSdkAccess, expected: SidecarCredentialScope): TeamPeopleProof? {
        val member = expected.memberId ?: return null
        if (!current() || (credential() as? TeamPeopleCredential.Network)?.claim != expected) return null
        val enrollment = runCatching { access.memberEnrollment(sidecar) }.getOrNull() ?: return null
        if (enrollment.expectedMemberId != member) return null
        val proof = TeamPeopleProof(this, enrollment)
        return proof.takeIf { verified(it, expected) }
    }

    private fun verified(proof: TeamPeopleProof, expected: SidecarCredentialScope): Boolean =
        proof.current() && (credential() as? TeamPeopleCredential.Network)?.claim == expected &&
            proof.enrollment.verifiedForRead() && proof.current()

    fun admissions(access: SidecarSdkAccess, expected: SidecarCredentialScope, adminEntry: Boolean): TeamAdmissionsController? {
        val proof = memberProof(access, expected) ?: return null
        return SdkTeamAdmissions(sidecar, expected.memberId ?: return null, proof::current, {
            verified(proof, expected) && (!adminEntry || (signedAdmin(expected) && verified(proof, expected)))
        })
    }

    /** The team's own roles, whose changes only an Owner's or Admin's device signs. */
    fun roles(access: SidecarSdkAccess, expected: SidecarCredentialScope): TeamRolesController? {
        val proof = memberProof(access, expected) ?: return null
        return SdkTeamRoles(sidecar, proof::current) {
            verified(proof, expected) && signedAdmin(expected) && verified(proof, expected)
        }
    }

    fun adminStanding(access: SidecarSdkAccess, expected: SidecarCredentialScope): TeamPeopleProof? {
        val proof = memberProof(access, expected) ?: return null
        if (!signedAdmin(expected) || !verified(proof, expected)) return null
        val member = expected.memberId ?: return null
        val claim = credential() as? TeamPeopleCredential.Network ?: return null
        val owner = if (claim.claim == expected && claim.networkName.isNotBlank() && runCatching {
                sidecar.team().isOwnerForMemberWithApi(api, networkId, member)
            }.getOrDefault(false)
        ) {
            TeamDeleteTarget(signIn, networkId, claim.networkName, member)
        } else null
        if (!verified(proof, expected)) return null
        return TeamPeopleProof(this, proof.enrollment, owner)
    }

    fun sameSignIn(): Boolean = signIn.current

    fun planRemoval(access: SidecarSdkAccess, expected: SidecarCredentialScope, memberId: String): TeamRemovalAnswer =
        removal(access, expected) { decodeTeamRemovalPlan(sidecar.team().planRemoveMember(teamRemovalRequestJson(memberId))) }

    fun removeMember(access: SidecarSdkAccess, expected: SidecarCredentialScope, memberId: String, loseInboxes: Boolean): TeamRemovalAnswer =
        removal(access, expected) { decodeTeamRemoval(sidecar.team().removeMember(teamRemovalRequestJson(memberId, loseInboxes))) }

    // the signed role is read again where the work runs, since the tap waited for this thread
    private fun removal(access: SidecarSdkAccess, expected: SidecarCredentialScope, act: () -> TeamRemovalAnswer): TeamRemovalAnswer {
        if (adminStanding(access, expected) == null) return TeamRemovalAnswer.Refused("")
        return runCatching(act).getOrDefault(TeamRemovalAnswer.Refused(""))
    }

    fun deleteTeam(target: TeamDeleteTarget, complete: (TeamDeleteFailure?) -> Unit) {
        if (!current() || !hasCurrentCredential()) {
            complete(TeamDeleteFailure(null))
            return
        }
        api.teamDelete(target.networkId, target.networkName, target.memberId) { result, exception ->
            complete(when {
                exception != null || result == null -> TeamDeleteFailure(null)
                result.error != null -> TeamDeleteFailure(result.error.message?.trim()?.takeIf { it.isNotEmpty() })
                else -> null
            })
        }
    }

    private fun signedAdmin(expected: SidecarCredentialScope): Boolean =
        runCatching {
            // Every feature carries the same Owner/Admin set from one verified network config.
            val features = sidecar.authFeatures ?: return@runCatching false
            if (features.len() == 0L) return@runCatching false
            val ids = features.get(0L)?.adminMemberIds ?: return@runCatching false
            (0L until ids.len()).any { ids.get(it)?.idStr == expected.memberId }
        }.getOrDefault(false)

    fun read(request: TeamPeopleRequest<TeamPeopleProof>, access: SidecarSdkAccess): TeamPeopleRead {
        if (!request.active || !current()) return teamPeopleScopeLost
        val credential = credential()
        if (credential == TeamPeopleCredential.SignedOut) return TeamPeopleRead(TeamPeopleAnswer.SignedOut)
        val claim = (credential as? TeamPeopleCredential.Network)?.claim ?: return teamPeopleScopeLost
        val memberId = claim.memberId ?: return teamPeopleScopeLost

        val previous = request.previousAuthority
        if (previous != null && previous.origin !== this) return teamPeopleScopeLost
        val enrollment = previous?.enrollment ?: runCatching { access.memberEnrollment(sidecar) }.getOrNull()
        if (enrollment == null || enrollment.expectedMemberId != memberId) return teamPeopleScopeLost
        val proof = previous ?: TeamPeopleProof(this, enrollment)
        if (!proof.verified(request)) return teamPeopleScopeLost

        val answer = try {
            val response = sidecar.team().membersForMemberWithApi(api, memberId, teamPeopleRequestJson(request.after))
            decodeTeamPeopleAnswer(response, memberId, request.after)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            TeamPeopleAnswer.ScopeLost
        }

        val after = credential()
        val verifiedAfter = proof.verified(request)
        if (!request.active || !proof.observationCurrent) return teamPeopleScopeLost
        if (answer == TeamPeopleAnswer.SignedOut || after == TeamPeopleCredential.SignedOut) {
            return TeamPeopleRead(TeamPeopleAnswer.SignedOut, proof)
        }
        if (!verifiedAfter || (after as? TeamPeopleCredential.Network)?.claim != claim) return teamPeopleScopeLost
        return TeamPeopleRead(answer, proof)
    }

    fun credential(): TeamPeopleCredential = runCatching {
        if (hasSignInNotice()) return TeamPeopleCredential.SignedOut
        val snapshot = device.networkSpace?.asyncLocalState?.localState?.authStateSnapshot
            ?: return TeamPeopleCredential.Unavailable
        if (snapshot.accountSignInRequired) return TeamPeopleCredential.SignedOut
        val jwt = snapshot.parseByJwt() ?: return TeamPeopleCredential.Unavailable
        val network = jwt.networkId?.idStr?.takeIf { it == networkId && isTeamMemberId(it) }
            ?: return TeamPeopleCredential.Unavailable
        val user = jwt.userId?.idStr?.takeIf(::isTeamMemberId) ?: return TeamPeopleCredential.Unavailable
        // A converted Team can still have a sign-in without member_id. A user ID cannot
        // supply this claim, and absence alone does not establish a personal network.
        val member = jwt.memberId?.let { id ->
            id.idStr?.takeIf(::isTeamMemberId) ?: return TeamPeopleCredential.Unavailable
        }
        val claim = SidecarCredentialScope(network, user, member)
        if (!sidecarCredentialMatchesScope(snapshot.byJwt, claim) || !current()) return TeamPeopleCredential.Unavailable
        TeamPeopleCredential.Network(claim, jwt.networkName.orEmpty())
    }.getOrDefault(TeamPeopleCredential.Unavailable)
}

private sealed interface TeamPeopleCredential {
    class Network(val claim: SidecarCredentialScope, val networkName: String) : TeamPeopleCredential
    data object SignedOut : TeamPeopleCredential
    data object Unavailable : TeamPeopleCredential
}

private val teamPeopleScopeLost = TeamPeopleRead(TeamPeopleAnswer.ScopeLost)
