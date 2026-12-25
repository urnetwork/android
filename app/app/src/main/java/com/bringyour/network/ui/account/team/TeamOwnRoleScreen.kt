package com.bringyour.network.ui.account.team

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTier
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitTier
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What the pages of a Team's own role ask for. Only [confirmRights] and [confirmTurnOn] sign. */
internal interface TeamOwnRoleActions : TeamDraftActions {
    fun refresh() = Unit
    fun name(text: String) = Unit
    fun forPeople(on: Boolean) = Unit
    fun forDevices(on: Boolean) = Unit

    // 0 for no range of its own
    fun rangeSize(size: Long) = Unit

    fun right(id: String, on: Boolean) = Unit
    fun holder(memberId: String, on: Boolean) = Unit

    // the page of the rights is left with something chosen
    fun dropRights() = Unit
    fun openRights() = Unit
    fun confirmRights(id: Long) = Unit
    fun closeRights(id: Long) = Unit

    fun confirmTurnOn(id: Long) = Unit
    fun closeTurnOn(id: Long) = Unit
}

/** The page of one of the Team's own roles, or of its rights, over the controller they share. */
@Composable
internal fun TeamRoleEditPage(viewModel: TeamViewModel, place: TeamPlace, onBack: () -> Unit) {
    val page = viewModel.roleEdit
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamOwnRoleActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun name(text: String) {
                page.controller?.setName(text)
            }

            override fun forPeople(on: Boolean) {
                page.controller?.setForPeople(on)
            }

            override fun forDevices(on: Boolean) {
                page.controller?.setForDevices(on)
            }

            override fun rangeSize(size: Long) {
                page.controller?.setRangeSize(size)
            }

            override fun right(id: String, on: Boolean) {
                page.controller?.setRight(id, on)
            }

            override fun holder(memberId: String, on: Boolean) {
                page.controller?.setRightHolder(memberId, on)
            }

            override fun openRights() {
                page.controller?.openRightsChange()
            }

            override fun confirmRights(id: Long) {
                page.controller?.confirmRightsChange(id)
            }

            override fun closeRights(id: Long) {
                page.controller?.cancelRightsChange(id)
            }

            override fun confirmTurnOn(id: Long) {
                page.controller?.confirmTurnOn(id)
            }

            override fun closeTurnOn(id: Long) {
                page.controller?.cancelTurnOn(id)
                // without a yes there is no role to go on with
                if (page.controller?.snapshot?.role == null) onBack()
            }

            override fun discard() {
                page.controller?.discardDraft()
            }

            override fun review() {
                page.controller?.review()
            }

            override fun confirm(id: Long) {
                page.controller?.confirmChange(id)
            }

            override fun close(id: Long) {
                page.controller?.closeChange(id)
            }

            override fun understood(id: Long, on: Boolean) {
                page.controller?.setChangeUnderstood(id, on)
            }

            override fun removeCheck(id: Long, key: String) {
                page.controller?.removeCheck(id, key)
            }

            override fun dropDeparted(id: Long) {
                page.controller?.dropDeparted(id)
            }
        }
    }
    LaunchedEffect(page.holder) { viewModel.roleEditOpened() }
    val host = viewModel.hostState.now()
    val review = ui?.change?.takeIf { it.isReview }
    when {
        review != null -> TeamRulesReviewFrame(review, actions)
        place == TeamPlace.Rights -> TeamRightsFrame(ui, host, actions, onBack)
        else -> TeamOwnRoleFrame(ui, host, actions, onBack)
    }
}

// ---------------------------------------------------- the role's access half

