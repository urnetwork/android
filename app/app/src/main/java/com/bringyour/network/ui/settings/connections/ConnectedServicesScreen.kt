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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.burner.BurnerComingRow
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectedServicesScreen(
    onBack: () -> Unit,
    viewModel: ConnectionServicesViewModel = hiltViewModel(),
) {
    val route = viewModel.route
    var chooserOpen by rememberSaveable { mutableStateOf(false) }
    val catalogueScroll = rememberLazyListState()
    val overviewScroll = rememberScrollState()
    val connectFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    var returnConnectFocus by remember { mutableStateOf(false) }
    val closeChooser = {
        route.hideChooser()
        chooserOpen = false
        returnConnectFocus = true
    }

    BackHandler(enabled = chooserOpen, onBack = closeChooser)
    if (chooserOpen) {
        LifecycleResumeEffect(route) {
            route.showChooser()
            onPauseOrDispose { route.hideChooser() }
        }
    }
    val title = stringResource(if (chooserOpen) R.string.connect else R.string.settings_connected_services)
    Scaffold(
        containerColor = Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title, style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(
                        onClick = if (chooserOpen) closeChooser else onBack,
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
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Black),
            )
        },
    ) { padding ->
        if (chooserOpen) {
            ConnectionServicesContent(
                state = route.screen.state,
                paneTitle = title,
                catalogueScroll = catalogueScroll,
                onRetry = route.screen::retry,
                modifier = Modifier.padding(padding),
            )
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
}
