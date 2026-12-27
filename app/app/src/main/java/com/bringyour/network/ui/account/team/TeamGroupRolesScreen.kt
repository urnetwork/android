package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What the pages of the provider's groups ask for. Only [confirmChange] changes the Team. */
internal interface TeamGroupRolesActions {
    fun refresh() = Unit
    fun search(query: String) = Unit
    fun older() = Unit
    fun open(key: String) = Unit
    // the page that connects a provider
    fun openProvider() = Unit
    fun chooseRole(roleKey: String) = Unit
    fun choosePerson(key: String, on: Boolean) = Unit
    fun chooseAll() = Unit
    fun openGive() = Unit
    fun openTake(key: String) = Unit
    fun understood(id: Long, on: Boolean) = Unit
    fun losesKeys(id: Long, loses: Boolean) = Unit
    fun confirmChange(id: Long) = Unit
    fun closeChange(id: Long) = Unit
}

/** Groups and roles (TM8), one group's page over it, and the sheet that asks before anything is done. */
@Composable
internal fun TeamGroupRolesPage(viewModel: TeamViewModel, place: TeamPlace, onBack: () -> Unit) {
    val page = viewModel.groupRoles
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamGroupRolesActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun search(query: String) {
                page.controller?.setQuery(query)
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun open(key: String) = viewModel.openProviderGroup(key)

            override fun openProvider() = viewModel.open(TeamPlace.SignIn)

            override fun chooseRole(roleKey: String) {
                page.controller?.chooseRole(roleKey)
            }

            override fun choosePerson(key: String, on: Boolean) {
                page.controller?.choosePerson(key, on)
            }

            override fun chooseAll() {
                page.controller?.chooseAll(true)
            }

            override fun openGive() {
                page.controller?.openGive()
            }

            override fun openTake(key: String) {
                page.controller?.openTake(key)
            }

            override fun understood(id: Long, on: Boolean) {
                page.controller?.setChangeUnderstood(id, on)
            }

            override fun losesKeys(id: Long, loses: Boolean) {
                page.controller?.setChangeLosesKeys(id, loses)
            }

            override fun confirmChange(id: Long) {
                page.controller?.confirmChange(id)
            }

            override fun closeChange(id: Long) {
                page.controller?.closeChange(id)
            }
        }
    }
    LaunchedEffect(page.holder) { viewModel.groupRolesOpened() }
    val host = viewModel.hostState.now()
    // the list keeps its place while a group stands over it
    val list = rememberSaveableStateHolder()
    if (place == TeamPlace.ProviderGroup) {
        // one that the provider dropped is gone with its role, and its page with it
        var held by remember { mutableStateOf(false) }
        val open = ui?.let { it.group != null }
        LaunchedEffect(open) {
            if (open == true) held = true
            if (open == false && held) onBack()
        }
        TeamProviderGroupFrame(ui, host, actions, onBack)
    } else {
        list.SaveableStateProvider(TeamPlace.GroupRoles) { TeamGroupRolesFrame(ui, host, actions, onBack) }
    }
    ui?.change?.let { TeamGroupRolesChangeSheet(it, actions) }
}

