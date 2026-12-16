package com.bringyour.network.ui.burner.group

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarCredentialScope
import com.bringyour.network.sidecar.sidecarCredentialMatchesScope
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.ui.burner.BurnerAddressCheck
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerHears
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerMailJson
import com.bringyour.network.ui.burner.BurnerMailListener
import com.bringyour.network.ui.burner.BurnerMailSettings
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.SdkBurnerMail
import com.bringyour.network.ui.burner.burnerSchedule
import com.bringyour.network.ui.account.team.isTeamMemberId
import com.bringyour.sdk.Api
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarTeam
import com.bringyour.sdk.SidecarTeamListener
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject

@HiltViewModel
class BurnerGroupViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    deviceManager: DeviceManager,
) : ViewModel() {
    private val mailWorker = Executors.newSingleThreadExecutor { Thread(it, "burner-groups-mail") }
    private val teamWorker = Executors.newSingleThreadExecutor { Thread(it, "burner-groups-team") }
    internal val settings = GroupSettings.default()
    internal val model = BurnerGroupScreenModel<Sidecar>(
        openController = { sidecar, bookChanged, inboxChanged, teamChanged ->
            SdkGroupController(
                sidecar, access.teamSignIn(sidecar), deviceManager.device, access.teamNetworkId(sidecar),
                mailWorker, teamWorker, settings,
                bookChanged, inboxChanged, teamChanged,
            )
        },
        post = { block -> viewModelScope.launch { block() } },
        schedule = burnerSchedule(viewModelScope),
        nowMillis = System::currentTimeMillis,
        settings = settings,
    )

    init {
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch { access.sidecar.collect { model.setSidecar(it) } }
        viewModelScope.launch { access.teamSignInChanges.collect { model.teamSignInChanged() } }
    }

    override fun onCleared() {
        model.close()
        mailWorker.shutdown()
        teamWorker.shutdown()
        super.onCleared()
    }
}

