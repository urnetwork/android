package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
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
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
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
    fun closeRemoval(id: Long) = Unit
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

            override fun closeRemoval(id: Long) {
                page.controller?.cancelRemoval(id)
            }
        }
    }
    val role = remember(viewModel) {
        object : TeamRoleChangeActions {
            override fun choose(id: Long, roleId: String) {
                page.controller?.chooseRole(id, roleId)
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
    val host = viewModel.hostState.now()
    if (viewModel.places.last() == TeamPlace.Person) {
        TeamPersonFrame(ui, host, actions, onBack)
    } else {
        TeamPeopleFrame(ui, host, actions, onBack)
    }
    ui?.removal?.let { TeamRemovalSheet(it, actions) }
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
    // a controller that opened after a long absence searches for nothing, while the field still has its words
    LaunchedEffect(ui?.query) { if (ui?.query?.isEmpty() == true && query.text.isNotEmpty()) actions.search(query.text) }
    val searchLabel = stringResource(R.string.team_people_search)
    val oneOwner = if (ui?.oneOwner == true) stringResource(R.string.team_one_owner_advice) else null
    KitScreen(title = stringResource(R.string.team_people), onBack = onBack) {
        KitWindowList(
            window = ui?.people ?: noPeople,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            onFollowing = actions::atNewest,
            head = {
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
    if (pending) stringResource(R.string.team_people_pending) else null,
    if (waitingForSeat) stringResource(R.string.team_seat_waiting) else null,
)

/** A person the server removed, whose devices keep their access until this person signs it. */
@Composable
private fun TeamRemovalOwed(memberId: String, ui: TeamPeopleUi, actions: TeamPeopleActions) {
    val email = ui.people.rows.firstOrNull { it.key == memberId }?.email.orEmpty()
    KitAttention(
        title = teamPersonName(email),
        body = kitFacts(teamPersonId(email, memberId), stringResource(R.string.team_removal_owed)),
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
    KitScreen(title = open?.person?.let { teamPersonName(it.email) } ?: stringResource(R.string.team_people), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                if (open == null) {
                    block("reading") { KitSkeleton(2) }
                    return@read
                }
                val person = open.person
                group("person") {
                    KitRow(
                        title = stringResource(teamRole(person.roleId)),
                        supporting = kitFacts(
                            if (person.me) stringResource(R.string.team_people_you) else null,
                            if (person.roleSigned) stringResource(R.string.team_people_signed_role) else null,
                            if (person.pending) stringResource(R.string.team_people_pending) else null,
                            if (person.waitingForSeat) stringResource(R.string.team_seat_waiting) else null,
                        ),
                    )
                    KitFacts(listOf(KitFact(stringResource(R.string.team_people_member_id), pageAddress(person.key))))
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

/** What removing the person signs, asked once, and then what became of it. */
@Composable
internal fun TeamRemovalSheet(removal: TeamRemovalUi, actions: TeamPeopleActions) {
    val asks = removal.stateId != Sdk.SidecarTeamStepDone && removal.stateId != Sdk.SidecarTeamStepFailed
    // nothing is said before it was checked
    val asked = if (!asks) null else rememberKitAsked(
        remember(removal) { if (removal.stateId == Sdk.SidecarTeamStepChecking) "" else removal.copy(stateId = "", error = null).toString() },
    )
    KitSheet(
        title = if (removal.email.isEmpty()) stringResource(R.string.team_remove) else stringResource(R.string.models_remove_title, pageAddress(removal.email)),
        onDismiss = { actions.closeRemoval(removal.id) },
        foot = { TeamRemovalFoot(removal, actions, read = asked == null || asked.read) },
        asked = asked,
        content = { TeamRemovalContent(removal) },
    )
}

/** The buttons under a removal: Cancel and Remove until it is sent, then Done. */
@Composable
internal fun TeamRemovalFoot(removal: TeamRemovalUi, actions: TeamPeopleActions, read: Boolean = true) {
    val close = { actions.closeRemoval(removal.id) }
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
                    enabled = removal.stateId == Sdk.SidecarTeamStepConfirm && read,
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
internal fun ColumnScope.TeamRemovalContent(removal: TeamRemovalUi) {
    teamPersonId(removal.email, removal.memberId)?.let { KitNote(it, Modifier.padding(bottom = KitSpace.s)) }
    when (removal.stateId) {
        Sdk.SidecarTeamStepChecking -> KitSkeleton(1)
        Sdk.SidecarTeamStepFailed -> removal.error?.let { KitNote(teamRefusalText(it)) }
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
        }
    }
}
