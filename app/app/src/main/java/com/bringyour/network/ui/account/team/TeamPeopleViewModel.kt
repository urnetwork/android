package com.bringyour.network.ui.account.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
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
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The current route and its resumed lifecycle are checked on the main thread. */
internal class TeamPeopleDestination(val current: () -> Boolean)

@HiltViewModel
internal class TeamPeopleViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val deviceManager: DeviceManager,
    gate: SidecarAppGate,
) : ViewModel() {
    val shellOpen = gate.open

    private val visible = MutableStateFlow<TeamPeopleDestination?>(null)
    private val model = TeamPeopleModel(TeamPeopleProof::current)
    private var origin: TeamPeopleOrigin? = null
    private var reader: Job? = null

    val ui: TeamPeopleUi get() = model.ui

    init {
        viewModelScope.launch {
            combine(visible, host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _, _ -> Unit
            }.collect { bind() }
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

    fun openPeople() = request(model::openPeople)

    fun closePeople(): Boolean {
        if (!destinationCurrent() || !model.ui.peopleOpen || !model.closePeople()) return false
        reader?.cancel()
        return true
    }

    fun next() = request(model::next)

    fun previous() = request(model::previous)

    fun retry() {
        if (!destinationCurrent()) return
        if (origin?.current() != true) bind() else request(model::retry)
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

        if (!sidecarSurfaceRuns(hostState)) {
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

        val source = TeamPeopleOrigin(sidecar, device, signIn, api) {
            visible.value === destination && shellOpen.value && host.state.value == hostState &&
                access.sidecar.value === sidecar && deviceManager.device === device
        }
        origin = source
        read(source, model.start())
    }

    private fun currentNotice(device: DeviceLocal): Boolean =
        runCatching { device.api.hasAccountSignInNotice() }.getOrDefault(false) && deviceManager.device === device

    private fun read(source: TeamPeopleOrigin, request: TeamPeopleRequest<TeamPeopleProof>) {
        reader?.cancel()
        reader = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { source.read(request, access) }
            if (!request.active) return@launch
            if (!destinationCurrent() || origin !== source || !source.current()) {
                if (origin === source) origin = null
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
            if (currentAnswer == TeamPeopleAnswer.SignedOut || currentAnswer == TeamPeopleAnswer.ScopeLost ||
                currentAnswer == TeamPeopleAnswer.RoleRefused
            ) {
                origin = null
            }
        }
    }

    private fun release() {
        origin = null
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

private class TeamPeopleProof(val origin: TeamPeopleOrigin, val enrollment: SidecarMemberEnrollment) {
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
    private val sameOwner: () -> Boolean,
) {
    // DeviceLocal's API is fixed at construction. Its freshly returned JNI proxies cannot
    // be compared with Kotlin equality, so the exact device and sign-in own this captured API.
    fun current(): Boolean = sameOwner() && signIn.current

    fun hasSignInNotice(): Boolean = runCatching { api.hasAccountSignInNotice() }.getOrDefault(false)

    fun hasCurrentCredential(): Boolean =
        runCatching { api.hasNetworkCredential() && !api.hasAccountSignInNotice() }.getOrDefault(false)

    fun read(request: TeamPeopleRequest<TeamPeopleProof>, access: SidecarSdkAccess): TeamPeopleRead {
        if (!request.active || !current()) return teamPeopleScopeLost
        val credential = credential()
        if (credential == TeamPeopleCredential.SignedOut) return TeamPeopleRead(TeamPeopleAnswer.SignedOut)
        val claim = (credential as? TeamPeopleCredential.Member)?.claim ?: return teamPeopleScopeLost
        val memberId = requireNotNull(claim.memberId)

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
        if (!verifiedAfter || (after as? TeamPeopleCredential.Member)?.claim != claim) return teamPeopleScopeLost
        return TeamPeopleRead(answer, proof)
    }

    private fun credential(): TeamPeopleCredential = runCatching {
        if (hasSignInNotice()) return TeamPeopleCredential.SignedOut
        val snapshot = device.networkSpace?.asyncLocalState?.localState?.authStateSnapshot
            ?: return TeamPeopleCredential.Unavailable
        if (snapshot.accountSignInRequired) return TeamPeopleCredential.SignedOut
        val jwt = snapshot.parseByJwt() ?: return TeamPeopleCredential.Unavailable
        val network = jwt.networkId?.idStr?.takeIf(::isTeamMemberId) ?: return TeamPeopleCredential.Unavailable
        val user = jwt.userId?.idStr?.takeIf(::isTeamMemberId) ?: return TeamPeopleCredential.Unavailable
        // A converted Team can still have a sign-in without member_id. A user ID cannot
        // supply this claim, and absence alone does not establish a personal network.
        val member = jwt.memberId?.idStr?.takeIf(::isTeamMemberId) ?: return TeamPeopleCredential.Unavailable
        val claim = SidecarCredentialScope(network, user, member)
        if (sidecarCredentialMatchesScope(snapshot.byJwt, claim)) TeamPeopleCredential.Member(claim)
        else TeamPeopleCredential.Unavailable
    }.getOrDefault(TeamPeopleCredential.Unavailable)
}

private sealed interface TeamPeopleCredential {
    class Member(val claim: SidecarCredentialScope) : TeamPeopleCredential
    data object SignedOut : TeamPeopleCredential
    data object Unavailable : TeamPeopleCredential
}

private val teamPeopleScopeLost = TeamPeopleRead(TeamPeopleAnswer.ScopeLost)
