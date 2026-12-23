package com.bringyour.network.ui.burner.group

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.burner.BurnerAddressCheck
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerCheck
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerGroup
import com.bringyour.network.ui.burner.BurnerPerson
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSchedule
import com.bringyour.network.ui.burner.BurnerSession
import com.bringyour.network.ui.burner.BurnerSessionScreen
import com.bringyour.network.ui.burner.BurnerTimer
import com.bringyour.network.ui.burner.burnerCheckOf
import com.bringyour.network.ui.burner.burnerNameText
import com.bringyour.network.ui.burner.burnerSuffixOf
import com.bringyour.network.ui.burner.burnerZone

internal sealed interface GroupPlace {
    data object New : GroupPlace
    data class Detail(val address: String) : GroupPlace
    data class AddPeople(val address: String) : GroupPlace
}

internal data class GroupForm(
    val localPart: String = "",
    val displayName: String = "",
    val isPrivate: Boolean = false,
)

internal data class GroupPersonRow(val id: String, val name: String, val address: String, val me: Boolean, val alreadyMember: Boolean = false)

internal data class GroupUi(
    val host: SidecarHostState = SidecarHostState.Off,
    val loading: Boolean = false,
    val ready: Boolean = false,
    val failure: BurnerFailure? = null,
    val peopleFailure: BurnerFailure? = null,
    val group: BurnerGroup? = null,
    val bodyScrollVersion: Long = 0,
    val candidates: List<GroupPersonRow> = emptyList(),
    val members: List<GroupPersonRow> = emptyList(),
    val selected: Set<String> = emptySet(),
    val form: GroupForm = GroupForm(),
    val suffix: String = "",
    val addressCheck: BurnerCheck = BurnerCheck.None,
    val query: String = "",
    val directory: GroupDirectory? = null,
    val peopleScope: GroupPeopleScope = GroupPeopleScope.Unavailable,
    val preview: GroupPreview? = null,
    val previewLoading: Boolean = false,
    val previewFailure: BurnerFailure? = null,
    val result: GroupResult? = null,
    val created: Boolean = false,
    val createdAddress: String = "",
    val deleted: Boolean = false,
    val confirmingDelete: Boolean = false,
    // the person the manager was asked about before they are removed
    val confirmingRemove: GroupPersonRow? = null,
    val busy: Boolean = false,
    val canCreate: Boolean = false,
    val canAdd: Boolean = false,
    val canManage: Boolean = false,
    val canInvite: Boolean = false,
    val inviting: Boolean = false,
    val inviteEmail: String = "",
    val maySendInvitation: Boolean = false,
    val invitation: GroupInvitation? = null,
) {
    override fun toString(): String = "GroupUi"
}