private class SdkGroupController(
    private val sidecar: Sidecar,
    private val signIn: SidecarSignInBinding<Api>?,
    private val device: DeviceLocal?,
    private val networkId: String?,
    mailWorker: ExecutorService,
    private val teamWorker: ExecutorService,
    private val settings: GroupSettings,
    bookChanged: () -> Unit,
    inboxChanged: () -> Unit,
    private val teamChanged: () -> Unit,
) : BurnerGroupController {
    private val mail = SdkBurnerMail(
        sidecar,
        mailWorker,
        object : BurnerMailListener {
            override fun onBookChanged() = bookChanged()
            override fun onInboxChanged() = Unit
        },
        setOf(BurnerHears.BOOK),
    )
    private val inbox = SdkBurnerMail(
        sidecar,
        mailWorker,
        object : BurnerMailListener {
            override fun onBookChanged() = Unit
            override fun onInboxChanged() = inboxChanged()
        },
        setOf(BurnerHears.INBOX),
    )
    private val mailSettings = BurnerMailSettings.default()
    private val teamSubs = SidecarSubs()
    private var team: SidecarTeam? = null
    @Volatile private var closed = false

    override val owner: String get() = mail.owner
    override val teamSignInCurrent: Boolean get() = !closed && signIn?.current == true

    override fun watchComponents(changed: () -> Unit) = mail.watchComponents(changed)

    override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) =
        mail.read(answer) { BurnerJson.book(it.book().state()) }

    override fun check(localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit) =
        mail.read(answer) { BurnerJson.check(it.book().checkAddress(localPart)) }

    // The network credential is retained beside the running device token. Read its typed
    // claims and raw bytes from one snapshot on the worker, bound to the open app Sidecar.
    private fun credential(): SidecarCredentialScope? {
        val api = signIn?.api() ?: return null
        if (!api.hasNetworkCredential() || api.hasAccountSignInNotice()) return null
        val snapshot = device?.networkSpace?.asyncLocalState?.localState?.authStateSnapshot ?: return null
        if (snapshot.accountSignInRequired) return null
        val jwt = snapshot.parseByJwt() ?: return null
        val network = jwt.networkId?.idStr?.takeIf { it == networkId && isTeamMemberId(it) } ?: return null
        val user = jwt.userId?.idStr?.takeIf(::isTeamMemberId) ?: return null
        val member = jwt.memberId?.let { it.idStr?.takeIf(::isTeamMemberId) ?: return null }
        return SidecarCredentialScope(network, user, member).takeIf {
            sidecarCredentialMatchesScope(snapshot.byJwt, it) && teamSignInCurrent
        }
    }

    private fun readPeopleScope(expectedMemberId: String): GroupPeopleScope {
        if (expectedMemberId.isEmpty()) return GroupPeopleScope.Unavailable
        val claim = credential() ?: return GroupPeopleScope.Unavailable
        if (claim.memberId != null) {
            return if (claim.memberId == expectedMemberId) GroupPeopleScope.MemberTeam else GroupPeopleScope.Unavailable
        }
        // A standing directory proves Team. Its absence also occurs before a converted
        // Team's directory is ready, so it cannot prove the network is personal (AN-117).
        val standing = sidecar.directory != null
        if (credential() != claim) return GroupPeopleScope.Unavailable
        return if (standing) GroupPeopleScope.StandingTeam else GroupPeopleScope.Memberless
    }

    override fun peopleScope(expectedMemberId: String, answer: (GroupPeopleScope) -> Unit) {
        teamWorker.executeOrDrop {
            answer(runCatching { readPeopleScope(expectedMemberId) }.getOrDefault(GroupPeopleScope.Unavailable))
        }
    }

    override fun directory(expectedMemberId: String, memberIds: Set<String>, answer: (BurnerRead<GroupDirectory>) -> Unit) {
        teamWorker.executeOrDrop {
            val result = runCatching {
                if (expectedMemberId.isEmpty() || credential()?.memberId != expectedMemberId) {
                    return@runCatching BurnerRead.Failed(unavailable())
                }
                val controller = teamForSession() ?: return@runCatching BurnerRead.Failed(unavailable())
                val state = BurnerGroupJson.directory(controller.state())
                if (state.networkId != networkId) return@runCatching BurnerRead.Failed(unavailable())
                // Only member-bound pages supply labels. State carries the cached role and identity.
                readGroupDirectory(state, expectedMemberId, memberIds, settings.teamPageLimit) { after ->
                    if (teamSignInCurrent) {
                        BurnerGroupJson.members(controller.membersForMember(expectedMemberId, BurnerGroupJson.teamPage(after)))
                    } else {
                        BurnerRead.Failed(BurnerFailure("session_changed", ""))
                    }
                }
            }.getOrElse { BurnerRead.Failed(unavailable()) }
            answer(if (teamSignInCurrent) result else BurnerRead.Failed(unavailable()))
        }
    }

    private fun teamForSession(): SidecarTeam? {
        val networkApi = signIn?.api() ?: return null
        return team ?: sidecar.team().also { opened ->
            opened.setApi(networkApi)
            teamSubs.add { opened.addListener(SidecarTeamListener { runCatching { teamChanged() } }) }
            team = opened
        }
    }

    override fun preview(target: GroupTarget, answer: (BurnerRead<GroupPreview>) -> Unit) =
        inbox.read(answer) { mail ->
            val controller = mail.inbox()
            readGroupPreview(target, settings, mailSettings) { request ->
                BurnerMailJson.page(controller.list(BurnerMailJson.listRequest(request)))
            }
        }

    override fun change(action: GroupAction, answer: (GroupResult) -> Unit) {
        if (action is GroupAction.Invite) {
            teamWorker.executeOrDrop {
                val result = runCatching {
                    val controller = teamForSession() ?: return@runCatching refused(unavailable())
                    inviteFailure(controller, action.memberId)?.let { return@runCatching refused(it) }
                    val response = controller.inviteForMember(action.memberId, BurnerGroupJson.request(action))
                    val receipt = BurnerGroupJson.result(action, response)
                    if (receipt.invitation != null) {
                        inviteFailure(controller, action.memberId)?.let { return@runCatching refused(it) }
                    }
                    receipt
                }.getOrElse { refused(BurnerFailure(SidecarAnswers.CODE_ERROR, "")) }
                answer(if (teamSignInCurrent) result else refused(unavailable()))
            }
            return
        }
        mail.ask(refuse = { answer(refused(it)) }) { opened ->
            val book = opened.book()
            if (action is GroupAction.Existing || action is GroupAction.People) {
                val current = (BurnerJson.book(book.state()) as? BurnerRead.Ok)?.value
                if (current == null ||
                    (action is GroupAction.Existing && (BurnerBookPart.GROUPS in current.unavailable ||
                        current.groups.none { it.manages && it.target() == action.target })) ||
                    (action is GroupAction.People && !current.allowsGroupPeople(action, readPeopleScope(action.actorId)))
                ) {
                    answer(refused(BurnerFailure("group_changed", "")))
                    return@ask
                }
            }
            val request = BurnerGroupJson.request(action)
            if (action is GroupAction.People && (!action.dispatch.active || !teamSignInCurrent)) {
                answer(refused(BurnerFailure("session_changed", "")))
                return@ask
            }
            val response = when (action) {
                is GroupAction.Create -> book.createGroup(request)
                is GroupAction.Add -> book.addGroupMembers(request)
                is GroupAction.Remove -> book.removeGroupMember(request)
                is GroupAction.Delete -> book.deleteAddress(request)
                is GroupAction.Invite -> error("team invite is not a mail action")
            }
            answer(BurnerGroupJson.result(action, response))
        }
    }

    override fun close() {
        closed = true
        mail.close()
        inbox.close()
        teamWorker.executeOrDrop { teamSubs.close() }
    }

    private fun inviteFailure(controller: SidecarTeam, expectedMemberId: String): BurnerFailure? {
        if (expectedMemberId.isEmpty() || credential()?.memberId != expectedMemberId) return BurnerFailure("session_changed", "")
        val state = BurnerGroupJson.directory(controller.state())
        val code = when {
            state.networkId != networkId -> "wrong_network"
            !state.signedIn -> "signed_out"
            !state.belongsTo(expectedMemberId) -> "wrong_member"
            !state.canInvite -> "role"
            else -> return null
        }
        return BurnerFailure(code, "")
    }

    private fun refused(failure: BurnerFailure) = GroupResult(
        SidecarAnswer.Refused(
            failure.code,
            failure.message.takeUnless { failure.code == SidecarAnswers.CODE_ERROR }.orEmpty(),
        ),
    )

    private fun unavailable() = BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "")
}
