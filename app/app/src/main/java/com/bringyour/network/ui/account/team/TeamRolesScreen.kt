package com.bringyour.network.ui.account.team

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBlock
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.pageWritten
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What the roles' pages ask for. They change nothing. */
internal interface TeamRolesActions : TeamDraftActions {
    fun refresh() = Unit
    fun search(query: String) = Unit
    fun older() = Unit
    fun open(key: String) = Unit
    fun searchHolders(query: String) = Unit
    fun olderHolders() = Unit
    // the access rules of the role, group or tag with key
    fun openRules(key: String) = Unit

    // a role of the Team's own, by its key
    fun newRole() = Unit
    fun editRole(key: String) = Unit
    fun removeRole(key: String) = Unit
    fun restoreRole(key: String) = Unit
    fun openRights(key: String) = Unit
    fun openGroup(key: String) = Unit
}

/** The roles (TM5) and one of them (TM6). */
@Composable
internal fun TeamRolesPage(viewModel: TeamViewModel, onBack: () -> Unit) {
    val page = viewModel.roles
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamRolesActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun search(query: String) {
                page.controller?.setQuery(query)
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun open(key: String) = viewModel.openRole(key)

            override fun searchHolders(query: String) {
                page.controller?.setHolderQuery(query)
            }

            override fun olderHolders() {
                page.controller?.loadOlderHolders()
            }

            override fun openRules(key: String) = viewModel.openRules(key)

            override fun openGroup(key: String) = viewModel.openGroup(key)

            override fun newRole() = viewModel.newRole()

            override fun editRole(key: String) = viewModel.editRole(key, TeamPlace.OwnRole)

            override fun openRights(key: String) = viewModel.editRole(key, TeamPlace.Rights)

            override fun removeRole(key: String) {
                viewModel.roleEdit.controller?.openRole(key)
                viewModel.roleEdit.controller?.removeRole()
            }

            override fun restoreRole(key: String) {
                viewModel.roleEdit.controller?.openRole(key)
                viewModel.roleEdit.controller?.restoreRole()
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
    LaunchedEffect(page.holder) { viewModel.rolesOpened() }
    val host = viewModel.hostState.now()
    // the list keeps its place while a role stands over it, and each role starts from its top
    val list = rememberSaveableStateHolder()
    val review = ui?.change?.takeIf { it.isReview }
    if (review != null) {
        TeamRulesReviewFrame(review, actions)
        return
    }
    if (viewModel.places.last() == TeamPlace.Role) {
        // why the open role can't be taken out is its own controller's to say
        val edited = viewModel.roleEdit.shown()
        val role = ui?.role
        val refused = if (role != null && role.key == edited?.key) edited.errorId else ""
        TeamRoleFrame(ui?.copy(role = role?.copy(errorId = refused)), host, actions, onBack)
    } else {
        list.SaveableStateProvider(TeamPlace.Roles) { TeamRolesFrame(ui, host, actions, onBack) }
    }
}

/** What a page over the Team's signed policy says where it has none to show. */
@Composable
internal fun teamPolicyWords(read: PageRead, host: SidecarHostState): KitReadWords {
    val policy = when (read.errorId) {
        Sdk.SidecarTeamAccessNotHeld -> stringResource(R.string.team_roles_not_held)
        Sdk.SidecarTeamAccessUpgrade -> stringResource(R.string.team_roles_upgrade)
        Sdk.SidecarTeamAccessForked -> stringResource(R.string.team_roles_forked)
        else -> null
    }
    return pageWords(
        read = read,
        host = host,
        empty = "",
        failed = policy ?: stringResource(R.string.team_failed),
        notAllowed = stringResource(R.string.team_reason_role),
        unavailable = policy ?: teamSignInWords(read),
    )
}

/** Every role in its frame, drawn from state alone: the built-in ones, then the policy's groups and tags. */
@Composable
internal fun TeamRolesFrame(ui: TeamRolesUi?, host: SidecarHostState, actions: TeamRolesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    val defaultPolicy = stringResource(R.string.team_roles_default_policy)
    val noMatch = stringResource(R.string.bot_agents_no_match)
    val headings = ui?.roles?.rows.orEmpty().map { it.group }.distinct().associateWith { stringResource(teamRolesHeading(it)) }
    val content = ui != null && read.shown.body == KitBody.Content
    val new = KitAction(stringResource(R.string.team_own_role_new), icon = Icons.Filled.Add, onClick = actions::newRole)
    KitScreen(
        title = stringResource(R.string.team_roles),
        onBack = onBack,
        action = if (content && ui?.editReasonId?.isEmpty() == true) new else null,
        foot = teamDraftFoot(ui?.draft?.takeIf { content }, actions),
    ) {
        KitWindowList(
            window = ui?.roles ?: noRoles,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = {},
            groupTitle = { headings.getValue(it) },
            head = {
                if (ui?.showSearch == true) {
                    block("search") { TeamSearch(ui.query, stringResource(R.string.team_roles_search), actions::search) }
                }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 7) {
                    if (ui == null) return@read
                    if (ui.query.isEmpty()) {
                        ui.addresses?.let { group("addresses") { TeamAddresses(it) } }
                        if (!ui.hasPolicy) note(defaultPolicy)
                    } else if (ui.roles.rows.isEmpty()) {
                        block("none") { KitMessage(noMatch) }
                    }
                }
            },
        ) { role ->
            KitRow(
                title = teamRoleName(role),
                supporting = role.facts(),
                end = KitEnd.Go(),
                onClick = { actions.open(role.key) },
            )
        }
    }
}

private val noRoles = KitWindow<TeamRoleRow>(emptyList(), KitNewest.First)
private val noHolders = KitWindow<TeamRoleHolder>(emptyList(), KitNewest.First)

/** A built-in role in words, or a group's or a tag's own name. */
@Composable
internal fun teamRoleName(role: TeamRoleRow): String =
    if (role.kindId == Sdk.SidecarTeamAccessBuiltIn) stringResource(teamRole(role.roleId)) else pageName(role.name)

@Composable
private fun TeamRoleRow.facts(): String? = kitFacts(
    teamMark(markId)?.let { stringResource(it) },
    if (kindId == Sdk.SidecarTeamAccessTag) stringResource(R.string.team_role_tag) else null,
    if (kindId == Sdk.SidecarTeamAccessTag) {
        pluralStringResource(R.plurals.team_roles_devices, deviceCount.toInt(), deviceCount.toInt())
    } else {
        pluralStringResource(R.plurals.burner_group_people, personCount.toInt(), personCount.toInt())
    },
    pluralStringResource(R.plurals.team_roles_rule_count, ruleCount.toInt(), ruleCount.toInt()),
    if (directory) stringResource(R.string.team_role_directory) else null,
)

@Composable
private fun TeamAddresses(addresses: TeamAddressesUi) {
    KitRow(
        title = stringResource(R.string.team_roles_block),
        supporting = stringResource(R.string.team_roles_block_taken, kitCount(addresses.takenCount), kitCount(addresses.deviceLimit)),
        end = KitEnd.Value(pageAddress(addresses.block)),
    )
    KitRow(title = stringResource(R.string.team_roles_block_services), end = KitEnd.Value(pageAddress(addresses.services)))
}

/** A field over a large list. What stands in it is the person's: a controller that opened since, with no [query], hears it again. */
@Composable
internal fun TeamSearch(query: String, label: String, onSearch: (String) -> Unit) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(query)) }
    LaunchedEffect(query) { if (query.isEmpty() && text.text.isNotEmpty()) onSearch(text.text) }
    KitSearch(
        value = text,
        onChange = {
            text = it
            onSearch(it.text)
        },
        label = label,
    )
}

