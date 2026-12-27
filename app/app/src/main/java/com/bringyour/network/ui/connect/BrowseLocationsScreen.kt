package com.bringyour.network.ui.connect

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.shared.models.ConnectStatus
import com.bringyour.network.ui.stats.NetworkPeersViewModel
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.PageBackground
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseLocationsScreen(
    locationsListViewModel: LocationsListViewModel,
    connectViewModel: ConnectViewModel,
    navController: NavController,
    connectActionsSheetState: ConnectDrawerState,
    // the list's scroll position, shared with the location dialog of the pane
    // arrangements so a fold keeps it
    listPosition: LocationListPosition,
    networkPeersViewModel: NetworkPeersViewModel = hiltViewModel(),
) {
    val fetchLocationsState by remember { locationsListViewModel.filterLocationsState }.collectAsState()
    val feedNotice by remember { locationsListViewModel.feedNotice }.collectAsState()
    val displayConnectStatus by connectViewModel.displayConnectStatus.collectAsState()
    val lazyListState = rememberLocationListState(listPosition)
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.browse_locations),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
                actions = {},
            )
        },
        containerColor = PageBackground
    ) { innerPadding ->
        Box(modifier = Modifier
            .padding(innerPadding)
            .fillMaxSize()
        ) {
            BrowseLocations(
                connectCountries = locationsListViewModel.connectCountries,
                cities = locationsListViewModel.cities,
                regions = locationsListViewModel.regions,
                devices = locationsListViewModel.devices,
                bestSearchMatches = locationsListViewModel.bestSearchMatches,
                selectedLocation = connectViewModel.selectedLocation,
                keyboardController = keyboardController,
                currentSearchQuery = locationsListViewModel.currentSearchQuery,
                setSearchQueryTextFieldValue = locationsListViewModel.setSearchQueryTextFieldValue,
                searchQueryTextFieldValue = locationsListViewModel.searchQueryTextFieldValue,
                fetchLocationsState = fetchLocationsState,
                feedNotice = feedNotice,
                connect = {
                    connectViewModel.connect(it)

                    scope.launch {
                        connectActionsSheetState.partialExpand()
                    }

                    navController.popBackStack()
                          },
                getLocationColor = locationsListViewModel.getLocationColor,
                filterLocations = locationsListViewModel.filterLocations,
                lazyListState = lazyListState,
                refreshLocations = locationsListViewModel.refreshLocations,
                networkPeers = networkPeersViewModel.connectedProvidePeers,
                onPeerListOff = if (networkPeersViewModel.listOff) {
                    { navController.navigate(Route.ManageDevices) }
                } else {
                    null
                },
                onConnectPeer = { peer ->
                    networkPeersViewModel.connectLocationForPeer(peer)?.let { location ->
                        connectViewModel.connect(location)
                        scope.launch {
                            connectActionsSheetState.partialExpand()
                        }
                        navController.popBackStack()
                    }
                },
                connectRequested = displayConnectStatus != ConnectStatus.DISCONNECTED,
                // back to the connect screen, as after a connect
                disconnect = {
                    connectViewModel.disconnect()
                    navController.popBackStack()
                },
                favorites = locationsListViewModel.favoriteLocations,
                isFavorite = locationsListViewModel.isFavorite,
                toggleFavorite = locationsListViewModel.toggleFavorite,
            )
        }
    }
}