/** The page in its frame, drawn from state alone: who waits for a role, who left a group, then the groups. */
@Composable
internal fun TeamGroupRolesFrame(ui: TeamGroupRolesUi?, host: SidecarHostState, actions: TeamGroupRolesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    val text = teamGroupRolesWords()
    val search = stringResource(R.string.team_groups_search)
    val connect = KitAction(stringResource(R.string.team_provider_connect), onClick = actions::openProvider)
    val empty = stringResource(if (ui?.query.orEmpty().isEmpty()) R.string.team_groups_empty else R.string.bot_agents_no_match)
    val chosen = if (ui == null || read.shown.body != KitBody.Content) 0 else ui.chosenCount.toInt()
    KitScreen(
        title = stringResource(R.string.team_groups_title),
        onBack = onBack,
        foot = if (chosen == 0) null else {
            {
                KitButton(
                    KitAction(pluralStringResource(R.plurals.team_groups_give, chosen, chosen), onClick = actions::openGive),
                    KitWeight.Primary,
                    fill = true,
                )
            }
        },
    ) {
        KitWindowList(
            window = ui?.groups ?: noProviderGroups,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = {},
            head = {
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                    if (ui == null) return@read
                    if (!ui.connected) {
                        block("none") { KitMessage(text.none, action = connect) }
                        return@read
                    }
                    if (ui.signInsOnly) note(text.signInsOnly, key = "sign-ins")
                    waiting(ui, text, actions)
                    leaving(ui, text, actions)
                    // the groups need a name only where people stand over them
                    if (ui.waiting.isNotEmpty() || ui.leaving.isNotEmpty()) title(text.groups, key = "title:groups")
                    if (ui.showSearch) block("search") { KitListSearch(ui.query, search, actions::search) }
                    if (ui.groups.rows.isEmpty()) block("empty") { KitMessage(empty) }
                }
            },
        ) { group ->
            KitRow(
                title = pageName(group.name),
                supporting = kitFacts(teamGroupPeople(group), if (group.gone) text.gone else null, if (group.unsigned) text.unsigned else null),
                end = KitEnd.Go(group.role?.let { teamChoiceName(it) } ?: text.noRole),
                supportingTone = if (group.gone || group.unsigned) KitTone.Caution else KitTone.Neutral,
                onClick = { actions.open(group.key) },
            )
        }
    }
}

// read here, since a column's own scope is no composition
private class TeamGroupRolesWords(
    val none: String,
    val signInsOnly: String,
    val waiting: String,
    val waitingText: String,
    val all: String,
    val more: String,
    val leaving: String,
    val leavingText: String,
    val take: String,
    val groups: String,
    val noRole: String,
    val gone: String,
    val unsigned: String,
)

@Composable
private fun teamGroupRolesWords() = TeamGroupRolesWords(
    none = stringResource(R.string.team_groups_none),
    signInsOnly = stringResource(R.string.team_groups_sign_ins_only),
    waiting = stringResource(R.string.team_groups_waiting),
    waitingText = stringResource(R.string.team_groups_waiting_text),
    all = stringResource(R.string.burner_all),
    more = stringResource(R.string.team_late_more),
    leaving = stringResource(R.string.team_groups_leaving),
    leavingText = stringResource(R.string.team_groups_leaving_text),
    take = stringResource(R.string.team_groups_take),
    groups = stringResource(R.string.burner_groups),
    noRole = stringResource(R.string.team_groups_no_role),
    gone = stringResource(R.string.team_groups_gone),
    unsigned = stringResource(R.string.team_groups_unsigned),
)

/** Who gets a role by their group once somebody says so: nobody has it by the provider's word alone. */
private fun KitColumnScope.waiting(ui: TeamGroupRolesUi, words: TeamGroupRolesWords, actions: TeamGroupRolesActions) {
    if (ui.waiting.isEmpty()) return
    val left = ui.waiting.any { it.reasonId.isEmpty() && !it.chosen }
    title(words.waiting, key = "title:waiting", action = if (left) KitAction(words.all, onClick = actions::chooseAll) else null)
    note(words.waitingText, key = "waiting:text")
    rows(ui.waiting, key = { "waiting:" + it.key }) { person ->
        TeamGroupPersonLine(
            person,
            end = if (person.reasonId.isEmpty()) KitEnd.Switch(person.chosen) { actions.choosePerson(person.key, it) } else KitEnd.None,
        )
    }
    if (ui.moreWaiting) note(words.more, key = "waiting:more")
}

/** Who left a group and keeps its role until somebody takes it. */
private fun KitColumnScope.leaving(ui: TeamGroupRolesUi, words: TeamGroupRolesWords, actions: TeamGroupRolesActions) {
    if (ui.leaving.isEmpty()) return
    title(words.leaving, key = "title:leaving")
    note(words.leavingText, key = "leaving:text")
    rows(ui.leaving, key = { "leaving:" + it.key }) { person ->
        TeamGroupPersonLine(
            person,
            end = if (person.canTake) KitEnd.Act(KitAction(words.take, danger = true, onClick = { actions.openTake(person.key) })) else KitEnd.None,
        )
    }
}

