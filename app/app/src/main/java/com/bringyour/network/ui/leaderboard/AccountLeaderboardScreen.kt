package com.bringyour.network.ui.leaderboard

import androidx.compose.foundation.layout.BoxWithConstraints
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
import com.bringyour.network.ui.components.paneListDetail
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

/**
 * Account › Leaderboard (A2): the Leaderboard tab's screen, pushed from
 * Account in the five-tab shell, with Account as its back button and the
 * title in its top bar alone. Its Protocol, Points and Data tabs stay.
 *
 * From medium width it opens beside Account's list (Q-UI-17), in a pane
 * narrower than the window, so the board's own list-detail layout goes by
 * the pane's width (paneListDetail): a medium window's pane keeps the phone
 * layout, with "Your network" above the ranking, where the window's rule
 * would have split the pane again into a ranking too narrow to read.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountLeaderboardScreen(
    onBack: () -> Unit,
    onOpenEarnings: () -> Unit,
    protocolTabRequested: Boolean,
    onProtocolTabShown: () -> Unit,
) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(stringResource(id = R.string.leaderboard), style = TopBarTitleTextStyle)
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
        // the board's own scaffold below the bar: the insets the bar took are
        // not padded again
        BoxWithConstraints(
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            LeaderboardScreen(
                onOpenEarnings = onOpenEarnings,
                protocolTabRequested = protocolTabRequested,
                onProtocolTabShown = onProtocolTabShown,
                listDetail = paneListDetail(maxWidth.value),
                showTitle = false,
            )
        }
    }
}
