package com.bringyour.network.ui.burner.group

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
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
import com.bringyour.network.ui.burner.BurnerCheck
import com.bringyour.network.ui.burner.BurnerCheckLine
import com.bringyour.network.ui.burner.BurnerCount
import com.bringyour.network.ui.burner.BurnerCountPill
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerHostLines
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.BurnerSdkMessage
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.rememberBurnerCopier
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.CoralFill
import com.bringyour.network.ui.theme.InkOnBright
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint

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
    val previewLimit = viewModel.settings.previewLimit
    val bodyScroll = key(viewModel, place, ui.bodyScrollVersion) { rememberLazyListState() }
    val loadScroll = key(viewModel, place) { rememberLazyListState() }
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
        containerColor = PageBackground,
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).tabletReadableColumn().fillMaxSize()) {
            val failure = ui.failure
            val showingReceipt = ui.created || ui.deleted
            val showingLoadRegion = !showingReceipt && (ui.loading || failure != null)
            val unavailable = !sidecarSurfaceShows(ui.host) ||
                (!ui.ready && !ui.loading && failure == null && !showingReceipt)
            if (unavailable) {
                BurnerHostLines(sidecarStateWords(ui.host))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = if (showingLoadRegion) loadScroll else bodyScroll,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (ui.host is SidecarHostState.Offline) {
                        item {
                            val words = sidecarStateWords(ui.host)
                            Text(stringResource(id = words.lineId), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (showingLoadRegion) {
                        item { GroupLoadRegion(place, failure.takeUnless { ui.loading }, previewLimit, model::retry) }
                    } else {
                        when (place) {
                            GroupPlace.New -> newGroup(ui, model, open)
                            is GroupPlace.Detail -> groupDetails(ui, model, copiedMillis, previewLimit, open, leave)
                            is GroupPlace.AddPeople -> addPeople(ui, model, leave)
                        }
                    }
                }
            }
        }
    }
    if (ui.confirmingDelete) {
        FoldSafeAlertDialog(
            onDismissRequest = model::cancelDelete,
            title = { Text(stringResource(id = R.string.burner_group_delete)) },
            text = { Text(stringResource(id = R.string.burner_group_delete_line)) },
            confirmButton = {
                Button(
                    onClick = model::delete,
                    colors = ButtonDefaults.buttonColors(containerColor = CoralFill, contentColor = InkOnBright),
                ) {
                    Text(stringResource(id = R.string.burner_group_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = model::cancelDelete) { Text(stringResource(id = R.string.cancel)) }
            },
        )
    }
    ui.confirmingRemove?.let { person ->
        FoldSafeAlertDialog(
            onDismissRequest = model::cancelRemove,
            title = { Text(stringResource(R.string.burner_group_remove_person_accessibility, personTitle(person))) },
            text = { Text(stringResource(id = R.string.burner_group_remove_line)) },
            confirmButton = {
                Button(
                    onClick = model::remove,
                    colors = ButtonDefaults.buttonColors(containerColor = CoralFill, contentColor = InkOnBright),
                ) {
                    Text(stringResource(id = R.string.remove))
                }
            },
            dismissButton = {
                TextButton(onClick = model::cancelRemove) { Text(stringResource(id = R.string.cancel)) }
            },
        )
    }
    if (ui.inviting || ui.invitation != null) {
        InviteDialog(ui, model, copiedMillis)
    }
}

@Composable
private fun GroupLoadRegion(place: GroupPlace, failure: BurnerFailure?, previewLimit: Int, retry: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        if (failure == null) {
            SkeletonGroup(Modifier.fillMaxWidth()) {
                GroupLoadLayout(place, previewLimit, shimmer = true)
            }
        } else {
            GroupLoadLayout(place, previewLimit, shimmer = false)
            GroupReadFailure(failure, retry, Modifier.matchParentSize(), primaryRetry = true)
        }
    }
}

@Composable
private fun GroupLoadLayout(place: GroupPlace, previewLimit: Int, shimmer: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (place) {
            GroupPlace.New -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupPlaceholder(shimmer) { Text(stringResource(id = R.string.burner_group_new_line)) }
                GroupFieldPlaceholder(R.string.burner_address_label, shimmer)
                GroupPlaceholder(shimmer) { BurnerCheckLine(BurnerCheck.None, onCheckAgain = {}) }
                GroupFieldPlaceholder(R.string.burner_inbox_name, shimmer)
                GroupPlaceholder(shimmer) {
                    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(id = R.string.burner_group_private))
                    }
                }
            }
            is GroupPlace.Detail -> GroupPlaceholder(shimmer) {
                GroupAddressHeader(place.address) {
                    GroupCopyButton(copied = false, enabled = false, copy = {})
                }
            }
            is GroupPlace.AddPeople -> GroupPlaceholder(shimmer) { Text(burnerLine(place.address)) }
        }
        if (place is GroupPlace.Detail) {
            GroupPlaceholder(shimmer) { PeopleHeading() }
            GroupPlaceholder(shimmer) { GroupMemberRow { GroupNobody() } }
            GroupPlaceholder(shimmer) { GroupInboxHeading(unread = null) }
            GroupPreviewPlaceholders(previewLimit, shimmer)
        } else {
            Column {
                GroupPlaceholder(shimmer) { PeopleHeading() }
                GroupFieldPlaceholder(R.string.burner_search_title, shimmer)
            }
            val action = if (place == GroupPlace.New) R.string.burner_group_create else R.string.burner_group_add_people
            GroupPlaceholder(shimmer) {
                Button(onClick = {}, modifier = Modifier.fillMaxWidth(), enabled = false) {
                    Text(stringResource(id = action))
                }
            }
        }
    }
}