/** One person, their role and the group it comes from, with why the row has no switch. */
@Composable
private fun TeamGroupPersonLine(person: TeamGroupRolePerson, end: KitEnd = KitEnd.None) {
    KitRow(
        title = teamPersonName(person.email),
        modifier = Modifier.semantics { isSensitiveData = true },
        supporting = listOfNotNull(
            kitFacts(
                person.role?.let { teamChoiceName(it) },
                person.group.ifEmpty { null }?.let(::pageName),
                teamGroupsReasonText(person.reasonId),
            ),
            teamGroupKeysUntil(person),
        ).joinToString("\n").ifEmpty { null },
        end = end,
        titleLines = KIT_WHOLE,
    )
}

@Composable
private fun teamGroupPeople(group: TeamProviderGroup): String =
    pluralStringResource(R.plurals.team_groups_people, group.personCount.toInt(), group.personCount.toInt())

/** One group: how many people it has, and the role that follows it. A choice is asked about before it is made. */
@Composable
internal fun TeamProviderGroupFrame(ui: TeamGroupRolesUi?, host: SidecarHostState, actions: TeamGroupRolesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    val shown = ui?.group
    val gone = stringResource(R.string.team_groups_gone)
    val unsigned = stringResource(R.string.team_groups_unsigned)
    val role = stringResource(R.string.team_change_role)
    val none = stringResource(R.string.none)
    val neverOwner = stringResource(R.string.team_groups_never_owner)
    val reason = teamGroupsReasonText(ui?.changeReasonId.orEmpty())
    KitScreen(title = if (shown == null) stringResource(R.string.team_groups_title) else pageName(shown.name), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (shown == null) {
                    block("reading") { KitSkeleton(2) }
                    return@read
                }
                if (shown.gone) note(gone, key = "gone", tone = KitTone.Caution)
                if (shown.unsigned) note(unsigned, key = "unsigned", tone = KitTone.Caution)
                group("people") {
                    KitRow(
                        title = teamGroupPeople(shown),
                        supporting = if (shown.outsideCount == 0L) null else {
                            pluralStringResource(R.plurals.team_groups_outside, shown.outsideCount.toInt(), shown.outsideCount.toInt())
                        },
                    )
                }
                title(role, key = "title:role")
                rows(listOf(null) + ui.roles, key = { "role:" + it?.key.orEmpty() }) { choice ->
                    KitRow(
                        title = if (choice == null) none else teamChoiceName(choice),
                        titleLines = KIT_WHOLE,
                        end = KitEnd.Choice(choice?.key == shown.role?.key),
                        enabled = ui.changeReasonId.isEmpty(),
                        onClick = { actions.chooseRole(choice?.key.orEmpty()) },
                    )
                }
                note(neverOwner, key = "never-owner")
                if (reason != null) note(reason, key = "reason")
            }
        }
    }
}

// ---------------------------------------------------------------- the question

/** The one question for all four acts: what it does, whole, before its button works. */
@Composable
internal fun TeamGroupRolesChangeSheet(change: TeamGroupRolesChangeUi, actions: TeamGroupRolesActions) {
    // nobody agrees to what this app has no words for
    val title = teamGroupRolesTitle(change) ?: return
    if (change.done && !change.waits && !change.pending) {
        // the page under it says so
        LaunchedEffect(change.id) { actions.closeChange(change.id) }
        return
    }
    val asked = if (!change.asks) null else rememberKitAsked(remember(change) { change.request })
    KitSheet(
        title = title,
        onDismiss = { actions.closeChange(change.id) },
        foot = { TeamGroupRolesChangeFoot(change, read = asked?.read == true, actions) },
        asked = asked,
        content = { TeamGroupRolesChangeContent(change, actions) },
    )
}