/**
 * One role, group or tag: what it reaches and what it manages, then who or
 * what holds it, a list without an end.
 */
@Composable
internal fun TeamRoleFrame(ui: TeamRolesUi?, host: SidecarHostState, actions: TeamRolesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    val role = ui?.role
    val row = role?.row
    val names = roleWords(row?.kindId.orEmpty())
    val manages = if (row?.own == true) {
        teamRightNames(role?.rights.orEmpty())
    } else {
        kitFacts(role?.manages.orEmpty().map { id -> teamManages(id)?.let { stringResource(it) } })
    }
    val error = role?.errorId?.let { teamOwnRoleError(it) }
    // only what the Team made itself is changed here; a built-in role's people are, on their own pages
    val edits = row?.own == true && read.shown.body == KitBody.Content && ui?.editReasonId?.isEmpty() == true && row.markId != MARK_REMOVED
    KitScreen(
        title = row?.let { teamRoleName(it) } ?: stringResource(R.string.team_roles),
        onBack = onBack,
        overflow = if (!edits || row == null) emptyList() else listOf(
            KitAction(stringResource(R.string.programs_edit), onClick = { actions.editRole(row.key) }),
            KitAction(stringResource(R.string.team_own_role_remove), danger = true, onClick = { actions.removeRole(row.key) }),
        ),
        foot = if (row?.own == true) teamDraftFoot(ui?.draft, actions) else null,
    ) {
        KitWindowList(
            // a role that is gone has nobody, and one that isn't read yet neither
            window = ui?.holders?.takeIf { row != null } ?: noHolders,
            failed = words.failed,
            onOlder = actions::olderHolders,
            onNewer = {},
            head = {
                read(read.shown, words, onRetry = actions::refresh) {
                    when {
                        ui == null || role == null -> block("reading") { KitSkeleton(2) }
                        row == null -> block("gone") { KitMessage(stringResource(R.string.team_role_gone)) }
                        else -> {
                            error?.let { note(it, key = "error") }
                            if (row.own && row.markId.isNotEmpty()) {
                                block("mark") {
                                    KitMessage(
                                        text = kitFacts(teamMark(row.markId)?.let { stringResource(it) }, stringResource(R.string.team_rule_unsaved)).orEmpty(),
                                        // the whole draft is discarded at the foot; one role comes back alone
                                        action = if (row.markId != MARK_REMOVED) null else KitAction(stringResource(R.string.burner_undo)) { actions.restoreRole(row.key) },
                                        inCard = true,
                                    )
                                }
                            }
                            role(role, row, ui, names, manages, actions)
                        }
                    }
                }
            },
        ) { holder -> TeamHolderRow(holder) }
    }
}