@Composable
private fun GroupFieldPlaceholder(label: Int, shimmer: Boolean) {
    GroupPlaceholder(shimmer, shape = MaterialTheme.shapes.extraSmall) {
        OutlinedTextField(
            value = "",
            onValueChange = {},
            label = { Text(stringResource(id = label)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = false,
        )
    }
}

/** Measures the row at the current width and font scale, reserving its space for the body or its failure. */
@Composable
private fun GroupPlaceholder(
    shimmer: Boolean,
    shape: Shape = MaterialTheme.shapes.medium,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.alpha(0f).clearAndSetSemantics {}) { content() }
        if (shimmer) {
            Box(Modifier.matchParentSize().clip(shape).background(MainBorderBase).skeletonShimmer())
        }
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
                Button(onClick = { open(BurnerRoute.Group(ui.createdAddress)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(id = R.string.burner_group_open))
                }
            } else {
                Button(onClick = model::retry, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(id = R.string.retry))
                }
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
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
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
        Button(onClick = model::create, modifier = Modifier.fillMaxWidth(), enabled = ui.canCreate) {
            Text(stringResource(id = if (ui.result?.outcome is SidecarAnswer.ApprovalPending) R.string.retry else R.string.burner_group_create))
        }
        GroupResultLines(ui, showInvitation = false)
    }
}

