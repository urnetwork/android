package com.bringyour.network.ui.account.cloud

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme

/** Each cloud card's test tag. */
internal const val CLOUD_ROW_TAG = "cloud-row"

/**
 * CL1, Choose a cloud (DESIGN-UI CL1): the clouds this device's app can set
 * up an indexer or an enclave in, each with what it makes for [entry] and
 * the lines every signing-in or pricing step keeps, read from the sdk's
 * CloudSetup().Clouds. The separate CL5 control can compare regional
 * prices and times on request. No setup, sign-in or creation starts here.
 */
@Composable
internal fun CloudSetupScreen(viewModel: CloudSetupViewModel, entry: CloudEntry, onBack: () -> Unit) {
    val host by viewModel.hostState.collectAsState()
    LifecycleResumeEffect(viewModel, entry) {
        viewModel.setVisible(entry)
        onPauseOrDispose { viewModel.setVisible(null) }
    }
    CloudSetupFrame(ui = viewModel.ui, host = host, onRetry = viewModel::retry, onBack = onBack, compare = viewModel::compare)
}

/** The page for one state, apart from the view model, so a fixture draws it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CloudSetupFrame(
    ui: CloudSetupUi,
    host: SidecarHostState,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    compare: CompareCloudRegions? = null,
) {
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.cloud_setup_title), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (ui) {
                // no visit: the host's own words while its calls cannot run, else this member may not read here now
                CloudSetupUi.Coming -> item {
                    if (!sidecarSurfaceRuns(host)) {
                        CloudCard { Text(stringResource(sidecarStateWords(host).lineId), style = MaterialTheme.typography.titleMedium) }
                    } else {
                        CloudRetryCard(stringResource(R.string.cloud_setup_not_here), onRetry)
                    }
                }
                CloudSetupUi.Loading -> item { CloudLoadingCard() }
                CloudSetupUi.Unavailable -> item { CloudRetryCard(stringResource(R.string.cloud_setup_unavailable), onRetry) }
                // the sdk's own words for a refusal, as it wrote them
                is CloudSetupUi.Refused -> item {
                    CloudRetryCard(ui.answer.message.ifEmpty { stringResource(R.string.cloud_setup_unavailable) }, onRetry)
                }
                CloudSetupUi.Empty -> item {
                    CloudCard {
                        Text(
                            stringResource(R.string.cloud_setup_empty),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (compare != null) Text(stringResource(R.string.cloud_region_unavailable))
                    }
                }
                is CloudSetupUi.Choices -> {
                    items(ui.rows, key = { it.provider.name }) { row ->
                        CloudRowCard(row)
                        if (compare != null) CloudRegionPanel(row, compare)
                    }
                    item(key = "next-coming") {
                        Text(
                            stringResource(R.string.cloud_setup_next_coming),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                        )
                    }
                }
            }
        }
    }
}

@StringRes
private fun CloudKind.lineId(): Int = when (this) {
    CloudKind.INDEXER -> R.string.cloud_kind_indexer
    CloudKind.INDEXER_ENCLAVE -> R.string.cloud_kind_indexer_enclave
    CloudKind.AGENTS_ENCLAVE -> R.string.cloud_kind_agents_enclave
}

/** One cloud: its name, what it makes for this entry, where AWS's enclaves run, and who bills and who signs in. */
@Composable
private fun CloudRowCard(row: CloudRow) {
    val google = row.provider == CloudProvider.GOOGLE
    Surface(
        modifier = Modifier.fillMaxWidth().testTag(CLOUD_ROW_TAG),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(if (google) R.string.cloud_google else R.string.cloud_aws),
                style = MaterialTheme.typography.titleMedium,
            )
            for (offer in row.kinds) {
                Text(stringResource(offer.kind.lineId()), style = MaterialTheme.typography.bodyLarge)
            }
            if (!google && row.kinds.any { it.kind != CloudKind.INDEXER }) {
                Text(stringResource(R.string.cloud_aws_enclave_regions), style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                stringResource(if (google) R.string.cloud_google_bills else R.string.cloud_aws_bills),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            Text(
                stringResource(if (google) R.string.cloud_google_sign_in_stays else R.string.cloud_aws_sign_in_console),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun CloudCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
private fun CloudRetryCard(line: String, onRetry: () -> Unit) {
    CloudCard {
        Text(
            line,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().focusRing(shape = CircleShape)) {
            Text(stringResource(R.string.try_again))
        }
    }
}

// sized like a card of one cloud: its name, two kinds and its two lines
@Composable
private fun CloudLoadingCard() {
    val label = stringResource(R.string.cloud_setup_title)
    Column(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SkeletonLine(height = 148.dp, cornerRadius = 12.dp)
        SkeletonLine(height = 148.dp, cornerRadius = 12.dp)
    }
}

/**
 * The entry to CL1 from where a machine can live in the person's own cloud
 * (B10's indexer setup; D-UI-10): "In your own cloud", what it makes and who
 * bills it.
 */
@Composable
internal fun CloudSetupEntry(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .focusRing(shape = MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onOpen),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.cloud_setup_entry), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.cloud_setup_entry_line),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextFaint)
        }
    }
}

@Preview
@Composable
private fun CloudSetupChoicesPreview() {
    val regions = listOf("us-east-2", "eu-west-1")
    val shapes = listOf("cpu-2", "cpu-4", "cpu-8")
    URNetworkTheme {
        CloudSetupFrame(
            ui = CloudSetupUi.Choices(
                listOf(
                    CloudRow(
                        CloudProvider.GOOGLE,
                        listOf(CloudKindOffer(CloudKind.INDEXER, listOf("us-central1")), CloudKindOffer(CloudKind.INDEXER_ENCLAVE, listOf("us-central1"))),
                        shapes,
                    ),
                    CloudRow(
                        CloudProvider.AWS,
                        listOf(CloudKindOffer(CloudKind.INDEXER, regions), CloudKindOffer(CloudKind.INDEXER_ENCLAVE, regions)),
                        shapes,
                    ),
                ),
            ),
            host = SidecarHostState.Online,
            onRetry = {},
            onBack = {},
        )
    }
}

@Preview
@Composable
private fun CloudSetupEmptyPreview() {
    URNetworkTheme {
        CloudSetupFrame(ui = CloudSetupUi.Empty, host = SidecarHostState.Online, onRetry = {}, onBack = {})
    }
}

@Preview
@Composable
private fun CloudSetupEntryPreview() {
    URNetworkTheme { CloudSetupEntry(onOpen = {}) }
}
