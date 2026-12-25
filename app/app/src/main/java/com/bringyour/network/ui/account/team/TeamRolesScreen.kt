package com.bringyour.network.ui.account.team

import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R

/** An access and an identity provider's group as the team's rules write them, the same in every language. */
private const val REACH_EXAMPLE = "tag:build#tcp:22"
private const val GROUP_EXAMPLE = "staff@idp.example"

/** The team's own roles (DESIGN-UI TM5 and TM6): the list, one role, its change, and what the change does. */
internal fun LazyListScope.teamRolesItems(ui: TeamRolesUi, actions: TeamRolesActions) {
    ui.refusal?.let { refusal ->
        item { TeamRoleNotice(refusal.ifBlank { stringResource(R.string.sidecar_state_unavailable) }) }
    }
    when (val page = ui.page) {
        TeamRolesPage.Opening -> item { TeamPeopleStatusText(R.string.loading) }
        is TeamRolesPage.Failed -> {
            item { TeamRoleNotice(page.message.ifBlank { stringResource(R.string.sidecar_state_unavailable) }) }
            item { TeamPeopleButton(R.string.retry, actions::reload, !ui.busy, primary = true) }
        }
        is TeamRolesPage.Roles -> {
            if (page.saved) item { TeamPeopleStatusText(R.string.bridge_visitor_saved) }
            if (page.all.roles.isEmpty()) item { TeamPeopleStatusText(R.string.team_role_none) }
            items(page.all.roles, key = { it.id }) { role -> TeamRoleRow(role) { actions.show(role) } }
            if (page.all.roles.isNotEmpty()) item { TeamMovesNoticeText(page.all.moves, planned = false) }
            item { TeamPeopleButton(R.string.team_role_new, { actions.edit(null) }, !ui.busy, primary = true) }
            item { TeamPeopleButton(R.string.team_wait_refresh, actions::reload, !ui.busy) }
        }
        is TeamRolesPage.Role -> {
            teamRoleItems(page.role, page.all.moves)
            item { TeamMovesNoticeText(page.all.moves, planned = false) }
            item { TeamPeopleButton(R.string.team_role_edit, { actions.edit(page.role) }, !ui.busy, primary = true) }
            item { TeamPeopleButton(R.string.team_role_remove, { actions.takeAway(page.role) }, !ui.busy) }
        }
        is TeamRolesPage.Edit -> teamRoleEditItems(page, ui.busy, actions)
        is TeamRolesPage.Review -> teamRoleReviewItems(page, ui.busy, actions)
    }
    if (ui.busy && ui.page != TeamRolesPage.Opening) item { TeamPeopleStatusText(R.string.loading) }
}

/** Ids, addresses and emails read left to right in every language. */
@Composable
private fun ltr(text: String): String =
    BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl)
        .unicodeWrap(text, TextDirectionHeuristics.LTR)