internal class BurnerGroupScreenModel<S : Any>(
    openController: (S, bookChanged: () -> Unit, inboxChanged: () -> Unit, teamChanged: () -> Unit) -> BurnerGroupController,
    post: (() -> Unit) -> Unit,
    private val schedule: BurnerSchedule,
    private val nowMillis: () -> Long,
    private val settings: GroupSettings = GroupSettings.default(),
) {
    var ui by mutableStateOf(GroupUi())
        private set

    private var appSidecar: S? = null
    private var place: GroupPlace = GroupPlace.New
    private var bodyScrollVersion = 0L
    private var book: BurnerBook? = null
    private var directory: GroupDirectory? = null
    private var scopedSelf = ""
    private var pickerScope = GroupPeopleScope.Unavailable
    private var preview: GroupPreview? = null
    private var previewLoading = false
    private var previewFailure: BurnerFailure? = null
    private var bookFailure: BurnerFailure? = null
    private var form = GroupForm()
    private var selected = emptySet<String>()
    private var selectedMe = false
    private var query = ""
    private var checkTimer: BurnerTimer? = null
    private var checkVersion = 0L
    private var check: BurnerCheck = BurnerCheck.None
    private var checkedAddress = ""
    private var result: GroupResult? = null
    private var createdLocalPart: String? = null
    private var deleted = false
    private var deleteTarget: GroupTarget? = null
    // what the open confirmation is of: this member of this very group
    private var removal: GroupAction.Remove? = null
    private var pendingPeople: GroupAction.People? = null
    private var pendingDelete: GroupTarget? = null
    // A hidden detail drops its Book. Same-owner mutations keep the identity that admitted them.
    private var actionAuthority: GroupAuthority? = null
    private var busy = false
    private var actionVersion = 0L
    private var inviting = false
    private var sendingInvite = false
    private var inviteEmail = ""
    private var invitation: GroupInvitation? = null
    private var inviteVersion = 0L

    private val session: BurnerSession<S, BurnerGroupController> = BurnerSession(
        openController = { sidecar, turn ->
            openController(sidecar, { turn { refreshBook() } }, { turn { refreshPreview() } }, { turn { refreshPeople() } })
        },
        post = post,
        schedule = schedule,
        settings = settings.home.session,
        screen = object : BurnerSessionScreen {
            override fun refresh() {
                refreshBook()
                if (check != BurnerCheck.Available) checkAddress()
            }
            override fun pause() = pauseScreen()
            override fun forget() = forgetScreen()
            override fun render() = renderUi()
        },
    )

    private val bookReads = session.reads(ask = BurnerGroupController::book, take = ::takeBook)
    private val scopeReads = session.reads<Pair<String, GroupPeopleScope>>(
        ask = { controller, answer ->
            val self = myMemberId()
            controller.peopleScope(self) { answer(BurnerRead.Ok(self to it)) }
        },
        take = { read ->
            val scoped = (read as? BurnerRead.Ok)?.value
            if (session.visible && scoped != null && scoped.first == myMemberId()) {
                val previous = pickerScope
                scopedSelf = scoped.first
                pickerScope = scoped.second
                if (previous.canSelectPeers && !currentScope().canSelectPeers) {
                    query = ""
                    directory = null
                    result = null
                }
                if (pendingPeople?.let { !hasPeopleAuthority(it) } == true) cancelPendingPeople()
                if (peopleFailure() == null) {
                    selectInitialSelf()
                    keepEligibleSelections()
                }
                checkInviteAuthority()
            }
        },
    )
    private val directoryReads = session.reads<GroupDirectory>(
        ask = { controller, answer ->
            val ids = book?.people.orEmpty().map { it.memberId } + currentGroup()?.members.orEmpty().map { it.memberId }
            controller.directory(myMemberId(), ids.filter(String::isNotEmpty).toSet(), answer)
        },
        take = { result ->
            if (session.visible) {
                val loaded = (result as? BurnerRead.Ok)?.value
                directory = loaded?.takeIf { session.controller?.teamSignInCurrent == true }
                    ?.let { if (it.belongsTo(myMemberId())) it else it.copy(people = emptyMap()) }
                checkInviteAuthority()
            }
        },
    )
    private val previewReads = session.reads<PreviewRead>(
        ask = { controller, answer ->
            val target = currentGroup()?.target()
            if (target == null || !ready() || deleted) {
                answer(BurnerRead.Ok(PreviewRead(null, null)))
            } else {
                previewLoading = true
                previewFailure = null
                renderUi()
                controller.preview(target) { read ->
                    answer(BurnerRead.Ok(PreviewRead(target, read)))
                }
            }
        },
        take = { result ->
            val read = (result as? BurnerRead.Ok)?.value
            if (read?.group != null && ready() && read.group == currentGroup()?.target()) {
                previewLoading = false
                preview = (read.value as? BurnerRead.Ok)?.value
                previewFailure = (read.value as? BurnerRead.Failed)?.failure
            }
        },
    )

    fun setHost(host: SidecarHostState) = session.setHost(host)

    fun setSidecar(sidecar: S?) {
        appSidecar = sidecar
        session.setSidecar(sidecar)
    }

    fun teamSignInChanged() {
        if (session.controller?.teamSignInCurrent == false) {
            // A sign-in can change while the same native Sidecar stays open. Retire the
            // captured API, its queued writes and old Book, then capture the new binding.
            session.setSidecar(null)
            forgetScreen()
            session.setSidecar(appSidecar)
        }
    }

    fun show(next: GroupPlace) {
        val changed = place != next
        if (changed) {
            forgetScreen()
            place = next
        }
        if (changed && session.visible) refreshBook()
        session.setVisible(true)
        renderUi()
    }

    fun hide() = session.setVisible(false)

    fun close() {
        session.close()
        renderUi()
    }

    fun retry() = session.retry()

    fun editLocalPart(value: String) {
        if (!canEditNew()) return
        val text = burnerNameText(value, settings.home)
        if (text == form.localPart) return
        form = form.copy(localPart = text)
        result = null
        stopCheck()
        val at = checkVersion
        if (text.isNotEmpty()) {
            check = BurnerCheck.Checking
            checkTimer = schedule(settings.home.checkDelayMillis) {
                if (at == checkVersion) checkAddress()
            }
        }
        renderUi()
    }

    fun editDisplayName(value: String) {
        if (!canEditNew()) return
        form = form.copy(displayName = value)
        renderUi()
    }

    fun editPrivate(value: Boolean) {
        if (!canEditNew()) return
        form = form.copy(isPrivate = value)
        renderUi()
    }

    fun searchPeople(value: String) {
        if (!canChoose()) return
        query = value
        renderUi()
    }

    fun togglePerson(memberId: String) {
        if (!canChoose() || candidates().none { it.memberId == memberId } || alreadyInGroup(memberId)) return
        selected = if (memberId in selected) selected - memberId else selected + memberId
        renderUi()
    }

    fun checkAddress() {
        if (!canEditNew() || form.localPart.isEmpty() || session.controller == null) return
        stopCheck()
        check = BurnerCheck.Checking
        val text = form.localPart
        val at = checkVersion
        session.call(
            ask = { controller, response -> controller.check(text, response) },
            take = { response: BurnerRead<BurnerAddressCheck> ->
                if (at == checkVersion && session.visible && form.localPart == text) {
                    check = when (response) {
                        is BurnerRead.Ok -> {
                            checkedAddress = response.value.address
                            burnerCheckOf(response.value)
                        }
                        is BurnerRead.Failed -> BurnerCheck.Failed(response.failure.message)
                    }
                    renderUi()
                }
            },
        )
        renderUi()
    }

    fun create() {
        if (!canCreate()) return
        change(GroupAction.Create(form.localPart, form.displayName.trim(), form.isPrivate, selected.toList(), myMemberId()))
    }

    fun addSelected() {
        val group = currentGroup() ?: return
        if (!canAdd()) return
        change(GroupAction.Add(group.target(), selected.toList(), myMemberId()))
    }

    fun askRemove(memberId: String, expectedRepo: String) {
        val group = currentGroup() ?: return
        if (place !is GroupPlace.Detail || group.repoId != expectedRepo) return
        removal = GroupAction.Remove(group.target(), memberId).takeIf { canRemove(it, group) }
        renderUi()
    }

    fun cancelRemove() {
        removal = null
        renderUi()
    }

    /** Removes the person the confirmation named, while they are still in that group and the manager still manages it. */
    fun remove() {
        val asked = removal ?: return
        removal = null
        if (canRemove(asked, currentGroup())) change(asked) else renderUi()
    }

    private fun canRemove(asked: GroupAction.Remove, group: BurnerGroup?) =
        group != null && canManage(group) && namesMember(asked, group)

    private fun namesMember(asked: GroupAction.Remove, group: BurnerGroup?) =
        group?.target() == asked.target && group.members.any { it.memberId == asked.memberId && !it.me }

    fun askDelete() {
        if (place !is GroupPlace.Detail) return
        deleteTarget = currentGroup()?.takeIf(::canManage)?.target()
        renderUi()
    }

    fun cancelDelete() {
        deleteTarget = null
        renderUi()
    }

    fun delete() {
        val group = currentGroup() ?: return
        if (deleteTarget != group.target() || !canManage(group)) return
        deleteTarget = null
        change(GroupAction.Delete(group.target()))
    }

    fun askInvite() {
        if (!canInvite()) return
        inviting = true
        inviteEmail = ""
        result = null
        renderUi()
    }

    fun editInviteEmail(value: String) {
        if (!inviting || !canInvite()) return
        inviteEmail = value
        renderUi()
    }

    fun sendInvite() {
        if (!maySendInvitation()) return
        change(GroupAction.Invite(myMemberId(), inviteEmail.trim()))
    }

    fun dismissInvitation() {
        clearInvitation()
        renderUi()
    }

    fun mayCopy(value: GroupInvitation): Boolean =
        inviteAuthorized() && invitation === value && (value.expiresMillis == 0L || nowMillis() < value.expiresMillis)

    private fun refreshBook() {
        bookReads.read()
    }

    private fun refreshPeople() {
        if (ready()) {
            if (place !is GroupPlace.Detail && peopleFailure() == null) scopeReads.read()
            directoryReads.read()
        }
    }

    private fun refreshPreview() {
        if (place is GroupPlace.Detail && ready() && currentGroup() != null && !deleted) previewReads.read()
    }

    private fun takeBook(response: BurnerRead<BurnerBook>) {
        if (!session.visible) return
        when (response) {
            is BurnerRead.Ok -> {
                session.mailFound()
                bookFailure = response.value.unavailable[BurnerBookPart.GROUPS]
                val previousSelf = myMemberId()
                book = if (bookFailure == null) response.value
                else response.value.copy(groups = book?.groups.orEmpty())
                if (peopleFailure() == null &&
                    ((previousSelf.isNotEmpty() && previousSelf != myMemberId()) ||
                        (scopedSelf.isNotEmpty() && scopedSelf != myMemberId()))
                ) {
                    forgetPeopleScope()
                    selected = emptySet()
                    selectedMe = false
                }
                val group = currentGroup()
                if (bookFailure == null) verifyActionAuthority(group)
                if (peopleFailure() == null && currentScope() != GroupPeopleScope.Unavailable) {
                    selectInitialSelf()
                    keepEligibleSelections()
                }
                if (deleteTarget != group?.target()) deleteTarget = null
                if (removal?.let { namesMember(it, group) } == false) removal = null
                if (group == null || bookFailure != null) clearPreview()
                refreshPeople()
                refreshPreview()
            }
            is BurnerRead.Failed -> {
                bookFailure = response.failure
                clearPreview()
                session.waitForMail(response.failure)
            }
        }
        if (bookFailure != null) {
            deleteTarget = null
            removal = null
        }
        checkInviteAuthority()
    }

    private fun verifyActionAuthority(group: BurnerGroup?) {
        val previous = actionAuthority
        val current = group?.let { GroupAuthority(it.target(), it.manages) }
        // Book may observe the removal before our matching Delete has answered.
        if (current == null && pendingDelete != null && pendingDelete == previous?.target) {
            previewReads.drop()
            return
        }
        actionAuthority = current
        if (previous?.target != current?.target) {
            bodyScrollVersion += 1
            clearPreview()
            previewReads.drop()
            clearGroupActions()
            if (current != null) deleted = false
        } else if (previous?.manages == true && current?.manages != true) {
            clearGroupActions()
            deleted = false
        }
    }

    private fun change(action: GroupAction) {
        if (busy) return
        pendingPeople = action as? GroupAction.People
        val at = ++actionVersion
        val inviteAt = inviteVersion
        busy = true
        pendingDelete = (action as? GroupAction.Delete)?.target
        sendingInvite = action is GroupAction.Invite
        result = null
        val asked = session.act(
            ask = { controller, answer -> controller.change(action, answer) },
            take = { reply: GroupResult ->
                if (at == actionVersion) {
                    actionVersion += 1
                    busy = false
                    pendingDelete = null
                    sendingInvite = false
                    val currentInvite = action !is GroupAction.Invite ||
                        (inviteAt == inviteVersion && inviteAuthorized() && myMemberId() == action.memberId)
                    val currentPeople = action !is GroupAction.People || hasPeopleAuthority(action)
                    pendingPeople = null
                    if (currentInvite && currentPeople) {
                        result = reply.copy(invitation = null)
                        selected = selected - reply.added.toSet()
                        val refusal = reply.outcome as? SidecarAnswer.Refused
                        if (action is GroupAction.Invite && refusal != null && refusal.code in teamAuthorityRefusals) {
                            directory = null
                            clearInvitation()
                        }
                        if (reply.outcome is SidecarAnswer.Done) when (action) {
                            is GroupAction.Create -> createdLocalPart = action.localPart
                            is GroupAction.Delete -> deleted = true
                            is GroupAction.Invite -> {
                                invitation = reply.invitation
                                inviting = false
                                inviteEmail = ""
                            }
                            else -> Unit
                        }
                    }
                    if (action is GroupAction.Create && (reply.outcome as? SidecarAnswer.Refused)?.code == BurnerFailure.CODE_TAKEN) {
                        check = BurnerCheck.Refused(com.bringyour.network.R.string.burner_check_taken)
                    }
                    if (action !is GroupAction.Invite) refreshBook()
                    renderUi()
                }
            },
        )
        if (!asked) {
            cancelPendingPeople()
            busy = false
            pendingDelete = null
            sendingInvite = false
        }
        renderUi()
    }

    private fun peopleFailure() = book?.unavailable?.get(BurnerBookPart.PEOPLE)

    private fun myMemberId(): String = book?.groupSelf().orEmpty()

    private fun currentScope(): GroupPeopleScope =
        if (session.controller?.teamSignInCurrent == true && scopedSelf.isNotEmpty() && scopedSelf == myMemberId()) pickerScope
        else GroupPeopleScope.Unavailable

    private fun hasPeopleAuthority(action: GroupAction.People): Boolean =
        action.dispatch.active && action.actorId == myMemberId() && currentScope() != GroupPeopleScope.Unavailable &&
            (currentScope().canSelectPeers || action.memberIds.all { it == action.actorId })

    private fun cancelPendingPeople() {
        val pending = pendingPeople ?: return
        pending.dispatch.cancel()
        pendingPeople = null
        actionVersion += 1
        busy = false
    }

    private fun selectInitialSelf() {
        val self = myMemberId()
        if (place == GroupPlace.New && !selectedMe && self.isNotEmpty() && currentScope() != GroupPeopleScope.Unavailable) {
            selected = setOf(self)
            selectedMe = true
        }
    }

    private fun alreadyInGroup(id: String): Boolean =
        place is GroupPlace.AddPeople && currentGroup()?.members.orEmpty().any { it.memberId == id }

    private fun keepEligibleSelections() {
        selected = selected.intersect(candidates().filterNot { alreadyInGroup(it.memberId) }.map { it.memberId }.toSet())
    }

    private fun candidates(): List<BurnerPerson> {
        if (peopleFailure() != null || place is GroupPlace.Detail) return emptyList()
        val self = myMemberId()
        val scope = currentScope()
        if (self.isEmpty() || scope == GroupPeopleScope.Unavailable) return emptyList()
        val team = scope.canSelectPeers
        return book?.people.orEmpty().filter {
            it.memberId.isNotEmpty() && if (team) !alreadyInGroup(it.memberId) else it.me && it.memberId == self
        }.distinctBy { it.memberId }
    }

    private fun personRow(id: String, addresses: List<String>, me: Boolean): GroupPersonRow {
        val mayUseDirectory = place is GroupPlace.Detail || currentScope() == GroupPeopleScope.MemberTeam
        val team = directory?.takeIf { mayUseDirectory && it.belongsTo(myMemberId()) && session.controller?.teamSignInCurrent == true }
            ?.people?.get(id)
        val address = addresses.firstOrNull { it.isNotBlank() }.orEmpty()
        return GroupPersonRow(id, team?.displayName.orEmpty().ifEmpty { team?.email.orEmpty() }, address, me)
    }

    private fun ready(): Boolean = session.visible && session.controller != null && session.owner.isNotEmpty() &&
        book != null && bookFailure == null

    private fun manages(group: BurnerGroup): Boolean = ready() && !deleted &&
        group.manages && group.localPart.isNotBlank() && group.repoId.isNotBlank()

    private fun canManage(group: BurnerGroup): Boolean = !busy && manages(group)

    private fun canEditNew(): Boolean = place == GroupPlace.New && ready() && !busy && createdLocalPart == null

    private fun canChoose(): Boolean = when (place) {
        GroupPlace.New -> canEditNew()
        is GroupPlace.AddPeople -> currentGroup()?.let(::canManage) == true
        is GroupPlace.Detail -> false
    }

    private fun selectionsKnown() =
        currentScope() != GroupPeopleScope.Unavailable && peopleFailure() == null &&
            candidates().filterNot { alreadyInGroup(it.memberId) }.map { it.memberId }.containsAll(selected)

    private fun canCreate(): Boolean = canEditNew() && check == BurnerCheck.Available && selectionsKnown()

    private fun canAdd(): Boolean =
        place is GroupPlace.AddPeople && canChoose() && selected.isNotEmpty() && selectionsKnown()

    private fun inviteAuthorized(): Boolean {
        if (!ready() || currentScope() != GroupPeopleScope.MemberTeam) return false
        val team = directory ?: return false
        if (!team.canInvite || !team.belongsTo(myMemberId())) return false
        return when (place) {
            GroupPlace.New -> createdLocalPart == null
            is GroupPlace.AddPeople -> currentGroup()?.let(::manages) == true
            is GroupPlace.Detail -> false
        }
    }

    private fun canInvite(): Boolean = !busy && inviteAuthorized()

    private fun maySendInvitation(): Boolean {
        val text = inviteEmail.trim()
        val at = text.indexOf('@')
        return inviting && canInvite() && at > 0 && at == text.lastIndexOf('@') && at < text.lastIndex &&
            text.none { it.isWhitespace() || it == '\u0000' }
    }

    private fun currentGroup(): BurnerGroup? {
        val address = when (val here = place) {
            is GroupPlace.AddPeople -> here.address
            is GroupPlace.Detail -> here.address
            GroupPlace.New -> return null
        }
        return book?.groups?.firstOrNull { it.address.equals(address, ignoreCase = true) }
    }

    private fun stopCheck() {
        checkVersion += 1
        checkTimer?.cancel()
        checkTimer = null
        check = BurnerCheck.None
        checkedAddress = ""
    }

    private fun clearInvitation() {
        inviteVersion += 1
        if (sendingInvite) {
            sendingInvite = false
            actionVersion += 1
            busy = false
        }
        inviting = false
        inviteEmail = ""
        invitation = null
    }

    private fun checkInviteAuthority() {
        if ((inviting || invitation != null) && !inviteAuthorized()) clearInvitation()
    }

    private fun clearGroupActions() {
        cancelPendingPeople()
        clearInvitation()
        actionVersion += 1
        selected = emptySet()
        query = ""
        deleteTarget = null
        removal = null
        pendingDelete = null
        result = null
        busy = false
    }

    private fun forgetPeopleScope() {
        cancelPendingPeople()
        scopedSelf = ""
        pickerScope = GroupPeopleScope.Unavailable
        directory = null
        query = ""
        scopeReads.drop()
        directoryReads.drop()
    }

    private fun pauseScreen() {
        forgetPeopleScope()
        clearInvitation()
        stopCheck()
        deleteTarget = null
        removal = null
        clearPreview()
        if (place is GroupPlace.Detail) clearBook()
    }

    private fun clearPreview() {
        preview = null
        previewLoading = false
        previewFailure = null
    }

    private fun clearBook() {
        book = null
        directory = null
        bookFailure = null
        bookReads.drop()
        previewReads.drop()
        directoryReads.drop()
    }

    private fun forgetScreen() {
        pauseScreen()
        bodyScrollVersion += 1
        actionVersion += 1
        actionAuthority = null
        clearBook()
        form = GroupForm()
        selected = emptySet()
        selectedMe = false
        query = ""
        result = null
        createdLocalPart = null
        deleted = false
        pendingDelete = null
        busy = false
    }

    private fun renderUi() {
        val show = session.visible && sidecarSurfaceShows(session.host)
        val waiting = session.waitsForMail(bookFailure)
        val group = currentGroup()?.takeIf { show && bookFailure == null }
        val people = if (show) candidates().map {
            personRow(it.memberId, it.addresses, it.me).copy(alreadyMember = alreadyInGroup(it.memberId))
        } else emptyList()
        val filter = query.trim()
        val zone = book?.let(::burnerZone).orEmpty()
        val showActionReceipt = place !is GroupPlace.Detail || (show && book != null && bookFailure == null)
        val members = group?.members.orEmpty().map { personRow(it.memberId, it.addresses, it.me) }
        ui = GroupUi(
            host = session.host,
            loading = show && session.controller != null && (waiting || (bookFailure == null && book == null)),
            ready = ready(),
            failure = bookFailure?.takeUnless { waiting },
            peopleFailure = peopleFailure(),
            group = group,
            bodyScrollVersion = bodyScrollVersion,
            candidates = people.filter {
                filter.isEmpty() || it.name.contains(filter, ignoreCase = true) ||
                    it.address.contains(filter, ignoreCase = true) || it.id.contains(filter, ignoreCase = true)
            },
            members = members,
            selected = if (currentScope() == GroupPeopleScope.Unavailable && peopleFailure() == null) emptySet() else selected,
            form = form,
            suffix = burnerSuffixOf(checkedAddress).ifEmpty { zone.takeIf(String::isNotEmpty)?.let { "@$it" }.orEmpty() },
            addressCheck = check,
            query = query,
            directory = directory?.takeIf {
                show && (place is GroupPlace.Detail || currentScope() == GroupPeopleScope.MemberTeam) &&
                    it.belongsTo(myMemberId()) && session.controller?.teamSignInCurrent == true
            },
            peopleScope = currentScope(),
            preview = preview.takeIf { group != null },
            previewLoading = group != null && previewLoading,
            previewFailure = previewFailure.takeIf { group != null },
            result = result.takeIf { showActionReceipt },
            created = createdLocalPart != null,
            createdAddress = book?.groups?.firstOrNull { it.localPart == createdLocalPart }?.address.orEmpty(),
            deleted = deleted && showActionReceipt,
            confirmingDelete = deleteTarget != null,
            confirmingRemove = removal?.let { asked -> members.firstOrNull { it.id == asked.memberId } },
            busy = busy,
            canCreate = canCreate(),
            canAdd = canAdd(),
            canManage = group?.let(::canManage) == true,
            canInvite = canInvite(),
            inviting = inviting,
            inviteEmail = inviteEmail,
            maySendInvitation = maySendInvitation(),
            invitation = invitation,
        )
    }

    private data class PreviewRead(val group: GroupTarget?, val value: BurnerRead<GroupPreview>?)

    private data class GroupAuthority(val target: GroupTarget, val manages: Boolean)
}
