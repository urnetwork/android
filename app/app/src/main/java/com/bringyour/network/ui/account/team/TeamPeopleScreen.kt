package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What the people's pages ask for. */
internal interface TeamPeopleActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun atNewest(atNewest: Boolean) = Unit
    fun search(query: String) = Unit
    fun open(memberId: String) = Unit
    fun remove(memberId: String) = Unit
    fun changeRole(memberId: String) = Unit
    fun confirmRemoval(id: Long) = Unit
    fun losesKeys(id: Long, loses: Boolean) = Unit
    fun closeRemoval(id: Long) = Unit

    /** Ends a person's access, after the question. */
    fun suspend(memberId: String) = Unit
    fun restore(memberId: String) = Unit
    fun closeSuspension() = Unit
}

/** The people (TM1's list), one of them, and a removal over either. */
@Composable
internal fun TeamPeoplePage(viewModel: TeamViewModel, onBack: () -> Unit) {
    val page = viewModel.people
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamPeopleActions {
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

            override fun search(query: String) {
                page.controller?.setQuery(query)
            }

            override fun open(memberId: String) = viewModel.openPerson(memberId)

            override fun remove(memberId: String) {
                page.controller?.openRemoval(memberId)
            }

            override fun changeRole(memberId: String) {
                page.controller?.openRoleChange(memberId)
            }

            override fun confirmRemoval(id: Long) {
                page.controller?.confirmRemoval(id)
            }

            override fun losesKeys(id: Long, loses: Boolean) {
                page.controller?.setRemovalLosesKeys(id, loses)
            }

            override fun closeRemoval(id: Long) {
                page.controller?.cancelRemoval(id)
            }

            override fun suspend(memberId: String) {
                page.controller?.suspendPerson(memberId)
            }

            override fun restore(memberId: String) {
                page.controller?.restorePerson(memberId)
            }

            override fun closeSuspension() {
                page.controller?.closeSuspension()
            }
        }
    }
    val role = remember(viewModel) {
        object : TeamRoleChangeActions {
            override fun choose(id: Long, roleId: String) {
                page.controller?.chooseRole(id, roleId)
            }

            override fun losesKeys(id: Long, loses: Boolean) {
                page.controller?.setRoleChangeLosesKeys(id, loses)
            }

            override fun confirm(id: Long) {
                page.controller?.confirmRoleChange(id)
            }

            override fun close(id: Long) {
                page.controller?.cancelRoleChange(id)
            }
        }
    }
    LaunchedEffect(page.holder) { viewModel.peopleOpened() }
    // the person's row says what became of it
    val suspended = ui?.suspension?.stateId == Sdk.SidecarTeamStepDone
    LaunchedEffect(suspended) { if (suspended) actions.closeSuspension() }
    val host = viewModel.hostState.now()
    if (viewModel.places.last() == TeamPlace.Person) {
        TeamPersonFrame(ui, host, actions, onBack)
    } else {
        TeamPeopleFrame(ui, host, actions, onBack)
    }
    ui?.removal?.let { TeamRemovalSheet(it, actions, first = ui.removalsFirst(it)) }
    ui?.roleChange?.let { TeamRoleChangeSheet(it, role) }
}

/** Every person of the Team in its frame, drawn from state alone. */
@Composable
internal fun TeamPeopleFrame(ui: TeamPeopleUi?, host: SidecarHostState, actions: TeamPeopleActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.team_people_empty),
        failed = stringResource(R.string.team_failed),
        notAllowed = stringResource(R.string.team_people_role_refused),
        unavailable = teamSignInWords(read),
    )
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.query.orEmpty())) }
    KitSearchAgain(ui?.query?.takeIf { ui.showSearch }, { query.text }, actions::search)
    val searchLabel = stringResource(R.string.team_people_search)
    val short = teamAdminsShort(ui?.adminsStandingId.orEmpty())
    val oneOwner = if (ui?.oneOwner == true) stringResource(R.string.team_one_owner_advice) else null
    KitScreen(title = stringResource(R.string.team_people), onBack = onBack) {
        KitWindowList(
            window = ui?.people ?: noPeople,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            onFollowing = actions::atNewest,
            head = {
                short?.let { block("admins-short") { KitMessage(it, inCard = true) } }
                accessChange(ui?.suspension, actions)
                ui?.owedMemberIds?.forEach { memberId -> block("owed:$memberId") { TeamRemovalOwed(memberId, ui, actions) } }
                oneOwner?.let { note(it, key = "one-owner") }
                if (ui?.showSearch == true) {
                    block("search") {
                        KitSearch(
                            value = query,
                            onChange = {
                                query = it
                                actions.search(it.text)
                            },
                            label = searchLabel,
                        )
                    }
                }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {}
            },
        ) { person ->
            KitRow(
                title = teamPersonName(person.email),
                modifier = Modifier.semantics { isSensitiveData = true },
                supporting = person.facts(),
                end = KitEnd.Go(),
                onClick = { actions.open(person.key) },
            )
        }
    }
}

