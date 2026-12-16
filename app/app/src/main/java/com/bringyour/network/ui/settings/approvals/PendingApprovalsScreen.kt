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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.bringyour.network.sidecar.SidecarAnswer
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
    val review = model.review.takeIf { page is ApprovalsPage.Inbox }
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
                    item { ApprovalResult(model) }
                    if (page.rows.isEmpty()) item { Text(stringResource(R.string.settings_approvals_empty)) }
                    items(page.rows) { row ->
                        Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRing()
                            .clickable(enabled = !model.busy, role = Role.Button) { model.open(row) }.padding(vertical = 8.dp)) {
                            ApprovalTitle(row)
                            row.device?.let { Text(stringResource(R.string.dev_sidecar_id, it)) }
                            if (row.refusal.isNotBlank()) Text(row.refusal)
                        }
                    }
                }
            } else key(review.item) {
                val row = review.item
                val unique = page.rows.matches(row)
                val canAdmit = unique && row.canAdmit(page.member)
                Column(pane.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ApprovalTitle(row)
                    Field(R.string.settings_approval_id, row.id)
                    row.device?.let { Text(stringResource(R.string.dev_sidecar_id, it)) }
                    Field(R.string.team_people_member_id, row.member)
                    Field(R.string.settings_approval_proposal, row.proposal)
                    if (row.position > 0) Field(R.string.settings_approval_position, row.position.toString())
                    if (row.kind == "request") {
                        Field(R.string.settings_approval_channel, row.channel)
                        if (row.uses > 0) Field(R.string.settings_approval_uses, row.uses.toString())
                    }
                    if (row.text.isNotBlank()) Text(row.text)
                    if (row.refusal.isNotBlank()) Text(row.refusal)
                    SafetyNumber(row.number)
                    if (canAdmit) Choice(stringResource(R.string.team_wait_compare),
                        review.compared, !model.busy) { model.compare(row, it) }
                    row.calendar?.let { CalendarCards(it, review.selected, unique && row.canSelectEvents && !model.busy) { index ->
                        model.selectEvent(row, index)
                    } }
                    if (!canAdmit) Text(stringResource(if (row.kind == "request" && row.channel == "presence")
                        R.string.settings_approvals_presence else R.string.settings_approvals_read_only))
                    if (model.busy) CircularProgressIndicator()
                    if (canAdmit) {
                        Button(onClick = { model.ask(review) }, enabled = !model.busy && review.canAdmit(page.member)) {
                            Text(stringResource(R.string.bot_run_approve))
                        }
                    }
                }
                model.confirmation?.let { confirm ->
                    AlertDialog(onDismissRequest = model::dismiss,
                        title = { Text(stringResource(R.string.settings_approvals_confirm)) },
                        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ApprovalTitle(confirm.review.item)
                            Field(R.string.settings_approval_id, confirm.review.item.id)
                            SafetyNumber(confirm.review.item.number)
                        } },
                        confirmButton = { TextButton(onClick = { model.confirm(confirm) }) { Text(stringResource(R.string.bot_run_approve)) } },
                        dismissButton = { TextButton(onClick = model::dismiss) { Text(stringResource(R.string.cancel)) } })
                }
            }
        }
    }
}

@Composable
private fun ApprovalResult(model: PendingApprovalsModel) {
    if (model.changed) Text(stringResource(R.string.settings_approvals_changed))
    when (val answer = model.answer) {
        is SidecarAnswer.Done -> Text(stringResource(R.string.settings_approvals_recorded))
        is SidecarAnswer.Refused -> {
            Text(stringResource(R.string.bot_run_decide_failed))
            if (answer.code.isNotBlank()) Text(answer.code)
            if (answer.message.isNotBlank()) Text(answer.message)
        }
        is SidecarAnswer.ApprovalPending -> { Text(stringResource(R.string.waiting_for_approval)); Text(answer.approvalId) }
        is SidecarAnswer.CosignsPending -> { Text(stringResource(R.string.waiting_for_approval)); Text(answer.proposalId) }
        null -> Unit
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
