package com.bringyour.network.ui.burner.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.burner.actions.CleanupEntryPoints
import com.bringyour.network.ui.burner.BurnerComingRow
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

@Composable
internal fun BurnerMailToolsScreen(
    viewModel: BurnerMailToolsViewModel,
    launch: BurnerMailToolsLaunch?,
    fromGroup: Boolean,
    onBack: () -> Unit,
    openCalendars: () -> Unit,
) {
    LifecycleResumeEffect(viewModel, launch) {
        viewModel.show(launch)
        onPauseOrDispose { viewModel.hide() }
    }
    val review = viewModel.review.collectAsStateWithLifecycle().value
    val check = review?.state?.collectAsStateWithLifecycle()?.value
    val status = when {
        launch?.current != true -> BurnerMailToolsStatus.Unavailable
        check == null -> BurnerMailToolsStatus.Checking
        check.status == BurnerMailToolsStatus.Available && review?.allows(check) != true -> BurnerMailToolsStatus.Unavailable
        else -> check.status
    }
    val unavailable = if (fromGroup) {
        R.string.burner_group_unavailable
    } else {
        R.string.burner_unavailable
    }
    BurnerMailToolsFrame(title = R.string.burner_mail_tools, onBack = onBack) {
        BurnerMailToolsAction(status = status, unavailable = unavailable) {
            if (review != null && check != null) viewModel.openCalendars(review, check, openCalendars)
        }
        if (status == BurnerMailToolsStatus.Available) {
            if (launch != null && check != null && review != null) {
                CleanupEntryPoints(launch.target.place, launch.target.memberId, spam = false) {
                    launch.current && review.allows(check)
                }
            }
            Column(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MainTintedBackgroundBase),
            ) {
                Text(
                    text = stringResource(R.string.team_custom_domain) + " · " + stringResource(R.string.included),
                    modifier = Modifier.padding(16.dp),
                )
                HorizontalDivider()
                Text(
                    stringResource(R.string.burner_cleanup_from_list),
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
                HorizontalDivider()
                BurnerComingRow(titleId = R.string.burner_spam_model)
                HorizontalDivider()
                BurnerComingRow(titleId = R.string.burner_mail_tools_auto_report)
                HorizontalDivider()
                BurnerComingRow(titleId = R.string.burner_mail_tools_events)
            }
        }
    }
}

@Composable
internal fun BurnerMailToolsUnavailableCalendars(onBack: () -> Unit) {
    BurnerMailToolsFrame(title = R.string.calendar_links_title, onBack = onBack) {
        Text(
            stringResource(id = R.string.calendar_links_failed),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun BurnerMailToolsAction(
    status: BurnerMailToolsStatus,
    @StringRes unavailable: Int,
    onClick: () -> Unit,
) {
    val available = status == BurnerMailToolsStatus.Available
    val denied = status == BurnerMailToolsStatus.Unavailable
    val hidden = Modifier.alpha(0f).clearAndSetSemantics {}
    Box(Modifier.fillMaxWidth()) {
        // The real localized message and button measure the same region in every state.
        Text(
            stringResource(id = unavailable),
            modifier = if (denied) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else hidden,
            style = MaterialTheme.typography.bodyLarge,
        )
        Box(Modifier.fillMaxWidth()) {
            Button(
                onClick = onClick,
                enabled = available,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .then(if (available) Modifier.focusRing(shape = ButtonDefaults.shape) else hidden),
            ) {
                Text(stringResource(id = R.string.calendar_links_title))
            }
            if (status == BurnerMailToolsStatus.Checking) {
                val loading = stringResource(id = R.string.burner_mail_tools_checking_access)
                Box(
                    Modifier.matchParentSize().clip(ButtonDefaults.shape).background(MainBorderBase).skeletonShimmer()
                        .semantics {
                            contentDescription = loading
                            liveRegion = LiveRegionMode.Polite
                            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                        },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BurnerMailToolsFrame(
    @StringRes title: Int,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(id = title), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).tabletReadableColumn().fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            content()
        }
    }
}
