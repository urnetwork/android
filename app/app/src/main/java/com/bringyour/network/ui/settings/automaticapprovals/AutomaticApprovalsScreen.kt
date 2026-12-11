package com.bringyour.network.ui.settings.automaticapprovals

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosure

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutomaticApprovalsScreen(
    viewModel: AutomaticApprovalsViewModel,
    onBack: () -> Unit,
    openDisclosures: () -> Unit,
) {
    val tag = LocalConfiguration.current.locales[0].toLanguageTag()
    val context = LocalContext.current
    LifecycleResumeEffect(viewModel, tag) {
        viewModel.show(tag) { context.resources.configuration.locales[0].toLanguageTag() }
        onPauseOrDispose { viewModel.hide() }
    }
    val editor = viewModel.editor
    val owned by editor.page.collectAsStateWithLifecycle()
    val page = editor.presented(owned)
    val host by viewModel.hostStatus.collectAsStateWithLifecycle()
    val reviewing = host == null && page is AutomaticApprovalPage.Review
    BackHandler(enabled = reviewing) { viewModel.refresh() }
    Scaffold(topBar = {
        CenterAlignedTopAppBar(
            title = { Text(stringResource(R.string.settings_auto_approval_title)) },
            navigationIcon = {
                IconButton(onClick = { if (reviewing) viewModel.refresh() else onBack() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                }
            },
            actions = {
                if (host == null && page is AutomaticApprovalPage.Overview) IconButton(onClick = viewModel::refresh) {
                    Icon(Icons.Filled.Refresh, stringResource(R.string.dev_refresh))
                }
            },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).tabletReadableColumn().fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val blocked = host
            if (blocked != null) {
                Text(stringResource(sidecarStateWords(blocked).lineId))
            } else when (val current = page) {
                AutomaticApprovalPage.Loading, AutomaticApprovalPage.Saving -> CircularProgressIndicator()
                is AutomaticApprovalPage.Unavailable -> {
                    ChangeNotice(current.notice)
                    Text(stringResource(R.string.sidecar_state_unavailable))
                    TextButton(onClick = viewModel::refresh) { Text(stringResource(R.string.retry)) }
                }
                is AutomaticApprovalPage.Overview -> {
                    ChangeNotice(current.notice)
                    ModeLabel(current.mode, R.string.settings_auto_approval_preference)
                    current.policy?.let { Acknowledgment(it.acknowledged, it.disclosureVersion) }
                    val target = if (current.mode == AutomaticApprovalMode.Auto) AutomaticApprovalMode.Ask else AutomaticApprovalMode.Auto
                    Text(stringResource(R.string.settings_auto_approval_new), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { editor.prepare(current, target) },
                        enabled = target == AutomaticApprovalMode.Ask || current.policy != null) {
                        Text(modeName(target))
                    }
                    TextButton(onClick = openDisclosures) { Text(stringResource(R.string.settings_auto_approval_review)) }
                }
                is AutomaticApprovalPage.Review -> {
                    val review = current.proposal.view
                    ModeLabel(review.prior, R.string.settings_auto_approval_preference)
                    ModeLabel(review.target, R.string.settings_auto_approval_new)
                    review.disclosure?.let { notice ->
                        SignedApprovalDisclosure(notice)
                        if (!review.canSave) TextButton(onClick = openDisclosures) {
                            Text(stringResource(R.string.settings_auto_approval_review))
                        }
                    }
                    Button(onClick = { editor.confirm(current) }, enabled = review.canSave) {
                        Text(stringResource(R.string.save))
                    }
                    TextButton(onClick = viewModel::refresh) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }
}

@Composable
private fun modeName(mode: AutomaticApprovalMode) =
    stringResource(if (mode == AutomaticApprovalMode.Ask) R.string.settings_auto_approval_ask else R.string.auto)

@Composable
private fun ModeLabel(mode: AutomaticApprovalMode, title: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Text(modeName(mode))
}

@Composable
private fun Acknowledgment(acknowledged: Boolean, version: Long) {
    Text(stringResource(
        if (acknowledged) R.string.settings_auto_approval_acknowledged else R.string.settings_auto_approval_unacknowledged,
        version.toString(),
    ))
}

@Composable
private fun ChangeNotice(notice: ApprovalEditNotice?) {
    when (notice) {
        ApprovalEditNotice.CheckResult -> Text(stringResource(R.string.settings_auto_approval_check_result))
        ApprovalEditNotice.ReviewChanged -> Text(stringResource(R.string.settings_auto_approval_review_changed))
        null -> Unit
    }
}

@Composable
private fun SignedApprovalDisclosure(notice: PersonalDisclosure) {
    Text(stringResource(R.string.support_notice_version, notice.id, notice.version.toString()),
        style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Text(stringResource(R.string.settings_auto_approval_revision, notice.locale, notice.revision.toString()))
    if (notice.signedLabel.isNotBlank()) Text(notice.signedLabel)
    Text(notice.asksText)
    Text(notice.summary)
    if (notice.exposed.isNotEmpty()) Text(stringResource(R.string.bot_run_exposed), style = MaterialTheme.typography.titleMedium)
    notice.exposed.forEach { Text(it) }
    if (notice.privateLines.isNotEmpty()) Text(stringResource(R.string.bot_run_private), style = MaterialTheme.typography.titleMedium)
    notice.privateLines.forEach { Text(it) }
    Acknowledgment(notice.covered, notice.version)
}