private val noPeople = KitWindow<TeamPerson>(emptyList(), KitNewest.First)

// the person's own mark, what tells one without an address apart, the role, and what is not finished about them
@Composable
private fun TeamPerson.facts(): String? = kitFacts(
    if (me) stringResource(R.string.team_people_you) else null,
    teamPersonId(email, key),
    stringResource(teamRole(roleId)),
    standing(),
    if (waitingForSeat) stringResource(R.string.team_seat_waiting) else null,
)

// whoever is suspended waits for nobody's approval
@Composable
private fun TeamPerson.standing(): String? = when {
    suspended -> stringResource(R.string.team_suspended)
    pending -> stringResource(R.string.team_people_pending)
    else -> null
}

/** That too few admins are left to change the Team's admins; null for a Team that has enough. */
@Composable
internal fun teamAdminsShort(standingId: String): String? =
    if (standingId == Sdk.SidecarTeamAdminsShort) stringResource(R.string.team_admins_short) else null

/** What a removal that waits for a signature says: that it does, and what happens if one more admin goes before. */
@Composable
internal fun teamRemovalOwedLines(standingId: String): String = listOfNotNull(
    stringResource(R.string.team_removal_owed),
    if (standingId == Sdk.SidecarTeamAdminsOneLeft) stringResource(R.string.team_admins_one_left) else null,
).joinToString("\n")

/** The end of somebody's access, or its return, while it is sent and where it was refused. */
private fun KitColumnScope.accessChange(suspension: TeamSuspensionUi?, actions: TeamPeopleActions) {
    when (suspension?.stateId) {
        Sdk.SidecarTeamStepSending -> group("suspension") {
            val words = stringResource(if (suspension.suspends) R.string.team_suspend else R.string.team_restore)
            KitRow(words, end = KitEnd.Busy(words))
        }
        Sdk.SidecarTeamStepFailed -> block("suspension") {
            KitMessage(
                teamRefusalText(suspension.error ?: TeamRefusal("", "")),
                action = KitAction(stringResource(R.string.dismiss), onClick = actions::closeSuspension),
                inCard = true,
            )
        }
    }
}

/** Whose removals have to be signed before this one, of those that this person can sign. */
private fun TeamPeopleUi.removalsFirst(removal: TeamRemovalUi): List<TeamRemovalFirst> =
    removal.unsignedMemberIds.filter { it in owedMemberIds }.map { TeamRemovalFirst(it, emailOf(it)) }

private fun TeamPeopleUi.emailOf(memberId: String): String = people.rows.firstOrNull { it.key == memberId }?.email.orEmpty()

/** A person the server removed, whose devices keep their access until this person signs it. */
@Composable
private fun TeamRemovalOwed(memberId: String, ui: TeamPeopleUi, actions: TeamPeopleActions) {
    val email = ui.emailOf(memberId)
    KitAttention(
        title = teamPersonName(email),
        body = kitFacts(teamPersonId(email, memberId), teamRemovalOwedLines(ui.adminsStandingId)),
        actions = listOf(KitAction(stringResource(R.string.other_device_review), onClick = { actions.remove(memberId) })),
    )
}