/** What the role is called, who and what can have it, and how many addresses it has. It is saved with the draft of the access rules. */
@Composable
internal fun TeamOwnRoleFrame(ui: TeamOwnRoleUi?, host: SidecarHostState, actions: TeamOwnRoleActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    var sizing by rememberSaveable { mutableStateOf(false) }
    val edits = ui != null && ui.editReasonId.isEmpty()
    val gone = stringResource(R.string.team_role_gone)
    val shared = stringResource(R.string.team_own_role_shared)
    val reason = ui?.let { teamReason(it.editReasonId) }
    val nameError = ui?.let { teamOwnRoleError(it.nameErrorId) }
    val new = stringResource(R.string.team_own_role_new)
    // a discarded draft has the saved name again: the field takes it over from the first answer without an edit
    var discarded by remember { mutableStateOf(false) }
    var fills by rememberSaveable { mutableStateOf(0) }
    val unedited = ui != null && ui.draft.editCount == 0L
    LaunchedEffect(discarded, unedited) {
        if (!discarded || !unedited) return@LaunchedEffect
        discarded = false
        fills += 1
    }
    val draftActions = remember(actions) {
        object : TeamDraftActions by actions {
            override fun discard() {
                discarded = true
                actions.discard()
            }
        }
    }
    KitScreen(
        title = if (ui == null || ui.isNew || ui.name.isBlank()) new else pageName(ui.name),
        onBack = onBack,
        foot = teamDraftFoot(ui?.draft, draftActions),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (ui == null) return@read
                if (ui.key.isEmpty()) {
                    // the first one begins once the question over this page is answered
                    if (ui.turnOn == null) block("gone") { KitMessage(gone) }
                    return@read
                }
                reason?.let { note(it, key = "reason") }
                block("name") { TeamDraftText(ui.key + ":" + fills, ui.name, stringResource(R.string.name_label), lines = 1, enabled = edits, onText = actions::name) }
                nameError?.let { note(it, key = "name:error") }
                group("for") {
                    // a role is for one of the two at least: the last one stays on
                    KitRow(
                        title = stringResource(R.string.team_own_role_people),
                        supporting = if (ui.forPeople && !ui.forDevices) stringResource(R.string.team_own_role_for_one) else null,
                        end = KitEnd.Switch(ui.forPeople) { actions.forPeople(it) },
                        enabled = edits && (ui.forDevices || !ui.forPeople),
                    )
                    KitRow(
                        title = stringResource(R.string.team_own_role_devices),
                        supporting = if (ui.forDevices && !ui.forPeople) stringResource(R.string.team_own_role_for_one) else null,
                        end = KitEnd.Switch(ui.forDevices) { actions.forDevices(it) },
                        enabled = edits && (ui.forPeople || !ui.forDevices),
                    )
                }
                group("range") {
                    KitRow(
                        title = stringResource(R.string.team_roles_range),
                        end = KitEnd.Go(teamRangeSize(ui.rangeSize)),
                        enabled = edits,
                        onClick = { sizing = true },
                    )
                }
                note(shared, key = "shared")
            }
        }
    }
    if (sizing && ui != null) {
        KitSheet(title = stringResource(R.string.team_roles_range), onDismiss = { sizing = false }) {
            TeamRangeSizes(ui) { size ->
                sizing = false
                actions.rangeSize(size)
            }
        }
    }
    ui?.turnOn?.let { TeamTurnOnSheet(it, actions) }
}

@Composable
private fun teamRangeSize(size: Long): String =
    if (size == 0L) stringResource(R.string.none) else stringResource(R.string.team_own_role_addresses, kitCount(size))

/** How many addresses to keep for the role. An address proves nothing, and the page says so. */
@Composable
internal fun TeamRangeSizes(ui: TeamOwnRoleUi, onSize: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        KitNote(stringResource(R.string.team_own_role_addresses_about))
        KitGroup {
            (listOf(0L) + ui.rangeSizes + ui.rangeSize).distinct().sorted().forEach { size ->
                KitRow(title = teamRangeSize(size), end = KitEnd.Choice(size == ui.rangeSize), onClick = { onSize(size) })
            }
        }
    }
}

// ---------------------------------------------------------------- the rights

/** What the role's people may manage in the Team, and who of them does. Nothing of it is given before the Owners and Admins signed. */
@Composable
internal fun TeamRightsFrame(ui: TeamOwnRoleUi?, host: SidecarHostState, actions: TeamOwnRoleActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    var leaving by rememberSaveable { mutableStateOf(false) }
    val differs = ui?.rightsDiffer == true
    BackHandler(enabled = differs) { leaving = true }
    val gone = stringResource(R.string.team_role_gone)
    val halves = stringResource(R.string.team_own_role_halves)
    val holders = stringResource(R.string.team_right_holders)
    val nobody = stringResource(R.string.team_role_empty)
    // the controller gives everybody, so the page looks among them itself
    var query by rememberSaveable { mutableStateOf("") }
    val search = stringResource(R.string.team_people_search)
    val noMatch = stringResource(R.string.bot_agents_no_match)
    val shown = teamHoldersFound(ui?.holders.orEmpty(), query)
    // one with a name that this app doesn't know stays out
    val rights = ui?.rights.orEmpty().filter { teamRight(it.id) != null }
    KitScreen(
        title = stringResource(R.string.team_role_manages),
        onBack = { if (differs) leaving = true else onBack() },
        foot = if (ui == null || ui.key.isEmpty()) null else {
            {
                KitButton(
                    KitAction(stringResource(R.string.team_right_review), enabled = differs, onClick = actions::openRights),
                    KitWeight.Primary,
                    fill = true,
                )
            }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null) return@read
                if (ui.key.isEmpty()) {
                    block("gone") { KitMessage(gone) }
                    return@read
                }
                note(halves, key = "halves")
                rows(rights, key = { "right:" + it.id }) { right ->
                    KitRow(
                        title = teamRight(right.id)?.let { stringResource(it) }.orEmpty(),
                        titleLines = KIT_WHOLE,
                        supporting = teamRightReason(right.reasonId),
                        end = KitEnd.Switch(right.chosen) { actions.right(right.id, it) },
                        enabled = right.reasonId.isEmpty(),
                    )
                }
                title(holders, key = "title:holders")
                if (kitTier(ui.holders.size) == KitTier.Large) block("holders:search") { TeamSearch(query, search) { query = it } }
                if (shown.isEmpty()) block("holders:none") { KitMessage(if (ui.holders.isEmpty()) nobody else noMatch, inCard = true) }
                rows(shown, key = { "holder:" + it.memberId }) { holder -> TeamRightHolderRow(holder, actions) }
            }
        }
    }
    if (leaving) {
        KitConfirm(
            title = stringResource(R.string.team_rules_discard_title),
            body = stringResource(R.string.team_right_discard_body),
            confirm = KitAction(stringResource(R.string.programs_discard), danger = true) {
                leaving = false
                actions.dropRights()
                onBack()
            },
            onDismiss = { leaving = false },
        )
    }
    ui?.rightsChange?.let { TeamRightsChangeSheet(it, actions) }
    ui?.turnOn?.let { TeamTurnOnSheet(it, actions) }
}

