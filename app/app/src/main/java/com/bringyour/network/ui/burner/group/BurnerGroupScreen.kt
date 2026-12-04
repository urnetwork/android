package com.bringyour.network.ui.burner.group

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.burner.BurnerCentered
import com.bringyour.network.ui.burner.BurnerCheckLine
import com.bringyour.network.ui.burner.BurnerCountPill
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerHostLines
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.BurnerSdkMessage
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.rememberBurnerCopier
import com.bringyour.network.ui.theme.Black

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerGroupScreen(
    place: GroupPlace,
    viewModel: BurnerGroupViewModel,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit,
) {
    val model = viewModel.model
    val ui = model.ui
    val copiedMillis = viewModel.settings.home.copiedShownMillis
    val leave = {
        model.hide()
        onBack()
    }
    LifecycleResumeEffect(viewModel, place) {
        model.show(place)
        onPauseOrDispose { model.hide() }
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = Black,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (place) {
                            GroupPlace.New -> stringResource(id = R.string.burner_new_group)
                            is GroupPlace.Detail -> stringResource(id = R.string.burner_group)
                            is GroupPlace.AddPeople -> stringResource(id = R.string.burner_group_add_people)
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Black),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val failure = ui.failure
            when {
                !sidecarSurfaceShows(ui.host) -> BurnerHostLines(sidecarStateWords(ui.host))
                ui.loading && !ui.created && !ui.deleted -> BurnerCentered { CircularProgressIndicator() }
                failure != null && !ui.created && !ui.deleted -> BurnerCentered {
                    GroupFailure(failure)
                    TextButton(onClick = model::retry) { Text(stringResource(id = R.string.retry)) }
                }
                !ui.ready && !ui.created && !ui.deleted -> BurnerHostLines(sidecarStateWords(ui.host))
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (ui.host is SidecarHostState.Offline) {
                        item {
                            val words = sidecarStateWords(ui.host)
                            Text(stringResource(id = words.lineId), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    when (place) {
                        GroupPlace.New -> newGroup(ui, model, open)
                        is GroupPlace.Detail -> groupDetails(ui, model, copiedMillis, open, leave)
                        is GroupPlace.AddPeople -> addPeople(ui, model, leave)
                    }
                }
            }
        }
    }
    if (ui.confirmingDelete) {
        AlertDialog(
            onDismissRequest = model::cancelDelete,
            title = { Text(stringResource(id = R.string.burner_group_delete)) },
            text = { Text(stringResource(id = R.string.burner_group_delete_line)) },
            confirmButton = {
                TextButton(onClick = model::delete) {
                    Text(stringResource(id = R.string.burner_group_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = model::cancelDelete) { Text(stringResource(id = R.string.cancel)) }
            },
        )
    }
    if (ui.inviting || ui.invitation != null) {
        InviteDialog(ui, model, copiedMillis)
    }
}

private fun LazyListScope.newGroup(
    ui: GroupUi,
    model: BurnerGroupScreenModel<*>,
    open: (BurnerRoute) -> Unit,
) {
    if (ui.created) {
        item {
            Text(stringResource(id = R.string.burner_group_created), style = MaterialTheme.typography.titleMedium)
            if (ui.createdAddress.isNotEmpty()) {
                Text(burnerLine(ui.createdAddress), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { open(BurnerRoute.Group(ui.createdAddress)) }) {
                    Text(stringResource(id = R.string.burner_group_open))
                }
            } else {
                TextButton(onClick = model::retry) { Text(stringResource(id = R.string.retry)) }
            }
        }
        item { GroupResultLines(ui, showInvitation = false) }
        return
    }
    item {
        val enabled = ui.ready && !ui.busy
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(id = R.string.burner_group_new_line), color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = ui.form.localPart,
                onValueChange = model::editLocalPart,
                label = { Text(stringResource(id = R.string.burner_address_label)) },
                suffix = { Text(burnerLine(ui.suffix)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = enabled,
            )
            BurnerCheckLine(ui.addressCheck, onCheckAgain = model::checkAddress)
            OutlinedTextField(
                value = ui.form.displayName,
                onValueChange = model::editDisplayName,
                label = { Text(stringResource(id = R.string.burner_inbox_name)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = enabled,
            )
            Row(
                Modifier.fillMaxWidth().toggleable(
                    value = ui.form.isPrivate,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = model::editPrivate,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(id = R.string.burner_group_private), modifier = Modifier.weight(1f))
                Switch(checked = ui.form.isPrivate, onCheckedChange = null, enabled = enabled)
            }
        }
    }
    peoplePicker(ui, model)
    item {
        Button(onClick = model::create, enabled = ui.canCreate) {
            Text(stringResource(id = if (ui.result?.outcome is SidecarAnswer.ApprovalPending) R.string.retry else R.string.burner_group_create))
        }
        GroupResultLines(ui, showInvitation = false)
    }
}

private fun LazyListScope.groupDetails(
    ui: GroupUi,
    model: BurnerGroupScreenModel<*>,
    copiedMillis: Long,
    open: (BurnerRoute) -> Unit,
    leave: () -> Unit,
) {
    if (ui.deleted) {
        item {
            Text(stringResource(id = R.string.burner_group_deleted), style = MaterialTheme.typography.titleMedium)
            Button(onClick = leave) { Text(stringResource(id = R.string.done)) }
        }
        return
    }
    val group = ui.group
    if (group == null) {
        item { Text(stringResource(id = R.string.burner_group_unavailable)) }
        return
    }
    item {
        val copier = rememberBurnerCopier(group.address, copiedMillis, R.string.burner_address_label)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                burnerLine(group.address), modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace,
            )
            TextButton(onClick = copier.copy) {
                Text(stringResource(id = if (copier.copied) R.string.copied else R.string.copy))
            }
        }
    }
    item { PeopleHeading() }
    if (ui.members.isEmpty()) {
        item { Text(stringResource(id = R.string.burner_group_nobody), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    items(ui.members, key = { it.id }) { person ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PersonName(person, Modifier.weight(1f))
            if (group.manages && !person.me) {
                val action = stringResource(id = R.string.remove)
                val description = stringResource(R.string.burner_group_remove_person_accessibility, personTitle(person))
                TextButton(onClick = { model.remove(person.id, group.repoId) }, enabled = ui.canManage) {
                    Text(action, Modifier.clearAndSetSemantics { contentDescription = description })
                }
            }
        }
    }
    if (group.manages) {
        item {
            Button(onClick = { open(BurnerRoute.GroupPeople(group.address)) }, enabled = ui.canManage) {
                Text(stringResource(id = R.string.burner_group_add_people))
            }
        }
    }
    item {
        Surface(
            onClick = { open(BurnerRoute.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId)) },
            enabled = group.repoId.isNotBlank(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.burner_folder_inbox),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                ui.preview?.unread?.let { BurnerCountPill(it) }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
        }
    }
    items(ui.preview?.latest.orEmpty(), key = { it.id }) { row ->
        val unread = stringResource(id = R.string.burner_unread_mark)
        Surface(
            onClick = { open(BurnerRoute.Message(row.id)) },
            modifier = if (row.unread) Modifier.semantics { stateDescription = unread } else Modifier,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Text(
                    row.sender.ifEmpty { stringResource(id = R.string.burner_no_sender) },
                    fontWeight = if (row.unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    row.subject.ifEmpty { stringResource(id = R.string.burner_no_subject) },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    item { GroupResultLines(ui, showInvitation = false) }
    if (group.manages) {
        item {
            TextButton(onClick = model::askDelete, enabled = ui.canManage) {
                Text(stringResource(id = R.string.burner_group_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun LazyListScope.addPeople(ui: GroupUi, model: BurnerGroupScreenModel<*>, leave: () -> Unit) {
    val group = ui.group
    if (group == null || !group.manages) {
        item { Text(stringResource(id = R.string.burner_group_unavailable)) }
        return
    }
    item { Text(burnerLine(group.address), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    peoplePicker(ui, model)
    item {
        if (ui.result?.outcome is SidecarAnswer.Done && ui.result.added.isNotEmpty()) {
            Button(onClick = leave) { Text(stringResource(id = R.string.done)) }
        } else {
            Button(onClick = model::addSelected, enabled = ui.canAdd) {
                Text(stringResource(id = R.string.burner_group_add_people))
            }
        }
        GroupResultLines(ui, showInvitation = false)
    }
}

private fun LazyListScope.peoplePicker(ui: GroupUi, model: BurnerGroupScreenModel<*>) {
    item {
        PeopleHeading()
        val failure = ui.peopleFailure
        if (failure == null) {
            OutlinedTextField(
                value = ui.query,
                onValueChange = model::searchPeople,
                label = { Text(stringResource(id = R.string.burner_search_title)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = ui.ready && !ui.busy,
            )
        } else {
            GroupFailure(failure)
            TextButton(onClick = model::retry) { Text(stringResource(id = R.string.retry)) }
        }
    }
    items(ui.candidates, key = { it.id }) { person ->
        val chosen = person.id in ui.selected
        val enabled = ui.ready && !ui.busy
        Row(
            modifier = Modifier.fillMaxWidth().toggleable(
                value = chosen,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { model.togglePerson(person.id) },
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = chosen, onCheckedChange = null, enabled = enabled)
            PersonName(person, Modifier.weight(1f))
        }
    }
    item {
        val directory = ui.directory
        if (ui.canInvite || directory?.canInvite == true) {
            TextButton(onClick = model::askInvite, enabled = ui.canInvite) {
                Text(stringResource(id = R.string.burner_group_invite))
            }
        } else if (directory?.signedIn == true && !directory.team) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(id = R.string.burner_group_invite), Modifier.weight(1f))
                Text(stringResource(id = R.string.coming_soon), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PeopleHeading() {
    Text(
        stringResource(id = R.string.burner_group_people_heading),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun PersonName(person: GroupPersonRow, modifier: Modifier = Modifier) {
    val title = personTitle(person)
    Column(modifier) {
        Text(title)
        if (person.address.isNotBlank() && person.address != title) {
            Text(burnerLine(person.address), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun personTitle(person: GroupPersonRow): String =
    if (person.me) stringResource(id = R.string.route_you)
    else burnerLine(person.name.ifEmpty { person.address }.ifEmpty { person.id })

@Composable
private fun GroupResultLines(ui: GroupUi, showInvitation: Boolean) {
    val reply = ui.result
    if (ui.inviting && !showInvitation) return
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        if (ui.busy) CircularProgressIndicator()
        if (reply == null) return@Column
        if (reply.failed.isNotEmpty()) {
            Text(stringResource(id = R.string.burner_group_partial))
            for (failure in reply.failed) {
                val person = (ui.candidates + ui.members).firstOrNull { it.id == failure.memberId }
                Text(person?.let { personTitle(it) } ?: burnerLine(failure.memberId))
                GroupAnswer(failure.answer)
            }
        } else {
            GroupAnswer(reply.outcome)
        }
    }
}

@Composable
private fun GroupAnswer(answer: SidecarAnswer) {
    when (answer) {
        is SidecarAnswer.ApprovalPending, is SidecarAnswer.CosignsPending -> Text(stringResource(id = R.string.burner_waiting))
        is SidecarAnswer.Refused -> if (answer.code == SidecarAnswers.CODE_MALFORMED_ANSWER) {
            Text(stringResource(id = R.string.burner_group_write_unknown))
        } else {
            GroupFailure(BurnerFailure(answer.code, answer.message))
        }
        is SidecarAnswer.Done -> Unit
    }
}

@Composable
private fun GroupFailure(failure: BurnerFailure) {
    if (failure.message.isNotEmpty()) BurnerSdkMessage(failure.message)
    else Text(stringResource(id = if (failure.code == "group_changed") R.string.burner_group_unavailable else R.string.burner_unavailable))
}

@Composable
private fun InviteDialog(ui: GroupUi, model: BurnerGroupScreenModel<*>, copiedMillis: Long) {
    val invitation = ui.invitation
    AlertDialog(
        onDismissRequest = model::dismissInvitation,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = {
            Text(stringResource(id = if (invitation == null) R.string.burner_group_invite else R.string.burner_group_invite_code))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(id = R.string.burner_group_invite_line))
                if (invitation == null) {
                    OutlinedTextField(
                        value = ui.inviteEmail,
                        onValueChange = model::editInviteEmail,
                        label = { Text(stringResource(id = R.string.site_app_email)) },
                        singleLine = true,
                        enabled = ui.canInvite && !ui.busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    )
                    GroupResultLines(ui, showInvitation = true)
                } else {
                    val copier = rememberBurnerCopier(invitation.code, copiedMillis, R.string.burner_group_invite_code)
                    Text(invitation.code, fontFamily = FontFamily.Monospace)
                    TextButton(onClick = { if (model.mayCopy(invitation)) copier.copy() }) {
                        Text(stringResource(id = if (copier.copied) R.string.copied else R.string.copy))
                    }
                }
            }
        },
        confirmButton = {
            if (invitation == null) {
                TextButton(onClick = model::sendInvite, enabled = ui.maySendInvitation) {
                    Text(stringResource(id = R.string.burner_group_create_invite))
                }
            } else {
                TextButton(onClick = model::dismissInvitation) { Text(stringResource(id = R.string.done)) }
            }
        },
        dismissButton = {
            if (invitation == null) {
                TextButton(onClick = model::dismissInvitation) { Text(stringResource(id = R.string.cancel)) }
            }
        },
    )
}
