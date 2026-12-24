package com.bringyour.network.ui.connect

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.TAG
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.ConnectLocationList
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.LocalState
import com.bringyour.sdk.LocationsViewController
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.themedDataColor

@HiltViewModel
class LocationsListViewModel @Inject constructor(
    private val deviceManager: DeviceManager
): ViewModel(), DefaultLifecycleObserver {

    private var locationsVc: LocationsViewController? = null
    private var filteredLocationsSub: com.bringyour.sdk.Sub? = null
    // the presented controller's readings, off the main thread
    private var locationsReadings: ConflatedSnapshot<*>? = null
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val controllerOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, LocationsViewController>(
            open = { openLocationsViewController(it) },
            close = { device, vc -> closeLocationsViewController(device, vc) },
        )

    private val _filterLocationsState = MutableStateFlow(FilterLocationsState.Loading)
    val filterLocationsState: StateFlow<FilterLocationsState> = _filterLocationsState.asStateFlow()

    // What the list says over its rows, as the sdk decides it
    // (LocationsSnapshot.feedNotice): loading, failed, no results or none.
    // The rows below are the snapshot's too: the ones that show.
    private val _feedNotice = MutableStateFlow(Sdk.LocationsFeedNoticeLoading)
    val feedNotice: StateFlow<String> = _feedNotice.asStateFlow()

    val connectCountries = mutableStateListOf<ConnectLocation>()

    var searchQueryTextFieldValue by mutableStateOf(TextFieldValue(""))
        private set

    var currentSearchQuery by mutableStateOf("")
        private set

    val setSearchQueryTextFieldValue: (TextFieldValue) -> Unit = {
        searchQueryTextFieldValue = it
    }

    val devices = mutableStateListOf<ConnectLocation>()

    val regions = mutableStateListOf<ConnectLocation>()

    val cities = mutableStateListOf<ConnectLocation>()

    // when searching, items with matchDistance of 0
    val bestSearchMatches = mutableStateListOf<ConnectLocation>()

    // the provider count of each location in the lists, by its id
    // (locationKey), for the selected location's (selectedProviderCount)
    var providerCounts by mutableStateOf<Map<String, Int>>(mapOf())
        private set

    /**
     * The user's favorites (LocalState.getFavoriteLocations): places,
     * collections and exits, the newest first, the location list's first
     * section and the connect screen's star. Read for each device, and again
     * after each change; reads and changes run off the main thread, one at a
     * time, in order.
     */
    var favoriteLocations by mutableStateOf<List<ConnectLocation>>(listOf())
        private set
    // their ids (locationKey)
    private var favoriteKeys by mutableStateOf<Set<String>>(setOf())
    // the device the favorites are of
    private var favoritesDevice: DeviceLocal? = null
    private val favoritesLock = Mutex()

    /** Whether the location is one of the favorites. */
    val isFavorite: (ConnectLocation) -> Boolean = { location ->
        isFavoriteKey(locationKey(location))
    }

    /** Whether the location with this id (locationKey) is one of the favorites. */
    fun isFavoriteKey(key: String): Boolean = key in favoriteKeys

    /**
     * Adds the location to the favorites, at the front, or removes it when it
     * is one. A location that cannot be one (best available) is left alone.
     */
    val toggleFavorite: (ConnectLocation) -> Unit = { location ->
        val device = favoritesDevice
        if (device != null && Sdk.canFavoriteLocation(location)) {
            val remove = isFavorite(location)
            updateFavorites(device) { localState ->
                if (remove) {
                    localState.removeFavoriteLocation(location)
                } else {
                    localState.addFavoriteLocation(location)
                }
            }
        }
    }

    // makes the change in the device's local state, then publishes the
    // favorites it holds, unless another device came meanwhile. A change the
    // sdk refuses (past its most) is logged, and the list stays as it is
    private fun updateFavorites(device: DeviceLocal, change: (LocalState) -> Unit = {}) {
        val localState = device.networkSpace?.asyncLocalState?.localState ?: return
        viewModelScope.launch {
            val (favorites, keys) = favoritesLock.withLock {
                withContext(Dispatchers.IO) {
                    runCatching { change(localState) }
                        .onFailure { Log.i(TAG, "[favorites]could not change the favorites: ${it.message}") }
                    val list = localState.favoriteLocations
                    val loaded = if (list == null) listOf<ConnectLocation>() else (0 until list.len()).mapNotNull { list.get(it) }
                    loaded to loaded.map { locationKey(it) }.toSet()
                }
            }
            if (favoritesDevice === device) {
                favoriteLocations = favorites
                favoriteKeys = keys
            }
        }
    }

    val refreshLocations: () -> Unit = {
        locationsVc?.filterLocations(currentSearchQuery)
    }

    // while the home screen shows, fetch the locations again so the selected
    // location's provider count follows the network
    private val refreshTicker = LocationsRefreshTicker(
        scope = viewModelScope,
        intervalMillis = LOCATIONS_REFRESH_INTERVAL_MILLIS,
        isFetching = { _filterLocationsState.value == FilterLocationsState.Loading },
        refresh = { refreshLocations() },
    )

    val setHomeVisible: (Boolean) -> Unit = { visible ->
        refreshTicker.setVisible(visible)
    }

    // the sdk asks only when the query moved or the last answer failed
    // (LocationsViewController.setQuery)
    val filterLocations:(String) -> Unit = { search ->
        currentSearchQuery = search
        locationsVc?.setQuery(search)
    }

    /**
     * A location's color as the sdk gives it (the locations view controller's
     * GetColorHex), for a surface of its own: the provider globe's land.
     */
    val getLocationDataColor: (String) -> Color = { color ->
        val hex = locationsVc?.getColorHex(color)
        if (hex != null) {
            try {
                Color(android.graphics.Color.parseColor("#$hex"))
            } catch (_: IllegalArgumentException) {
                TextPrimary
            }
        } else {
            TextPrimary
        }
    }

    /**
     * A location's color as the theme draws it on its page, sheets and cards:
     * darkened in the light theme until it reads there (themedDataColor).
     */
    val getLocationColor: (String) -> Color = { color ->
        themedDataColor(getLocationDataColor(color))
    }

    /** One reading of the controller's snapshot: the rows that show, and the notice over them. */
    private class LocationsReading(
        val bestSearchMatches: List<ConnectLocation>,
        val connectCountries: List<ConnectLocation>,
        val devices: List<ConnectLocation>,
        val cities: List<ConnectLocation>,
        val regions: List<ConnectLocation>,
        val providerCounts: Map<String, Int>,
        val feedNotice: String,
        val state: FilterLocationsState?,
    )

    private fun readConnectLocations(list: ConnectLocationList?): List<ConnectLocation> =
        if (list == null) listOf() else (0 until list.len()).mapNotNull { list.get(it) }

    /**
     * The controller's snapshot as it is now, the latest request's. Off the
     * main thread: hundreds of locations, a call over JNI for each and a few
     * more for its id and count (factury crash/android A12).
     */
    private fun readLocations(vc: LocationsViewController): LocationsReading? {
        val snapshot = vc.snapshot ?: return null
        val locations = if (snapshot.showLocations) snapshot.locations else null
        val bestSearchMatches = readConnectLocations(locations?.bestMatches)
        val connectCountries = readConnectLocations(locations?.countries)
        val devices = readConnectLocations(locations?.devices)
        val cities = readConnectLocations(locations?.cities)
        val regions = readConnectLocations(locations?.regions)
        val providerCounts = mutableMapOf<String, Int>()
        for (list in listOf(connectCountries, regions, cities, devices, bestSearchMatches)) {
            for (location in list) {
                providerCounts.putIfAbsent(locationKey(location), location.providerCount)
            }
        }
        return LocationsReading(
            bestSearchMatches = bestSearchMatches,
            connectCountries = connectCountries,
            devices = devices,
            cities = cities,
            regions = regions,
            providerCounts = providerCounts,
            feedNotice = snapshot.feedNotice,
            state = FilterLocationsState.fromString(snapshot.state),
        )
    }

    // main thread; the rows, the notice and the counts of one snapshot change
    // together, and the reading before shows until then
    private fun publishLocations(reading: LocationsReading) {
        Snapshot.withMutableSnapshot {
            bestSearchMatches.clear()
            bestSearchMatches.addAll(reading.bestSearchMatches)
            connectCountries.clear()
            connectCountries.addAll(reading.connectCountries)
            devices.clear()
            devices.addAll(reading.devices)
            cities.clear()
            cities.addAll(reading.cities)
            regions.clear()
            regions.addAll(reading.regions)
            providerCounts = reading.providerCounts
        }
        _feedNotice.value = reading.feedNotice
        reading.state?.let { _filterLocationsState.value = it }
    }

    private fun addFilteredLocationsListener(vc: LocationsViewController) {
        val readings = ConflatedSnapshot(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readLocations(vc) },
            publish = { reading -> reading?.let { publishLocations(it) } },
        )
        locationsReadings = readings
        filteredLocationsSub = vc.addFilteredLocationsListener { _, _ -> readings.request() }
    }

    init {
        processLifecycle.addObserver(this)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                clearLocations()
                controllerOwner.setDevice(device)
                // the favorites are the signed-in space's
                if (favoritesDevice !== device) {
                    favoritesDevice = device
                    favoriteLocations = listOf()
                    favoriteKeys = setOf()
                    device?.let { updateFavorites(it) }
                }
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    private fun clearLocations() {
        _filterLocationsState.value = FilterLocationsState.Loading
        _feedNotice.value = Sdk.LocationsFeedNoticeLoading
        Snapshot.withMutableSnapshot {
            bestSearchMatches.clear()
            connectCountries.clear()
            devices.clear()
            cities.clear()
            regions.clear()
            providerCounts = mapOf()
        }
    }

    private fun openLocationsViewController(device: DeviceLocal): LocationsViewController {
        val vc = device.openLocationsViewController()
        locationsVc = vc
        addFilteredLocationsListener(vc)
        vc.start()
        if (currentSearchQuery.isNotEmpty()) {
            vc.filterLocations(currentSearchQuery)
        }
        return vc
    }

    private fun closeLocationsViewController(
        device: DeviceLocal,
        vc: LocationsViewController,
    ) {
        filteredLocationsSub?.close()
        filteredLocationsSub = null
        locationsReadings?.close()
        locationsReadings = null
        vc.stop()
        device.closeViewController(vc)
        if (locationsVc === vc) {
            locationsVc = null
        }
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }
}

enum class FilterLocationsState {
    Loading,
    Loaded,
    Error;

    companion object {
        fun fromString(value: String): FilterLocationsState? {
            return when (value.uppercase()) {
                "LOCATIONS_LOADING" -> Loading
                "LOCATIONS_LOADED" -> Loaded
                "LOCATIONS_ERROR" -> Error
                else -> null
            }
        }
    }
}

// one GET /network/provider-locations a minute while the home screen shows
const val LOCATIONS_REFRESH_INTERVAL_MILLIS = 60_000L

/**
 * A location's identity as text, its id: what the favorites and the excluded
 * exit locations are matched by, as the selected location's provider count is
 * (selectedProviderCount).
 */
fun locationKey(location: ConnectLocation): String =
    location.connectLocationId?.toString().orEmpty()