@Composable
internal fun teamGroupRolesTitle(change: TeamGroupRolesChangeUi): String? = when (change.actId) {
    Sdk.SidecarTeamGroupFollow ->
        stringResource(R.string.team_groups_follow_title, change.role?.let { teamChoiceName(it) }.orEmpty(), pageName(change.group))
    Sdk.SidecarTeamGroupUnfollow ->
        stringResource(R.string.team_groups_unfollow_title, change.role?.let { teamChoiceName(it) }.orEmpty(), pageName(change.group))
    Sdk.SidecarTeamGroupGive -> stringResource(R.string.team_groups_give_title)
    Sdk.SidecarTeamGroupTake -> stringResource(R.string.team_groups_take_title)
    else -> null
}

@Composable
internal fun TeamGroupRolesChangeFoot(change: TeamGroupRolesChangeUi, read: Boolean, actions: TeamGroupRolesActions) {
    val close = { actions.closeChange(change.id) }
    if (!change.asks) {
        KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true)
        return
    }
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !change.sending, onClick = close), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(
                    when (change.actId) {
                        Sdk.SidecarTeamGroupGive -> pluralStringResource(R.plurals.team_groups_give, change.people.size, change.people.size)
                        Sdk.SidecarTeamGroupTake -> stringResource(R.string.team_groups_take)
                        // the access policy is saved, as its own review says
                        else -> stringResource(R.string.save)
                    },
                    danger = change.actId == Sdk.SidecarTeamGroupTake,
                    enabled = change.canSend && !change.sending && read && teamWarningsSayable(change.warnings),
                    onClick = { actions.confirmChange(change.id) },
                ),
                KitWeight.Primary,
                fill = true,
                busy = change.sending,
            )
        },
    )
}

/** What the person agrees to, each line only where it holds, or what came of it. */
@Composable
internal fun TeamGroupRolesChangeContent(change: TeamGroupRolesChangeUi, actions: TeamGroupRolesActions) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (change.done) {
            if (change.pending) KitMessage(stringResource(R.string.team_sign_pending))
            if (change.waits) KitMessage(stringResource(R.string.team_groups_waits))
            return@Column
        }
        change.error?.let { KitMessage(teamGroupRolesError(it, change.presenceId)) }
        when (change.actId) {
            Sdk.SidecarTeamGroupFollow -> {
                KitNote(stringResource(R.string.team_groups_follow_effect))
                if (change.manages) KitNote(stringResource(R.string.team_groups_follow_manages))
                TeamGroupLosing(change.losing, change.bySignIn)
                if (0 < change.lackCount) {
                    KitNote(pluralStringResource(R.plurals.team_groups_follow_lack, change.lackCount.toInt(), change.lackCount.toInt()))
                }
                if (0 < change.besideCount) {
                    KitNote(pluralStringResource(R.plurals.team_groups_follow_beside, change.besideCount.toInt(), change.besideCount.toInt()))
                }
            }
            Sdk.SidecarTeamGroupUnfollow -> KitNote(stringResource(R.string.team_groups_unfollow_effect))
            else -> {
                KitGroup { change.people.forEach { TeamGroupPersonLine(it) } }
                if (change.actId == Sdk.SidecarTeamGroupTake) KitNote(stringResource(R.string.team_groups_take_effect))
                change.addresses?.let { TeamAddressMovesPart(it) }
                TeamKeysLoss(change.losses, change.asksLoseKeys, change.losesKeys, stringResource(R.string.team_role_change_anyway), enabled = !change.sending) {
                    actions.losesKeys(change.id, it)
                }
            }
        }
        if (change.warnings.isNotEmpty()) {
            KitGroup {
                TeamWarningRows(change.warnings, change.needsUnderstood, change.understood, enabled = !change.sending) { actions.understood(change.id, it) }
            }
        }
        if (1 < change.neededCount) KitNote(pluralStringResource(R.plurals.team_groups_signatures, change.neededCount.toInt(), change.neededCount.toInt()))
    }
}

/** Why it wasn't done: what the server says, else the words that every signature of an admin has. */
@Composable
private fun teamGroupRolesError(error: TeamRefusal, presenceId: String): String = when {
    error.id == Sdk.SidecarTeamGroupErrorPolicy -> stringResource(R.string.team_groups_error_policy)
    error.message.isEmpty() -> teamSignRefusal(error.id, presenceId)
    else -> teamRefusalText(error)
}