/** Whom a search finds: by address, or by the start of the id that stands for one. */
internal fun teamHoldersFound(holders: List<TeamRightHolder>, query: String): List<TeamRightHolder> {
    val words = query.trim()
    return if (words.isEmpty()) holders else holders.filter { it.email.contains(words, ignoreCase = true) || it.memberId.startsWith(words, ignoreCase = true) }
}

@Composable
private fun TeamRightHolderRow(holder: TeamRightHolder, actions: TeamOwnRoleActions) {
    KitRow(
        title = teamPersonName(holder.email),
        modifier = Modifier.semantics { isSensitiveData = true },
        supporting = kitFacts(
            if (holder.me) stringResource(R.string.team_people_you) else null,
            teamPersonId(holder.email, holder.memberId),
            when {
                holder.accessOnly -> stringResource(R.string.team_right_access_only)
                holder.on && !holder.inRole -> stringResource(R.string.team_right_left_role)
                else -> null
            },
            teamAddressWarning(holder.addressId),
            teamRightReason(holder.reasonId),
        ),
        end = KitEnd.Switch(holder.chosen) { actions.holder(holder.memberId, it) },
        enabled = holder.offered,
    )
}

/** Who gets and who loses what: the question that the admin signs, and then what became of it. */
@Composable
internal fun TeamRightsChangeSheet(change: TeamRightsChangeUi, actions: TeamOwnRoleActions) {
    val asked = if (!change.asks) null else rememberKitAsked(remember(change) { change.copy(stateId = "").toString() })
    KitSheet(
        title = stringResource(R.string.team_right_change),
        onDismiss = { actions.closeRights(change.id) },
        foot = { TeamRightsChangeFoot(change, read = asked?.read == true, actions) },
        asked = asked,
        content = { TeamRightsChangeContent(change) },
    )
}

@Composable
internal fun TeamRightsChangeFoot(change: TeamRightsChangeUi, read: Boolean, actions: TeamOwnRoleActions) {
    val close = { actions.closeRights(change.id) }
    if (change.stateId == Sdk.SidecarTeamStepDone || change.stateId == Sdk.SidecarTeamStepFailed) {
        KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true)
        return
    }
    if (!change.sayable) TeamFootNote(stringResource(R.string.team_change_not_shown))
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !change.sending, onClick = close), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(
                    stringResource(R.string.change),
                    enabled = change.stateId == Sdk.SidecarTeamStepConfirm && change.sayable && !change.unconfirmed && read,
                    onClick = { actions.confirmRights(change.id) },
                ),
                KitWeight.Primary,
                fill = true,
                busy = change.sending,
            )
        },
    )
}

@Composable
internal fun TeamRightsChangeContent(change: TeamRightsChangeUi) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        when {
            change.stateId == Sdk.SidecarTeamStepDone ->
                TeamSignedWords(change.signatureId, stringResource(R.string.team_right_done), change.endsMillis)
            change.stateId == Sdk.SidecarTeamStepFailed -> KitMessage(teamSignRefusal(change.errorId, change.presenceId))
            !change.asks -> KitSkeleton(3)
            else -> {
                TeamRightsMoves(change.before, change.after, change.people)
                if (1 < change.signaturesNeeded) KitNote(stringResource(R.string.team_role_change_signatures, kitCount(change.signaturesNeeded)))
                if (change.needsOwner) KitNote(stringResource(R.string.team_sign_owner_needed))
                if (change.replacesWaiting) KitNote(stringResource(R.string.team_role_change_replaces))
            }
        }
    }
}

