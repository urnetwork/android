package com.bringyour.network.ui.settings.approvals

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.balance.ComputeRequestInbox
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PendingApprovalsScreen(viewModel: PendingApprovalsViewModel, onBack: () -> Unit) {
    LifecycleResumeEffect(viewModel) {
        viewModel.show()
        onPauseOrDispose { viewModel.hide() }
    }
    val model = viewModel.model
    val page = model.page
    val review = (page as? ApprovalsPage.Inbox)?.detail
    BackHandler(enabled = review != null) { model.back() }
    Scaffold(topBar = {
        CenterAlignedTopAppBar(title = { Text(stringResource(R.string.settings_pending_approvals)) }, navigationIcon = {
            IconButton(onClick = { if (!model.back()) onBack() }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
            }
        }, actions = {
            if (page is ApprovalsPage.Inbox) IconButton(onClick = viewModel::refresh) {
                Icon(Icons.Filled.Refresh, stringResource(R.string.team_wait_refresh))
            }
        })
    }) { padding ->
        val pane = Modifier.padding(padding).tabletReadableColumn().fillMaxSize().padding(horizontal = 16.dp)
        when (page) {
            is ApprovalsPage.Host -> Text(stringResource(sidecarStateWords(page.state).lineId), pane)
            ApprovalsPage.Loading -> Column(pane) { CircularProgressIndicator() }
            ApprovalsPage.Unavailable -> Column(pane) {
                Text(stringResource(R.string.sidecar_state_unavailable))
                TextButton(onClick = viewModel::refresh) { Text(stringResource(R.string.retry)) }
            }
            is ApprovalsPage.Inbox -> if (review == null) {
                LazyColumn(pane, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { ComputeRequestInbox() }
                    if (model.changed) item { Text(stringResource(R.string.settings_approvals_changed)) }
                    item { Text(stringResource(R.string.settings_approvals_record_unavailable)) }
                    item { Text(stringResource(when (page.inventory.directory) {
                        DirectoryCoverage.Unavailable -> R.string.settings_approvals_directory_unavailable
                        DirectoryCoverage.NotApplicable -> R.string.settings_approvals_no_directory
                    })) }
                    item { Text(stringResource(R.string.settings_approvals_authority), style = MaterialTheme.typography.titleMedium) }
                    if (page.inventory.authority == null) {
                        item { Text(stringResource(R.string.sidecar_state_unavailable)) }
                    } else if (page.rows.isEmpty()) {
                        item { Text(stringResource(R.string.settings_approvals_empty)) }
                    }
                    items(page.rows) { row ->
                        Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRing()
                            .clickable(role = Role.Button) { model.open(row) }.padding(vertical = 8.dp)) {
                            ApprovalTitle(row)
                            row.device?.let { Text(stringResource(R.string.dev_sidecar_id, it)) }
                            if (row.refusal.isNotBlank()) Text(row.refusal)
                        }
                    }
                }
            } else key(review.item) {
                val row = review.item
                val unique = page.rows.matches(row)
                Column(pane.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ApprovalTitle(row)
                    Field(R.string.settings_approval_id, row.id)
                    row.device?.let { Text(stringResource(R.string.dev_sidecar_id, it)) }
                    Field(R.string.team_people_member_id, row.member)
                    Field(R.string.settings_approval_proposal, row.proposal)
                    if (row.position > 0uL) Field(R.string.settings_approval_position, row.position.toString())
                    if (row.kind == "request") {
                        Field(R.string.settings_approval_channel, row.channel)
                        if (row.uses > 0) Field(R.string.settings_approval_uses, row.uses.toString())
                    }
                    if (row.text.isNotBlank()) Text(row.text)
                    if (row.refusal.isNotBlank()) Text(row.refusal)
                    if (row.detailsUnavailable) Text(stringResource(R.string.settings_approvals_details_unavailable))
                    SafetyNumber(row.number)
                    row.calendar?.let { CalendarCards(it, review.selected, unique && row.canSelectEvents) { index ->
                        model.selectEvent(row, index)
                    } }
                    Text(stringResource(R.string.settings_approvals_read_only))
                }
            }
        }
    }
}

@Composable
private fun ApprovalTitle(row: PendingApproval) {
    val heading = when (row.kind) {
        "admission" -> stringResource(R.string.settings_approval_admission)
        "request" -> if (row.action.isNotBlank()) row.action else stringResource(R.string.bot_run_approval_title)
        else -> row.kind
    }
    Text(heading, style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun Field(@StringRes label: Int, value: String?) {
    if (!value.isNullOrBlank()) Column {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
        Text(value)
    }
}

@Composable
internal fun Choice(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRing()
        .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label)
    }
}


@Composable
private fun SafetyNumber(digits: String?) {
    if (digits == null) return
    Text(stringResource(R.string.team_wait_number), style = MaterialTheme.typography.labelMedium)
    Text(digits, style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), fontFamily = FontFamily.Monospace)
}