/** One person: who they are to the Team, and removing them for a role that can. */
@Composable
internal fun TeamPersonFrame(ui: TeamPeopleUi?, host: SidecarHostState, actions: TeamPeopleActions, onBack: () -> Unit) {
    val open = ui?.person
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.team_people_empty),
        failed = stringResource(R.string.team_failed),
        notAllowed = stringResource(R.string.team_people_role_refused),
        unavailable = teamSignInWords(read),
    )
    val removalWaits = stringResource(R.string.team_suspended_removal_waits)
    var suspending by remember { mutableStateOf("") }
    // the person whom the question names, and nobody who opened since
    open?.takeIf { it.canSuspend && it.person.key == suspending }?.let {
        TeamSuspendConfirm(it.person.email, onDismiss = { suspending = "" }) {
            suspending = ""
            actions.suspend(it.person.key)
        }
    }
    KitScreen(title = open?.person?.let { teamPersonName(it.email) } ?: stringResource(R.string.team_people), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                if (open == null) {
                    block("reading") { KitSkeleton(2) }
                    return@read
                }
                val person = open.person
                accessChange(ui.suspension, actions)
                group("person") {
                    KitRow(
                        title = stringResource(teamRole(person.roleId)),
                        supporting = kitFacts(
                            if (person.me) stringResource(R.string.team_people_you) else null,
                            if (person.roleSigned) stringResource(R.string.team_people_signed_role) else null,
                            person.standing(),
                            if (person.waitingForSeat) stringResource(R.string.team_seat_waiting) else null,
                        ),
                    )
                    KitFacts(listOf(KitFact(stringResource(R.string.team_people_member_id), pageAddress(person.key))))
                }
                if (person.suspended && person.removalWaits) note(removalWaits, key = "removal-waits")
                if (open.canRestore) {
                    group("restore") {
                        KitRow(
                            title = stringResource(R.string.team_restore),
                            enabled = ui.suspension?.stateId != Sdk.SidecarTeamStepSending,
                            onClick = { actions.restore(person.key) },
                        )
                    }
                }
                if (open.canSuspend) {
                    group("suspend") {
                        KitRow(
                            title = stringResource(R.string.team_suspend),
                            enabled = ui.suspension?.stateId != Sdk.SidecarTeamStepSending,
                            onClick = { suspending = person.key },
                        )
                    }
                }
                if (open.roleReasonId != Sdk.SidecarTeamNotRole && open.roleReasonId != Sdk.SidecarTeamNotMe) {
                    group("role") {
                        KitRow(
                            title = stringResource(R.string.team_role_change),
                            supporting = if (open.roleReasonId == NOT_ADMITTED) stringResource(R.string.team_role_not_let_in) else teamReason(open.roleReasonId),
                            enabled = open.roleReasonId.isEmpty(),
                            onClick = { actions.changeRole(person.key) },
                        )
                    }
                }
                val offered = open.removeReasonId != Sdk.SidecarTeamNotRole && open.removeReasonId != Sdk.SidecarTeamNotMe
                if (offered) {
                    group("remove") {
                        KitRow(
                            title = stringResource(R.string.team_remove),
                            supporting = teamReason(open.removeReasonId),
                            enabled = open.removeReasonId.isEmpty(),
                            onClick = { actions.remove(person.key) },
                        )
                    }
                }
            }
        }
    }
}

/** A removal that has to be signed before the open one. */
@Immutable
internal data class TeamRemovalFirst(val memberId: String, val email: String)

/** What removing the person signs, asked once, and then what became of it. */
@Composable
internal fun TeamRemovalSheet(removal: TeamRemovalUi, actions: TeamPeopleActions, first: List<TeamRemovalFirst> = emptyList()) {
    var suspending by remember(removal.id) { mutableStateOf(false) }
    val asks = removal.stateId != Sdk.SidecarTeamStepDone && removal.stateId != Sdk.SidecarTeamStepFailed
    // nothing is said before it was checked
    val asked = if (!asks) null else rememberKitAsked(
        remember(removal) { if (removal.stateId == Sdk.SidecarTeamStepChecking) "" else removal.copy(stateId = "", error = null, losesKeys = false, canConfirm = false).toString() },
    )
    KitSheet(
        title = if (removal.email.isEmpty()) stringResource(R.string.team_remove) else stringResource(R.string.models_remove_title, pageAddress(removal.email)),
        onDismiss = { actions.closeRemoval(removal.id) },
        foot = { TeamRemovalFoot(removal, actions, read = asked == null || asked.read, onSuspend = { suspending = true }) },
        asked = asked,
        content = { TeamRemovalContent(removal, first, actions) },
    )
    if (suspending && removal.canSuspend) {
        TeamSuspendConfirm(removal.email, onDismiss = { suspending = false }) {
            suspending = false
            actions.suspend(removal.memberId)
        }
    }
}

/** Whether to end somebody's access, from their page and from their removal. */
@Composable
private fun TeamSuspendConfirm(email: String, onDismiss: () -> Unit, onSuspend: () -> Unit) = KitConfirm(
    title = teamSuspendTitle(email),
    body = teamSuspendLines(),
    confirm = KitAction(stringResource(R.string.team_suspend), danger = true, onClick = onSuspend),
    onDismiss = onDismiss,
)

@Composable
internal fun teamSuspendTitle(email: String): String = kitFacts(stringResource(R.string.team_suspend), teamPersonName(email)).orEmpty()

/** What ending the access does and what it doesn't: nobody takes it for a removal. */
@Composable
internal fun teamSuspendLines(): String = stringResource(R.string.team_suspend_effect) + "\n\n" + stringResource(R.string.team_suspend_keeps)