/** A person's devices by name; null for none known. */
@Composable
internal fun teamDeviceNames(devices: List<String>): String? {
    val names = devices.filter { it.isNotEmpty() }
    return if (names.isEmpty()) null else stringResource(R.string.devices) + ": " + names.joinToString(", ") { pageName(it) }
}

/** What the role lets its people manage, before and after, then each person with who they are, what they get and what they lose. */
@Composable
internal fun TeamRightsMoves(before: List<String>, after: List<String>, people: List<TeamRightsMove>) {
    KitGroup {
        if (before != after) {
            KitRow(
                title = stringResource(R.string.team_role_manages),
                supporting = stringResource(
                    R.string.team_change_from_to,
                    teamRightNames(before) ?: stringResource(R.string.none),
                    teamRightNames(after) ?: stringResource(R.string.none),
                ),
            )
        }
        people.forEach { person ->
            KitRow(
                title = teamPersonName(person.email),
                modifier = Modifier.semantics { isSensitiveData = true },
                supporting = listOfNotNull(
                    kitFacts(
                        if (person.me) stringResource(R.string.team_people_you) else null,
                        teamPersonId(person.email, person.memberId),
                        if (person.roleId.isEmpty()) null else stringResource(teamRole(person.roleId)),
                    ),
                    teamDeviceNames(person.devices),
                    teamAddressWarning(person.addressId),
                    teamRightNames(person.gains)?.let { stringResource(R.string.team_right_gains, it) },
                    teamRightNames(person.loses)?.let { stringResource(R.string.team_right_loses, it) },
                ).joinToString("\n"),
            )
        }
    }
}

// ------------------------------------------------------------- turning it on

/** Own roles in a Team that is older than they are: which devices pause for it, agreed to before the first role. */
@Composable
internal fun TeamTurnOnSheet(turnOn: TeamTurnOnUi, actions: TeamOwnRoleActions) {
    // on, there is nothing to say of it: the page behind goes on with the role
    LaunchedEffect(turnOn.id, turnOn.stateId) { if (turnOn.stateId == Sdk.SidecarTeamStepDone) actions.closeTurnOn(turnOn.id) }
    val asked = if (!turnOn.asks) null else rememberKitAsked(remember(turnOn) { turnOn.copy(stateId = "").toString() })
    KitSheet(
        title = stringResource(R.string.team_own_roles_turn_on),
        onDismiss = { actions.closeTurnOn(turnOn.id) },
        foot = { TeamTurnOnFoot(turnOn, read = asked?.read == true, actions) },
        asked = asked,
        content = { TeamTurnOnContent(turnOn) },
    )
}

@Composable
internal fun TeamTurnOnFoot(turnOn: TeamTurnOnUi, read: Boolean, actions: TeamOwnRoleActions) {
    val close = { actions.closeTurnOn(turnOn.id) }
    if (turnOn.stateId == Sdk.SidecarTeamStepFailed) {
        KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true)
        return
    }
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !turnOn.sending, onClick = close), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(
                    stringResource(R.string.turn_on),
                    enabled = turnOn.stateId == Sdk.SidecarTeamStepConfirm && read,
                    onClick = { actions.confirmTurnOn(turnOn.id) },
                ),
                KitWeight.Primary,
                fill = true,
                busy = turnOn.sending,
            )
        },
    )
}

@Composable
internal fun TeamTurnOnContent(turnOn: TeamTurnOnUi) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        when {
            turnOn.stateId == Sdk.SidecarTeamStepFailed -> KitMessage(teamSignRefusal(turnOn.errorId, turnOn.presenceId))
            !turnOn.asks -> KitSkeleton(2)
            else -> {
                KitMessage(stringResource(R.string.team_own_roles_turn_on_about))
                if (turnOn.devices.isNotEmpty()) {
                    KitSectionTitle(stringResource(R.string.team_own_roles_turn_on_devices))
                    KitGroup {
                        turnOn.devices.forEach { device ->
                            KitRow(
                                title = if (device.deviceName.isEmpty()) teamShortId(device.deviceId).orEmpty() else pageName(device.deviceName),
                                modifier = Modifier.semantics { isSensitiveData = true },
                                supporting = if (device.email.isEmpty()) null else teamPersonName(device.email),
                            )
                        }
                    }
                    val more = turnOn.deviceCount - turnOn.devices.size
                    if (turnOn.moreDevices) {
                        KitNote(stringResource(R.string.team_own_roles_turn_on_more))
                    } else if (0 < more) {
                        KitNote(stringResource(R.string.team_rules_effects_more, kitCount(more)))
                    }
                    KitNote(stringResource(R.string.team_own_roles_turn_on_removals))
                }
            }
        }
    }
}