private fun LazyListScope.groupDetails(
    ui: GroupUi,
    model: BurnerGroupScreenModel<*>,
    copiedMillis: Long,
    previewLimit: Int,
    open: (BurnerRoute) -> Unit,
    leave: () -> Unit,
) {
    if (ui.deleted) {
        item {
            Text(stringResource(id = R.string.burner_group_deleted), style = MaterialTheme.typography.titleMedium)
            Button(onClick = leave, modifier = Modifier.fillMaxWidth()) { Text(stringResource(id = R.string.done)) }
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
        GroupAddressHeader(group.address) {
            GroupCopyButton(copier.copied, copy = copier.copy)
        }
    }
    item { PeopleHeading() }
    if (ui.members.isEmpty()) {
        item { GroupMemberRow { GroupNobody() } }
    }
    items(ui.members, key = { it.id }) { person ->
        GroupMemberRow {
            PersonName(person, Modifier.weight(1f))
            if (group.manages && !person.me) {
                val action = stringResource(id = R.string.remove)
                val description = stringResource(R.string.burner_group_remove_person_accessibility, personTitle(person))
                TextButton(onClick = { model.askRemove(person.id, group.repoId) }, enabled = ui.canManage) {
                    Text(action, Modifier.clearAndSetSemantics { contentDescription = description })
                }
            }
        }
    }
    if (group.manages) {
        item {
            Button(
                onClick = { open(BurnerRoute.GroupPeople(group.address)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = ui.canManage,
            ) {
                Text(stringResource(id = R.string.burner_group_add_people))
            }
        }
    }
    item {
        val openInbox = { open(BurnerRoute.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId)) }
        val canOpenInbox = group.repoId.isNotBlank()
        if (!group.manages && canOpenInbox) {
            Button(
                onClick = openInbox,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(0.dp),
            ) {
                GroupInboxHeading(ui.preview?.unread)
            }
        } else {
            Surface(
                onClick = openInbox,
                enabled = canOpenInbox,
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                GroupInboxHeading(ui.preview?.unread)
            }
        }
    }
    item { GroupInboxPreview(ui, previewLimit, model::retry, open) }
    item { GroupResultLines(ui, showInvitation = false) }
    if (group.manages) {
        item {
            TextButton(onClick = model::askDelete, enabled = ui.canManage) {
                Text(stringResource(id = R.string.burner_group_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun GroupAddressHeader(address: String, copyButton: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            burnerLine(address), modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace,
        )
        copyButton()
    }
}

@Composable
private fun GroupMemberRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun GroupNobody() {
    Text(stringResource(id = R.string.burner_group_nobody), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun GroupInboxHeading(unread: BurnerCount?) {
    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(id = R.string.burner_folder_inbox),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        unread?.let { BurnerCountPill(it) }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextFaint)
    }
}

@Composable
private fun GroupInboxPreview(ui: GroupUi, limit: Int, retry: () -> Unit, open: (BurnerRoute) -> Unit) {
    val preview = ui.preview
    val failure = ui.previewFailure
    val incomplete = preview != null && preview.latest.isEmpty() && preview.unread == null
    Box(Modifier.fillMaxWidth()) {
        if (ui.previewLoading && (preview == null || incomplete)) {
            SkeletonGroup(Modifier.fillMaxWidth()) { GroupPreviewPlaceholders(limit, shimmer = true) }
        } else {
            GroupPreviewPlaceholders(limit, shimmer = false)
            when {
                failure != null || incomplete -> GroupReadFailure(failure, retry, Modifier.matchParentSize())
                preview == null -> Unit
                preview.latest.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (row in preview.latest) {
                        key(row.id) { GroupInboxMessage(row) { open(BurnerRoute.Message(row.id)) } }
                    }
                }
                else -> Text(
                    stringResource(id = R.string.burner_no_mail),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun GroupPreviewPlaceholders(limit: Int, shimmer: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(limit) {
            GroupPlaceholder(shimmer) {
                GroupInboxMessageLines(
                    sender = stringResource(id = R.string.burner_no_sender),
                    subject = stringResource(id = R.string.burner_no_subject),
                    unread = true,
                )
            }
        }
    }
}

@Composable
private fun GroupInboxMessage(row: GroupPreviewMessage, open: () -> Unit) {
    val unread = stringResource(id = R.string.burner_unread_mark)
    Surface(
        onClick = open,
        modifier = if (row.unread) Modifier.semantics { stateDescription = unread } else Modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        GroupInboxMessageLines(row.sender, row.subject, row.unread)
    }
}

@Composable
private fun GroupInboxMessageLines(sender: String, subject: String, unread: Boolean) {
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        Text(
            sender.ifEmpty { stringResource(id = R.string.burner_no_sender) },
            fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            subject.ifEmpty { stringResource(id = R.string.burner_no_subject) },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GroupReadFailure(
    failure: BurnerFailure?,
    retry: () -> Unit,
    modifier: Modifier,
    primaryRetry: Boolean = false,
) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        if (failure == null) Text(stringResource(id = R.string.burner_unavailable))
        else GroupFailure(failure)
        val label = stringResource(id = R.string.retry)
        if (primaryRetry) {
            Button(onClick = retry, modifier = Modifier.fillMaxWidth()) { Text(label) }
        } else {
            TextButton(onClick = retry) { Text(label) }
        }
    }
}

@Composable
private fun GroupCopyButton(copied: Boolean, enabled: Boolean = true, copy: () -> Unit) {
    TextButton(onClick = copy, enabled = enabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ContentCopy, contentDescription = null)
            Text(stringResource(id = if (copied) R.string.copied else R.string.copy))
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
            Button(onClick = leave, modifier = Modifier.fillMaxWidth()) { Text(stringResource(id = R.string.done)) }
        } else {
            Button(onClick = model::addSelected, modifier = Modifier.fillMaxWidth(), enabled = ui.canAdd) {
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
        val chosen = person.alreadyMember || person.id in ui.selected
        val enabled = ui.ready && !ui.busy && !person.alreadyMember && ui.peopleScope != GroupPeopleScope.Unavailable
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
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
    val directory = ui.directory
    if (ui.peopleScope == GroupPeopleScope.MemberTeam && directory?.canInvite == true) {
        item {
            TextButton(onClick = model::askInvite, enabled = ui.canInvite) {
                Text(stringResource(id = R.string.burner_group_invite))
            }
        }
    } else if (ui.peopleScope == GroupPeopleScope.Memberless) {
        item {
            Column {
                Text(stringResource(R.string.burner_group_if_personal), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.burner_group_create_team_to_add_people))
            }
        }
    } else if (ui.peopleScope == GroupPeopleScope.StandingTeam) {
        item { Text(stringResource(R.string.burner_group_member_sign_in), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    } else if (ui.peopleScope == GroupPeopleScope.Unavailable) {
        item { Text(stringResource(R.string.burner_group_team_status_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
    val bodyScroll = rememberScrollState()
    FoldSafeAlertDialog(
        onDismissRequest = model::dismissInvitation,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = {
            Text(stringResource(id = if (invitation == null) R.string.burner_group_invite else R.string.burner_group_invite_code))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(bodyScroll),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                    GroupCopyButton(copier.copied) { if (model.mayCopy(invitation)) copier.copy() }
                }
            }
        },
        confirmButton = {
            if (invitation == null) {
                Button(onClick = model::sendInvite, enabled = ui.maySendInvitation) {
                    Text(stringResource(id = R.string.burner_group_create_invite))
                }
            } else {
                Button(onClick = model::dismissInvitation) { Text(stringResource(id = R.string.done)) }
            }
        },
        dismissButton = {
            if (invitation == null) {
                TextButton(onClick = model::dismissInvitation) { Text(stringResource(id = R.string.cancel)) }
            }
        },
    )
}