/** The headings and the empty lines of a role's page, by what it is of. */
private class RoleWords(
    val directory: String,
    val reaches: String,
    val noRules: String,
    val manages: String,
    val owners: String,
    val holders: String,
    val noHolders: String,
    val noMatch: String,
)

@Composable
private fun roleWords(kindId: String) = RoleWords(
    directory = stringResource(R.string.team_role_directory),
    reaches = stringResource(R.string.approval_field_reaches),
    noRules = stringResource(R.string.team_role_no_rules),
    manages = stringResource(R.string.team_role_manages),
    owners = stringResource(R.string.team_role_tag_owners),
    holders = stringResource(
        when (kindId) {
            Sdk.SidecarTeamAccessTag -> R.string.team_role_tag_devices
            Sdk.SidecarTeamAccessGroup -> R.string.team_role_group_people
            else -> R.string.team_role_people
        },
    ),
    noHolders = stringResource(
        when (kindId) {
            Sdk.SidecarTeamAccessTag -> R.string.team_role_tag_empty
            Sdk.SidecarTeamAccessGroup -> R.string.team_role_group_empty
            else -> R.string.team_role_empty
        },
    ),
    noMatch = stringResource(R.string.bot_agents_no_match),
)

private fun KitColumnScope.role(
    role: TeamRoleUi,
    row: TeamRoleRow,
    ui: TeamRolesUi,
    words: RoleWords,
    manages: String?,
    actions: TeamRolesActions,
) {
    if (row.rangeId == Sdk.SidecarTeamRangeNone) {
        group("range") {
            KitFacts(listOf(KitFact(stringResource(R.string.team_roles_range), stringResource(R.string.team_roles_range_none))))
        }
    }
    if (row.rangeId == RANGE_OWN) {
        group("range") {
            KitRow(
                title = stringResource(R.string.team_roles_range),
                supporting = stringResource(R.string.team_roles_block_taken, kitCount(row.rangeTaken), kitCount(row.rangeSize)),
                end = KitEnd.Value(pageAddress(row.range)),
            )
        }
    }
    if (row.directory) note(words.directory)
    title(words.reaches, key = "title:reaches")
    if (role.rules.isEmpty()) block("rules:none") { KitMessage(words.noRules, inCard = true) }
    rows(role.rules, key = { "rule:" + it.key }) { TeamRuleLines(it) }
    if (role.rules.size < row.ruleCount) {
        block("rules:more", KitBlock.Note) {
            KitNote(stringResource(R.string.team_role_rules_shown, kitCount(role.rules.size), kitCount(row.ruleCount)))
        }
        group("rules:all") { KitRow(stringResource(R.string.bot_agents_show_all), end = KitEnd.Go(), onClick = { actions.openRules(row.key) }) }
    }
    if (row.own) {
        // the half that Owners and Admins sign has a page of its own
        group("manages") {
            KitRow(
                title = words.manages,
                titleLines = KIT_WHOLE,
                supporting = manages,
                end = KitEnd.Go(if (manages == null) stringResource(R.string.none) else null),
                onClick = { actions.openRights(row.key) },
            )
        }
    } else if (manages != null) {
        title(words.manages, key = "title:manages")
        group("manages") { KitRow(title = manages, titleLines = KIT_WHOLE) }
    }
    if (role.owners.isNotEmpty()) {
        title(words.owners, key = "title:owners")
        group("owners") { KitRow(title = teamSelectors(role.owners), titleLines = KIT_WHOLE) }
    }
    title(words.holders, key = "title:holders")
    // a group's people are changed on their own page, in the same draft
    if (ui.editReasonId.isEmpty() && !row.directory && (row.own || row.kindId == Sdk.SidecarTeamAccessGroup) && row.markId != MARK_REMOVED) {
        group("holders:edit") {
            KitRow(stringResource(R.string.team_group_edit), end = KitEnd.Go(), onClick = { actions.openGroup(row.key) })
        }
    }
    if (ui.showHolderSearch) {
        block("holders:search") { TeamSearch(ui.holderQuery, stringResource(R.string.team_people_search), actions::searchHolders) }
    }
    if (ui.holders.rows.isEmpty()) {
        block("holders:none") { KitMessage(if (ui.holderQuery.isEmpty()) words.noHolders else words.noMatch, inCard = true) }
    }
}