/** Why nobody was removed. */
@Composable
internal fun teamRemovalRefusal(error: TeamRefusal): String = when (error.id) {
    Sdk.SidecarTeamErrorAdminsUnsigned -> stringResource(R.string.team_remove_waits_unsigned)
    Sdk.SidecarTeamErrorTooFewAdmins -> stringResource(R.string.team_remove_waits_too_few)
    Sdk.SidecarTeamErrorLogUnread -> stringResource(R.string.team_remove_waits_log)
    else -> teamRefusalText(error)
}

/** The buttons under a removal: Cancel and Remove until it is sent, then Done. One that waits offers to end the access now. */
@Composable
internal fun TeamRemovalFoot(removal: TeamRemovalUi, actions: TeamPeopleActions, read: Boolean = true, onSuspend: () -> Unit = {}) {
    val close = { actions.closeRemoval(removal.id) }
    if (removal.stateId == Sdk.SidecarTeamStepFailed && removal.canSuspend) {
        KitButtonPair(
            secondary = { KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Secondary, fill = true) },
            primary = { KitButton(KitAction(stringResource(R.string.team_suspend), danger = true, onClick = onSuspend), KitWeight.Primary, fill = true) },
        )
        return
    }
    if (removal.stateId == Sdk.SidecarTeamStepDone || removal.stateId == Sdk.SidecarTeamStepFailed) {
        KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true)
        return
    }
    val sending = removal.stateId == Sdk.SidecarTeamStepSending
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = close), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(
                    stringResource(R.string.remove),
                    danger = true,
                    enabled = removal.canConfirm && read,
                    onClick = { actions.confirmRemoval(removal.id) },
                ),
                KitWeight.Primary,
                fill = true,
                busy = sending,
            )
        },
    )
}

@Composable
internal fun ColumnScope.TeamRemovalContent(removal: TeamRemovalUi, first: List<TeamRemovalFirst> = emptyList(), actions: TeamPeopleActions? = null) {
    teamPersonId(removal.email, removal.memberId)?.let { KitNote(it, Modifier.padding(bottom = KitSpace.s)) }
    when (removal.stateId) {
        Sdk.SidecarTeamStepChecking -> KitSkeleton(1)
        Sdk.SidecarTeamStepFailed -> {
            removal.error?.let { KitNote(teamRemovalRefusal(it)) }
            if (first.isNotEmpty() && actions != null) {
                KitGroup {
                    first.forEach { owed ->
                        KitRow(
                            title = teamPersonName(owed.email),
                            supporting = kitFacts(teamPersonId(owed.email, owed.memberId), stringResource(R.string.team_removal_owed)),
                            end = KitEnd.Go(),
                            onClick = { actions.remove(owed.memberId) },
                        )
                    }
                }
            }
        }
        Sdk.SidecarTeamStepDone -> {
            KitNote(
                when (removal.signatureId) {
                    Sdk.SidecarTeamSignatureProposed -> stringResource(R.string.other_device_pending)
                    Sdk.SidecarTeamSignaturePending -> stringResource(R.string.team_remove_pending)
                    else -> stringResource(R.string.team_removed)
                },
            )
            if (removal.keyStillAdmits) TeamFormNote(stringResource(R.string.team_remove_key_admits))
        }
        else -> {
            KitNote(stringResource(R.string.team_remove_effect))
            KitNote(stringResource(R.string.team_remove_invites))
            KitNote(stringResource(R.string.team_remove_keeps))
            KitNote(stringResource(R.string.team_remove_services))
            KitGroup {
                KitFacts(
                    listOfNotNull(
                        KitFact(stringResource(R.string.team_remove_devices), kitCount(removal.deviceCount)),
                        removal.agentCount.takeIf { 0 < it }?.let {
                            KitFact(stringResource(R.string.team_remove_agents), it.toString())
                        },
                        removal.projectCount.takeIf { 0 < it }?.let {
                            KitFact(stringResource(R.string.team_remove_projects), it.toString())
                        },
                        removal.signaturesNeeded.takeIf { 1 < it }?.let {
                            KitFact(stringResource(R.string.other_device_signatures), it.toString(), KitTone.Caution)
                        },
                    ),
                )
            }
            if (removal.needsOwner) KitNote(stringResource(R.string.team_sign_owner_needed))
            val sending = removal.stateId == Sdk.SidecarTeamStepSending
            TeamKeysLoss(removal.losses, removal.asksLoseKeys, removal.losesKeys, stringResource(R.string.team_remove_anyway), enabled = !sending) {
                actions?.losesKeys(removal.id, it)
            }
        }
    }
}
