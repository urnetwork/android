package com.bringyour.network.ui.account.team

import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R

internal fun LazyListScope.teamWaitingItems(
    ui: TeamAdmissionsUi,
    compare: (TeamAdmission, Boolean) -> Unit,
    decide: (TeamAdmission?, AdmissionDecision) -> Unit,
    reload: () -> Unit,
) {
    val rows = ui.rows
    if (rows == null || ui.failed || rows.isEmpty()) {
        item {
            val message = when {
                ui.failed -> R.string.sidecar_state_unavailable
                rows == null -> R.string.loading
                else -> R.string.team_wait_empty
            }
            Text(stringResource(message), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
    if (rows != null) {
        items(rows, key = { it.id }) { row ->
            TeamAdmissionRow(row, ui, compare, decide)
            HorizontalDivider()
        }
        if (rows.count { it.canApprove } > 1) {
            item {
                Button(onClick = { decide(null, AdmissionDecision.Approve) }, enabled = ui.canApproveAll) {
                    Text(stringResource(R.string.team_wait_all))
                }
            }
        }
    }
    if (rows != null || ui.failed) {
        item {
            OutlinedButton(onClick = reload, enabled = !ui.busy) {
                Text(stringResource(if (ui.failed) R.string.retry else R.string.team_wait_refresh))
            }
        }
    }
}

@Composable
private fun TeamAdmissionRow(
    row: TeamAdmission,
    ui: TeamAdmissionsUi,
    compare: (TeamAdmission, Boolean) -> Unit,
    decide: (TeamAdmission?, AdmissionDecision) -> Unit,
) {
    val bidi = BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl)
    Column(
        modifier = Modifier.fillMaxWidth().semantics { isSensitiveData = true }.padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.device), style = MaterialTheme.typography.labelMedium)
        Text(bidi.unicodeWrap(row.deviceId, TextDirectionHeuristics.LTR))
        Text(stringResource(R.string.team_people_member_id), style = MaterialTheme.typography.labelMedium)
        Text(bidi.unicodeWrap(row.memberId, TextDirectionHeuristics.LTR))
        if (row.joinsAs.isNotEmpty()) {
            val role = when (TeamInviteRole.of(row.joinsAs)) {
                TeamInviteRole.Member -> R.string.team_people_role_member
                TeamInviteRole.BillingAdmin -> R.string.team_people_role_billing_admin
                TeamInviteRole.Auditor -> R.string.team_people_role_auditor
                null -> R.string.team_people_role_unavailable
            }
            Text(stringResource(R.string.team_wait_joins_as, stringResource(role)))
        }
        Text(stringResource(R.string.team_wait_number), style = MaterialTheme.typography.labelMedium)
        if (row.safetyNumber == null) {
            Text(stringResource(R.string.sidecar_state_unavailable))
        } else {
            Text(
                row.safetyNumber,
                style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                fontFamily = FontFamily.Monospace,
            )
            if (row.canApprove) {
                val checked = row.id in ui.compared
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                        value = checked, enabled = !ui.busy, role = Role.Checkbox, onValueChange = { compare(row, it) },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked = checked, onCheckedChange = null, enabled = !ui.busy)
                    Text(stringResource(R.string.team_wait_compare))
                }
            }
        }
        if (row.canApprove) {
            Button(onClick = { decide(row, AdmissionDecision.Approve) }, enabled = ui.canApprove(row)) {
                Text(stringResource(R.string.bot_run_approve))
            }
        }
        OutlinedButton(onClick = { decide(row, AdmissionDecision.Refuse) }, enabled = row.canRefuse && !ui.busy) {
            Text(stringResource(R.string.team_wait_refuse))
        }
        if (!row.canRefuse) Text(stringResource(R.string.coming_soon), style = MaterialTheme.typography.bodySmall)
    }
}
