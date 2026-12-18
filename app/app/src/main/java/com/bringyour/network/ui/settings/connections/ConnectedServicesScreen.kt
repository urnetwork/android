package com.bringyour.network.ui.settings.connections

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.burner.BurnerComingRow
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

@Composable
internal fun ConnectedServicesScreen(
    onBack: () -> Unit,
    viewModel: ConnectionServicesViewModel = hiltViewModel(),
) {
    ConnectedServicesScreen(onBack = onBack, route = viewModel.route)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectedServicesScreen(
    onBack: () -> Unit,
    route: ConnectionServicesRouteModel<*>,
) {
    var chooserOpen by rememberSaveable { mutableStateOf(false) }
    val catalogueScroll = rememberLazyListState()
    val overviewScroll = rememberScrollState()
    val connectFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val requestedTag = LocalConfiguration.current.locales[0].toLanguageTag()
    val currentRequestedTag by rememberUpdatedState(requestedTag)
    val chooserRequest = route.chooserRequests.collectAsState().value
    var paneBounds by remember { mutableStateOf(Rect.Zero) }
    var returnConnectFocus by remember { mutableStateOf(false) }
    var returnDisclosureFocus by remember { mutableStateOf<String?>(null) }
    val closeChooser = {
        route.hideChooser()
        chooserOpen = false
        returnDisclosureFocus = null
        returnConnectFocus = true
    }
    val dismissOrClose: () -> Unit = {
        val serviceId = route.screen.dismissDisclosure()
        if (serviceId == null) closeChooser() else returnDisclosureFocus = serviceId
    }

    BackHandler(enabled = chooserOpen, onBack = dismissOrClose)
    if (chooserOpen) {
        LifecycleResumeEffect(route, requestedTag) {
            route.showChooser(requestedTag)
            onPauseOrDispose { route.hideChooser() }
        }
    }
    val visibleState = route.chooserState(chooserRequest, requestedTag)
    val title = stringResource(if (chooserOpen) R.string.connect else R.string.settings_connected_services)
    Scaffold(
        modifier = Modifier.onGloballyPositioned { paneBounds = it.boundsInWindow() },
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title, style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(
                        onClick = if (chooserOpen) dismissOrClose else onBack,
                        modifier = Modifier.focusRequester(backFocus).focusRing(shape = CircleShape),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                    if (chooserOpen) {
                        LaunchedEffect(Unit) {
                            if (inputMode.inputMode == InputMode.Keyboard) backFocus.requestFocus()
                        }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        if (chooserOpen) {
            ConnectionServicesContent(
                state = visibleState,
                paneTitle = title,
                catalogueScroll = catalogueScroll,
                onRetry = route.retryAction(chooserRequest) { currentRequestedTag },
                onOpenDisclosure = { row ->
                    if (route.isCurrentChooser(chooserRequest, currentRequestedTag)) route.screen.openDisclosure(row)
                },
                revalidatingServiceId = route.screen.revalidatingServiceId,
                returnFocusTo = returnDisclosureFocus,
                onSummaryFocusReturned = { returnDisclosureFocus = null },
                modifier = Modifier.padding(padding),
            )
            val focusId = returnDisclosureFocus
            LaunchedEffect(focusId, visibleState) {
                if (focusId == null || visibleState == ConnectionServicesState.Loading) return@LaunchedEffect
                val rowIndex = (visibleState as? ConnectionServicesState.Loaded)
                    ?.rows?.indexOfFirst { it.id == focusId } ?: -1
                if (rowIndex < 0) {
                    withFrameNanos { }
                    backFocus.requestFocus()
                    returnDisclosureFocus = null
                } else if (catalogueScroll.layoutInfo.visibleItemsInfo.none { it.key == focusId }) {
                    catalogueScroll.scrollToItem(rowIndex)
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(padding)
                    .tabletReadableColumn()
                    .fillMaxSize()
                    .verticalScroll(overviewScroll)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                BurnerComingRow(titleId = R.string.account)
                Button(
                    onClick = { chooserOpen = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .focusRequester(connectFocus)
                        .focusRing(shape = CircleShape),
                ) {
                    Text(stringResource(R.string.connect))
                }
                if (returnConnectFocus) {
                    LaunchedEffect(Unit) {
                        connectFocus.requestFocus()
                        returnConnectFocus = false
                    }
                }
            }
        }
    }
    val preview = route.screen.preview
    if (chooserOpen && route.isCurrentChooser(chooserRequest, requestedTag) && preview != null) {
        ConnectionServiceDisclosureSheet(
            row = preview,
            paneBounds = paneBounds,
            onDismiss = {
                if (route.isCurrentChooser(chooserRequest, currentRequestedTag)) {
                    route.screen.dismissDisclosure()?.let { returnDisclosureFocus = it }
                }
            },
        )
    }
}