/** The policy's selectors, group:design or tag:db, as it writes them. */
internal fun teamSelectors(selectors: List<String>): String = pageAddress(selectors.joinToString(", "))

/** One rule from the side of whom it is for: where it leads, with what, and until when. */
@Composable
internal fun TeamRuleLines(rule: TeamRuleRow) {
    KitRow(
        title = teamRuleTitle(rule),
        titleLines = KIT_WHOLE,
        supporting = listOfNotNull(
            teamSelectors(rule.to),
            kitFacts(teamSelectors(rule.allow), rule.ports.ifEmpty { null }?.let(::teamSelectors)),
            if (rule.request) stringResource(R.string.team_role_rule_request) else null,
            when {
                rule.expired -> stringResource(R.string.claim_expired)
                0 < rule.expiresMillis -> kitFacts(stringResource(R.string.expires), pageDate(rule.expiresMillis))
                else -> null
            },
            rule.note.ifEmpty { null }?.let(::pageWritten),
        ).filter { it.isNotBlank() }.joinToString("\n"),
    )
}

@Composable
private fun TeamHolderRow(holder: TeamRoleHolder) {
    KitRow(
        title = if (holder.isPerson) teamPersonName(holder.email) else holder.deviceName.ifEmpty { null }?.let(::pageName) ?: teamShortId(holder.deviceId).orEmpty(),
        modifier = Modifier.semantics { isSensitiveData = true },
        supporting = holder.facts(),
    )
}

@Composable
private fun TeamRoleHolder.facts(): String? = if (isPerson) {
    kitFacts(
        if (me) stringResource(R.string.team_people_you) else null,
        teamPersonId(email, memberId),
        if (0 < deviceCount) pluralStringResource(R.plurals.team_roles_devices, deviceCount.toInt(), deviceCount.toInt()) else null,
        when {
            !inTeam -> stringResource(R.string.team_role_not_in_team)
            !inForce -> stringResource(R.string.team_role_not_in_force)
            else -> null
        },
    )
} else {
    kitFacts(
        address.ifEmpty { null }?.let(::pageAddress),
        email.ifEmpty { null }?.let(::pageAddress),
        if (ephemeral) stringResource(R.string.team_role_temporary_device) else null,
        when (stateId) {
            "" -> null
            Sdk.SidecarTeamAccessDeviceSuspended -> stringResource(R.string.bridge_device_suspended)
            Sdk.SidecarTeamAccessDeviceExpired -> stringResource(R.string.claim_expired)
            // somebody has to let it in anew
            Sdk.SidecarTeamAccessDeviceParked -> stringResource(R.string.waiting_for_approval)
            else -> stringResource(R.string.sidecar_state_unavailable)
        },
    )
}
