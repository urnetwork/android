package com.bringyour.network.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import com.bringyour.network.ui.theme.PageBackground

/** The host's state, for an area's screen ([SidecarAreaScreen]). */
@HiltViewModel
class SidecarAreaViewModel @Inject constructor(
    host: SidecarHost,
) : ViewModel() {
    val hostState: StateFlow<SidecarHostState> = host.state
}

/**
 * An area's screen as the host's state decides it ([areaUiFor]): a tab root
 * with [onBack] null, or a screen pushed from Account with its back button.
 */
@Composable
fun SidecarAreaScreen(
    area: SidecarArea,
    onBack: (() -> Unit)? = null,
    viewModel: SidecarAreaViewModel = hiltViewModel(),
) {
    val hostState by viewModel.hostState.collectAsState()
    when (val ui = areaUiFor(area, hostState)) {
        is AreaUi.Coming -> ComingScreen(area = ui.area, onBack = onBack)
    }
}

/**
 * An area the sdk does not serve the app yet: its name, that it is coming,
 * and one line on what it will do. Nothing on it looks like data or like a
 * control that should work, so a person never mistakes it for a broken
 * screen or an empty account.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComingScreen(
    area: SidecarArea,
    // a screen pushed from Account goes back; a tab root has nowhere to go
    onBack: (() -> Unit)? = null,
) {
    Scaffold(
        topBar = {
            if (onBack != null) {
                CenterAlignedTopAppBar(
                    title = {
                        Text(stringResource(id = area.nameId), style = TopBarTitleTextStyle)
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = stringResource(id = R.string.back),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .background(PageBackground)
                .tabletReadableColumn()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            // a tab root's title, where a pushed screen has its top bar's
            if (onBack == null) {
                Text(stringResource(id = area.nameId), style = MaterialTheme.typography.headlineSmall)
                Spacer(modifier = Modifier.height(16.dp))
            }
            Text(
                stringResource(id = R.string.coming_soon),
                style = MaterialTheme.typography.labelLarge,
                color = Pink,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(id = area.lineId),
                style = MaterialTheme.typography.bodyLarge,
                color = TextMuted,
            )
        }
    }
}

@Preview
@Composable
private fun ComingTabRootPreview() {
    URNetworkTheme {
        ComingScreen(area = SidecarArea.BOT)
    }
}

@Preview
@Composable
private fun ComingAccountScreenPreview() {
    URNetworkTheme {
        ComingScreen(area = SidecarArea.TEAM, onBack = {})
    }
}
