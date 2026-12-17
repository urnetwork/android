package com.bringyour.network.ui.feedback

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.BundleStore
import com.bringyour.network.ui.shared.viewmodels.OverlayViewModel
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

/**
 * Account › Settings › Rate URnetwork: today's feedback survey, unchanged,
 * under a top bar with its back button. In the five-tab shell the Support tab
 * is the conversation with support, and the survey moves here (Q-UI-16;
 * COMPUTE §28.3 keeps it as it is).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RateUrnetworkScreen(
    onBack: () -> Unit,
    overlayViewModel: OverlayViewModel,
    bundleStore: BundleStore?,
) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(stringResource(id = R.string.settings_rate_urnetwork), style = TopBarTitleTextStyle)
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
        },
    ) { innerPadding ->
        // the survey's own scaffold below the bar: the insets the bar took
        // are not padded again
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            FeedbackScreen(
                overlayViewModel = overlayViewModel,
                bundleStore = bundleStore,
            )
        }
    }
}