@Composable
private fun TeamRoleNotice(text: String) {
    Text(
        text,
        modifier = Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            isSensitiveData = true
        },
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun TeamRoleHeading(@StringRes title: Int) {
    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun TeamRoleRow(role: TeamOwnRole, open: () -> Unit) {
    Surface(
        onClick = open,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).semantics { isSensitiveData = true },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(role.name, style = MaterialTheme.typography.bodyLarge)
            TeamRoleRange(role)
            Text(
                stringResource(R.string.team_people) + ": " + role.people.size + " · " +
                    stringResource(R.string.devices) + ": " + role.devices.size,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun TeamRoleRange(role: TeamOwnRole) {
    Text(ltr(role.range), style = MaterialTheme.typography.bodyMedium)
    Text(
        stringResource(R.string.team_role_usage, role.heldCount, role.hostCount),
        style = MaterialTheme.typography.labelMedium,
    )
}

/** Who and what a role holds and reaches. The name is read before the range. */
private fun LazyListScope.teamRoleItems(role: TeamOwnRole, moves: TeamAddressMoves?) {
    item {
        Column(Modifier.semantics { isSensitiveData = true }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(role.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            TeamRoleRange(role)
            if (role.managementName.isNotEmpty()) {
                Text(stringResource(R.string.team_role_rights) + ": " + stringResource(teamRoleOf(role.managementName).label()))
            }
        }
    }
    item { TeamRoleHeading(R.string.team_people) }
    if (role.people.isEmpty()) item { Text(stringResource(R.string.none)) }
    items(role.people) { person ->
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { isSensitiveData = true }) {
            Text(ltr(person.email), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (person.memberId == null) R.string.team_role_no_member else person.role.label()),
                style = MaterialTheme.typography.labelMedium,
            )
            if (person.rightsDue) Text(stringResource(R.string.team_role_rights_due), style = MaterialTheme.typography.labelMedium)
        }
    }
    item { TeamRoleHeading(R.string.team_role_reach) }
    if (role.reach.isEmpty() && !role.further) item { Text(stringResource(R.string.none)) }
    items(role.reach) { reach -> Text(ltr(reach.line), Modifier.semantics { isSensitiveData = true }) }
    if (role.further) item { Text(stringResource(R.string.team_role_reach_more)) }
    item { TeamRoleHeading(R.string.devices) }
    if (role.devices.isEmpty()) item { Text(stringResource(R.string.none)) }
    items(role.devices) { device ->
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { isSensitiveData = true }) {
            Text(ltr(device.address ?: device.id), style = MaterialTheme.typography.bodyLarge)
            if (device.address != null) Text(ltr(device.id), style = MaterialTheme.typography.labelMedium)
            role.deviceNotice(device, moves).label()?.let {
                Text(stringResource(it), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@StringRes
private fun TeamRoleDeviceNotice.label(): Int? = when (this) {
    TeamRoleDeviceNotice.None -> null
    TeamRoleDeviceNotice.NoAddress -> R.string.team_role_no_address
    TeamRoleDeviceNotice.MovesOnceOn -> R.string.team_role_moves_on
    TeamRoleDeviceNotice.MovesWithRoom -> R.string.team_role_moves_room
    TeamRoleDeviceNotice.Outside -> R.string.team_role_outside
}

/** Whether devices keep the addresses they hold, until when, and which devices that waits for (DESIGN 17.4). */
@Composable
private fun TeamMovesNoticeText(moves: TeamAddressMoves?, planned: Boolean) {
    val label = when (teamMovesNotice(moves, planned)) {
        TeamMovesNotice.None -> return
        TeamMovesNotice.FromThisSave -> R.string.team_role_moves_save
        TeamMovesNotice.FromNextChange -> R.string.team_role_moves_next
        TeamMovesNotice.UpdateFirst -> R.string.team_role_moves_update
        TeamMovesNotice.Unknown -> R.string.team_role_moves_unknown
    }
    Column(Modifier.fillMaxWidth().semantics { isSensitiveData = true }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label))
        if (moves != null && moves.state == TeamAddressMovesState.Waiting) {
            moves.devices.forEach { Text(ltr(it), style = MaterialTheme.typography.labelMedium) }
            if (moves.more) Text(stringResource(R.string.team_role_moves_more), style = MaterialTheme.typography.labelMedium)
        }
    }
}

private fun LazyListScope.teamRoleEditItems(page: TeamRolesPage.Edit, busy: Boolean, actions: TeamRolesActions) {
    val role = page.role
    val draft = page.draft
    if (role == null) {
        item { TeamRoleField(R.string.team_role_name, draft.name, busy) { actions.draft(draft.copy(name = it)) } }
        item {
            TeamRoleField(
                R.string.team_role_group, draft.group, busy, hint = stringResource(R.string.team_role_group_hint, GROUP_EXAMPLE),
                keyboard = KeyboardType.Email,
            ) { actions.draft(draft.copy(group = it)) }
        }
    } else {
        item {
            Text(
                role.name, Modifier.semantics { heading(); isSensitiveData = true },
                style = MaterialTheme.typography.headlineSmall,
            )
        }
    }
    item {
        TeamRoleField(R.string.team_role_range, draft.range, busy, hint = stringResource(R.string.team_role_range_hint)) {
            actions.draft(draft.copy(range = it))
        }
    }
    item { TeamRoleHeading(R.string.team_people) }
    items(role?.people.orEmpty()) { person ->
        TeamRoleCheck(person.email, person.email !in draft.leaving, busy) { stays ->
            actions.draft(draft.copy(leaving = if (stays) draft.leaving - person.email else draft.leaving + person.email))
        }
    }
    item {
        TeamRoleField(R.string.team_role_people_add, draft.people, busy, lines = true, keyboard = KeyboardType.Email) {
            actions.draft(draft.copy(people = it))
        }
    }
    item { TeamRoleHeading(R.string.team_role_reach) }
    items(role?.reach.orEmpty()) { reach ->
        TeamRoleCheck(reach.line, reach !in draft.dropped, busy) { stays ->
            actions.draft(draft.copy(dropped = if (stays) draft.dropped - reach else draft.dropped + reach))
        }
    }
    item {
        TeamRoleField(
            R.string.team_role_reach_add, draft.reach, busy, lines = true, wrong = !draft.reachReads,
            hint = stringResource(R.string.team_role_reach_hint, REACH_EXAMPLE),
        ) { actions.draft(draft.copy(reach = it)) }
    }
    item { TeamRoleHeading(R.string.team_role_rights) }
    item {
        Column(Modifier.selectableGroup()) {
            TeamRoleRight(R.string.none, draft.management.isEmpty(), busy) { actions.draft(draft.copy(management = "")) }
            for (right in teamRoleRights) {
                TeamRoleRight(right.label(), draft.management == right.wireName, busy) {
                    actions.draft(draft.copy(management = right.wireName))
                }
            }
        }
    }
    item { TeamPeopleButton(R.string.other_device_review, actions::review, !busy && draft.change(role) != null, primary = true) }
}

@Composable
private fun TeamRoleField(
    @StringRes label: Int,
    value: String,
    busy: Boolean,
    hint: String? = null,
    lines: Boolean = false,
    wrong: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        modifier = Modifier.fillMaxWidth().semantics { isSensitiveData = true },
        enabled = !busy,
        label = { Text(stringResource(label)) },
        supportingText = hint?.let { { Text(it) } },
        isError = wrong,
        singleLine = !lines,
        // names, addresses and rules are typed as they are written
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = keyboard,
        ),
    )
}

@Composable
private fun TeamRoleCheck(text: String, checked: Boolean, busy: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { isSensitiveData = true }
            .toggleable(value = checked, enabled = !busy, role = Role.Checkbox, onValueChange = change),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = !busy)
        Text(ltr(text))
    }
}

@Composable
private fun TeamRoleRight(@StringRes label: Int, chosen: Boolean, busy: Boolean, choose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected = chosen, enabled = !busy, role = Role.RadioButton, onClick = choose),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = chosen, onClick = null, enabled = !busy)
        Text(stringResource(label))
    }
}

