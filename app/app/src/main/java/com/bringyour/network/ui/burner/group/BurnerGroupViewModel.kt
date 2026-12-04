package com.bringyour.network.ui.burner.group

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import com.bringyour.network.ui.burner.BurnerFolder
import com.bringyour.network.ui.burner.BurnerHears
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerListRequest
import com.bringyour.network.ui.burner.BurnerMailJson
import com.bringyour.network.ui.burner.BurnerMailListener
import com.bringyour.network.ui.burner.BurnerMailSettings
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.SdkBurnerMail
import com.bringyour.network.ui.burner.burnerCount
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.burnerSchedule
import com.bringyour.network.ui.burner.burnerSender
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarTeam
import com.bringyour.sdk.SidecarTeamListener
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class BurnerGroupViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) : ViewModel() {
    private val mailWorker = Executors.newSingleThreadExecutor { Thread(it, "burner-groups-mail") }
    private val teamWorker = Executors.newSingleThreadExecutor { Thread(it, "burner-groups-team") }
    internal val settings = GroupSettings.default()
    internal val model = BurnerGroupScreenModel<Sidecar>(
        openController = { sidecar, bookChanged, inboxChanged, teamChanged ->
            SdkGroupController(
                sidecar, access.teamSignIn(sidecar), mailWorker, teamWorker, settings,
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

    override val owner: String get() = mail.owner
    override val teamSignInCurrent: Boolean get() = signIn?.current == true

    override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) =
        mail.read(answer) { BurnerJson.book(it.book().state()) }

    override fun check(localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit) =
        mail.read(answer) { BurnerJson.check(it.book().checkAddress(localPart)) }

    override fun directory(expectedMemberId: String, memberIds: Set<String>, answer: (BurnerRead<GroupDirectory>) -> Unit) {
        teamWorker.executeOrDrop {
            val result = runCatching {
                val controller = teamForSession() ?: return@runCatching BurnerRead.Failed(unavailable())
                val state = BurnerGroupJson.directory(controller.state())
                if (!state.belongsTo(expectedMemberId) || memberIds.isEmpty()) return@runCatching BurnerRead.Ok(state)

                // Only member-bound pages supply labels. State carries the cached role and identity.
                val people = mutableMapOf<String, GroupTeamMember>()
                var cursor = ""
                for (pageIndex in 0 until settings.teamPageLimit) {
                    if (!teamSignInCurrent) return@runCatching BurnerRead.Failed(unavailable())
                    val response = controller.membersForMember(expectedMemberId, BurnerGroupJson.teamPage(cursor))
                    val page = when (val read = BurnerGroupJson.members(response)) {
                        is BurnerRead.Ok -> read.value
                        is BurnerRead.Failed -> {
                            if (read.failure.code in teamSignInRefusals) return@runCatching read
                            break
                        }
                    }
                    page.members.filter { it.id in memberIds }.associateByTo(people) { it.id }
                    val next = page.members.lastOrNull()?.id.orEmpty()
                    if (!page.more || next.isEmpty() || next == cursor || people.size == memberIds.size) break
                    cursor = next
                }
                BurnerRead.Ok(state.copy(people = people))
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

    override fun preview(address: String, answer: (BurnerRead<GroupPreview>) -> Unit) =
        inbox.read(answer) { mail ->
            val controller = mail.inbox()
            val request = BurnerListRequest(BurnerFolder.INBOX, address, "", settings.previewLimit)
            val page = BurnerMailJson.page(controller.list(BurnerMailJson.listRequest(request)))
            if (page is BurnerRead.Failed) return@read page
            val unread = runCatching { BurnerJson.unread(controller.state()) as? BurnerRead.Ok }.getOrNull()?.value
            val count = unread?.let {
                burnerCount(it.addresses[address.lowercase(Locale.ROOT)] ?: 0, it.complete, settings.home)
            }
            val recent = (page as BurnerRead.Ok).value.mail.filter { it.address.equals(address, ignoreCase = true) }.map {
                GroupPreviewMessage(it.id, burnerSender(it.from, mailSettings).shown, burnerLine(it.subject), !it.seen)
            }
            BurnerRead.Ok(GroupPreview(count, recent))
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
            if (action is GroupAction.Existing) {
                val current = (BurnerJson.book(book.state()) as? BurnerRead.Ok)?.value
                if (current == null || BurnerBookPart.GROUPS in current.unavailable ||
                    current.groups.none { it.manages && it.target() == action.target }
                ) {
                    answer(refused(BurnerFailure("group_changed", "")))
                    return@ask
                }
            }
            val request = BurnerGroupJson.request(action)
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
        mail.close()
        inbox.close()
        teamWorker.executeOrDrop { teamSubs.close() }
    }

    private fun inviteFailure(controller: SidecarTeam, expectedMemberId: String): BurnerFailure? {
        if (!teamSignInCurrent) return unavailable()
        val state = BurnerGroupJson.directory(controller.state())
        if (!state.belongsTo(expectedMemberId)) return unavailable()
        return if (state.canInvite) null else BurnerFailure("role", "")
    }

    private fun refused(failure: BurnerFailure) = GroupResult(
        SidecarAnswer.Refused(
            failure.code,
            failure.message.takeUnless { failure.code == SidecarAnswers.CODE_ERROR }.orEmpty(),
        ),
    )

    private fun unavailable() = BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "")
}

private val teamSignInRefusals = setOf("closed", "credential", "session_changed", "signed_out", "wrong_member", "wrong_network")