/** What the save signs, whole: the role, each name with the member it stands for, and what the rules change. */
private fun LazyListScope.teamRoleReviewItems(page: TeamRolesPage.Review, busy: Boolean, actions: TeamRolesActions) {
    val plan = page.plan
    val removed = page.change.remove
    val role = (if (removed) plan.previous else plan.role) ?: return
    teamRoleItems(role, plan.moves)
    item { HorizontalDivider() }
    item { TeamMovesNoticeText(plan.moves, planned = true) }
    if (removed) {
        item { Text(stringResource(R.string.team_role_remove_effect)) }
        if (plan.moves != null && plan.moves.state != TeamAddressMovesState.Waiting) {
            item { Text(stringResource(R.string.team_role_remove_moves)) }
        }
    }
    items(plan.rightsKept) { person ->
        TeamRoleNotice(stringResource(R.string.team_role_rights_kept, ltr(person.email), stringResource(person.role.label())))
    }
    items(plan.names) { name -> TeamRoleNameRow(name) }
    items(plan.readers) { TeamRoleNotice(stringResource(R.string.team_role_readers, ltr(it.repoId), it.added, it.removed)) }
    items(plan.unseated) { TeamRoleNotice(stringResource(R.string.team_role_unseated, ltr(it.repoId), it.devices)) }
    items(plan.enclaves) { TeamRoleNotice(stringResource(R.string.team_role_enclave, ltr(it))) }
    item { Text(stringResource(R.string.team_role_rules, plan.rulesAdded, plan.rulesRemoved)) }
    if (plan.failedTests > 0) item { TeamRoleNotice(stringResource(R.string.team_role_tests_fail, plan.failedTests)) }
    if (plan.previewOnly) item { TeamPeopleStatusText(R.string.team_role_preview) }
    item {
        Button(
            onClick = actions::save,
            enabled = plan.canSave && !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(if (removed) R.string.team_role_remove else R.string.team_role_save)) }
    }
}

@Composable
private fun TeamRoleNameRow(name: TeamRoleName) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { isSensitiveData = true }) {
        Text(stringResource(if (name.stranger) R.string.team_role_stranger else R.string.team_role_stands, ltr(name.text), ltr(name.id)))
        if (name.person && !name.stranger) {
            Text(
                stringResource(name.role.label()) + " · " + stringResource(R.string.devices) + ": " + name.deviceCount,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        name.previousId?.let {
            Text(stringResource(R.string.team_role_stood, ltr(it)), style = MaterialTheme.typography.labelMedium)
        }
    }
}
