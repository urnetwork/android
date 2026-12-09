package com.bringyour.network.ui.connect.providerlocations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.ui.connect.extenderColorArgb
import com.bringyour.network.ui.connect.extenderCommaSeparatedValues
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.ProviderLocationsViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One connected provider, as rendered by the globe and the list. The rows
 * arrive in the sdk view controller's display order — west to east about the
 * providers' centroid, then the ones with no coordinates — so the list reads
 * left to right in the order the globe's wheel steps through.
 */
data class ProviderLocationRow(
    val clientId: String,
    val country: String,
    val countryCode: String,
    val region: String,
    val city: String,
    val hasLocation: Boolean,
    // the coordinates to plot: the city centroid when known, else the region
    // centroid. null when the provider has no coordinates at all
    val lat: Double?,
    val lon: Double?,
    val connectedSinceMillis: Long,
    // the sdk's address-family category ("dualstack", "v4-only", "v6-only")
    // and its short label ("both", "v4", "v6"); legacy reads as v4-only
    val ipFamily: String = "",
    val ipFamilyLabel: String = "",
    // the extenders carrying this client's connection to the provider right
    // now (connect/EXTENDER.md K1), in the sdk's order: none over a direct or
    // p2p route, one through an extender, briefly two across a transport
    // migration. Part of the row's value, so a migration, which changes
    // nothing else, still republishes the row
    val extenders: List<ProviderExtender> = listOf(),
) {
    val plottable: Boolean get() = lat != null && lon != null

    // the extenders' ring colors as the dots draw them (K3), parsed once per
    // row; a color that does not parse gets no ring, as on the connect grid
    val extenderRingArgb: List<Int> = extenders.mapNotNull { extenderColorArgb(it.colorHex) }
}

/**
 * One extender on a provider's route: its address, which is the extender's id
 * on the provider rows (EXTENDER.md K9), and the sdk's color for it (K3).
 */
data class ProviderExtender(
    val ip: String,
    val colorHex: String,
)

/**
 * What a provider's row shows for "Stay on this exit": the sdk's answer
 * (ProviderLocationsViewController.getStayOnExit) as a value the screen's state
 * compares by its fields. [state] is one of Sdk.StayOnExit*, and [extenderIp]
 * is the extender the stay goes through, "" for none.
 */
data class ProviderStay(
    val state: String = Sdk.StayOnExitNone,
    val extenderIp: String = "",
)

/**
 * Pairs the sdk's comma separated extender addresses and colors by index (K1,
 * K3). The sdk keeps the two lists the same length; if they ever differ, the
 * unpaired tail is dropped rather than drawn in a made-up color.
 */
fun providerExtenders(ips: String?, colorHexes: String?): List<ProviderExtender> =
    extenderCommaSeparatedValues(ips).zip(extenderCommaSeparatedValues(colorHexes)) { ip, colorHex ->
        ProviderExtender(ip = ip, colorHex = colorHex)
    }

@HiltViewModel
class ProviderLocationsViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel() {

    private val _providerLocations = MutableStateFlow<List<ProviderLocationRow>>(listOf())
    val providerLocations: StateFlow<List<ProviderLocationRow>> = _providerLocations.asStateFlow()

    private val _selectedClientId = MutableStateFlow<String?>(null)
    val selectedClientId: StateFlow<String?> = _selectedClientId.asStateFlow()

    // "Stay on this exit" for each row, by client id, and the extender the
    // current location's stay pins, "" for none: the sdk's answers, read again
    // on every refresh (refreshStays)
    private val _stays = MutableStateFlow<Map<String, ProviderStay>>(mapOf())
    val stays: StateFlow<Map<String, ProviderStay>> = _stays.asStateFlow()

    private val _stayingExtenderIp = MutableStateFlow("")
    val stayingExtenderIp: StateFlow<String> = _stayingExtenderIp.asStateFlow()

    private var sub: Sub? = null
    private var selectedSub: Sub? = null
    private var connectLocationSub: Sub? = null

    /** One reading of the sdk's stay answers: each row's, by client id, and the current location's pin. */
    private data class StayReading(
        val stays: Map<String, ProviderStay>,
        val stayingExtenderIp: String,
    )

    // reads the stays off the main thread, a call over JNI per row (factury
    // crash/android A12), and publishes them on it; one per controller
    private var staySnapshot: ConflatedSnapshot<StayReading>? = null

    // reads the connected providers off the main thread, a dozen calls over
    // JNI per provider (factury crash/android A12), and publishes them on it;
    // one per controller
    private var rowsSnapshot: ConflatedSnapshot<List<ProviderLocationRow>>? = null

    // the scroll/selection logic lives in the sdk's shared
    // ProviderLocationsViewController; the vc must be closed on the device
    // that opened it, so the owner is tracked across device changes
    private var vc: ProviderLocationsViewController? = null
    private var vcDevice: DeviceLocal? = null
    private var removeDeviceChangeListener: (() -> Unit)? = null

    init {
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            attach(device)
        }
        attach(deviceManager.device)
    }

    private fun attach(device: DeviceLocal?) {
        sub?.close()
        selectedSub?.close()
        connectLocationSub?.close()
        staySnapshot?.close()
        rowsSnapshot?.close()
        detachViewController()
        vcDevice = device
        vc = device?.openProviderLocationsViewController()
        val controller = vc
        val rowsReading = if (controller == null) null else ConflatedSnapshot(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readRows(controller) },
            publish = { rows -> publishRows(rows) },
        )
        rowsSnapshot = rowsReading
        if (rowsReading == null) {
            _providerLocations.value = listOf()
        }
        val snapshot = if (controller == null) null else ConflatedSnapshot(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readStays(controller) },
            publish = { reading ->
                _stays.value = reading.stays
                _stayingExtenderIp.value = reading.stayingExtenderIp
            },
        )
        staySnapshot = snapshot
        if (snapshot == null) {
            _stays.value = mapOf()
            _stayingExtenderIp.value = ""
        }
        sub = device?.addConnectedProviderLocationChangeListener {
            rowsReading?.request()
        }
        selectedSub = vc?.addSelectedProviderLocationChangeListener {
            viewModelScope.launch { refreshSelection() }
        }
        // the stay is decided from the device's connect location too
        connectLocationSub = device?.addConnectLocationChangeListener {
            snapshot?.request()
        }
        viewModelScope.launch {
            refresh()
            refreshSelection()
        }
    }

    private fun detachViewController() {
        val openVc = vc ?: return
        vc = null
        vcDevice?.closeProviderLocationsViewController(openVc)
        vcDevice = null
    }

    /**
     * Asks for a reading of the current connected providers (readRows), from
     * the view controller rather than the device: same window, in the shared
     * display order, and read from the controller so the rows and the
     * selection always come from one snapshot. The reading is made off the
     * main thread and published on it (publishRows), one at a time, with the
     * requests made during it making one more (rowsSnapshot): it is a dozen
     * calls over JNI per provider, which every change of the connected
     * providers made on the main thread (factury crash/android A12).
     */
    fun refresh() {
        rowsSnapshot?.request()
    }

    /**
     * The sdk re-emits fresh proxies on every event, so the rows are compared
     * by value and only assigned when something actually changed (the same
     * discipline the connect grid uses). The stays are read again whether or
     * not the rows changed. Main thread.
     */
    private fun publishRows(rows: List<ProviderLocationRow>) {
        if (rows != _providerLocations.value) {
            _providerLocations.value = rows
        }
        refreshStays()
    }

    /** The controller's connected providers as rows. Off the main thread (rowsSnapshot). */
    private fun readRows(controller: ProviderLocationsViewController): List<ProviderLocationRow> {
        val locations = controller.providerLocations
        val rows = mutableListOf<ProviderLocationRow>()
        if (locations != null) {
            for (i in 0 until locations.len()) {
                val location = locations.get(i)
                val lat: Double?
                val lon: Double?
                when {
                    location.hasCityCoordinates -> {
                        lat = location.cityLat
                        lon = location.cityLon
                    }
                    location.hasRegionCoordinates -> {
                        lat = location.regionLat
                        lon = location.regionLon
                    }
                    else -> {
                        lat = null
                        lon = null
                    }
                }
                rows.add(
                    ProviderLocationRow(
                        clientId = location.clientId?.idStr ?: "",
                        country = location.country,
                        countryCode = location.countryCode,
                        region = location.region,
                        city = location.city,
                        hasLocation = location.hasLocation,
                        lat = lat,
                        lon = lon,
                        connectedSinceMillis = location.connectedSinceMillis,
                        ipFamily = location.ipFamily,
                        ipFamilyLabel = location.ipFamilyLabel,
                        extenders = providerExtenders(
                            ips = location.extenderIps,
                            colorHexes = location.extenderColorHexes,
                        ),
                    )
                )
            }
        }
        return rows
    }

    // The vc keeps the selection pointed at a connected provider — the longest
    // connected one by default, the nearest one when the selected provider
    // leaves — so this only mirrors its state ("" = no providers at all).
    private fun refreshSelection() {
        _selectedClientId.value = vc?.selectedClientId?.takeIf { it.isNotEmpty() }
        refreshStays()
    }

    /**
     * Asks for a reading of the stays (readStays) on every refresh, selection
     * change and connect location change. The app keeps no key of its own for
     * when the sdk's answer changes, so a change only the sdk sees, such as
     * the location's pin, is drawn too.
     */
    private fun refreshStays() {
        staySnapshot?.request()
    }

    /**
     * Reads "Stay on this exit" from the sdk for every row
     * (ProviderLocationsViewController.getStayOnExit), and the extender the
     * current location's stay pins: the selected row offers the stay, through
     * the row's extender when the device keeps a pin (EXTENDER.md K10), and the
     * provider the connection stays on says so. Off the main thread
     * (staySnapshot).
     */
    private fun readStays(controller: ProviderLocationsViewController): StayReading {
        val stays = mutableMapOf<String, ProviderStay>()
        for (row in _providerLocations.value) {
            val stay = controller.getStayOnExit(row.clientId) ?: continue
            stays[row.clientId] = ProviderStay(state = stay.state, extenderIp = stay.extenderIp)
        }
        return StayReading(stays = stays, stayingExtenderIp = controller.stayingExtenderIp ?: "")
    }

    fun select(clientId: String?) {
        vc?.setSelectedClientId(clientId ?: "")
    }

    /**
     * Moves the globe's wheel selection by [steps] providers, positive east.
     * The order (west to east relative to the providers' centroid) and the
     * clamping at the wheel's ends live in the sdk view controller, shared by
     * every platform.
     */
    fun step(steps: Int) {
        vc?.stepSelection(steps)
    }

    /**
     * Drops the provider from the connection and stops it being re-discovered
     * for the rest of this connection. The sdk drops its row at once and keeps
     * it out until the window reports it gone (support inbox 10222), so the
     * list here is only ever the sdk's.
     *
     * The vc moves the selection to the nearest provider when the removed one
     * was selected, so there is nothing to clear here.
     */
    fun removeProvider(clientId: String) {
        vc?.removeProvider(clientId)
    }

    /**
     * The location "Stay on this exit" connects to, the sdk's: this provider
     * alone, by client id, as a public exit, through the extender its offer
     * pins. Null when the row offers no stay.
     */
    fun stayOnExitLocation(row: ProviderLocationRow): ConnectLocation? =
        vc?.getStayOnExitLocation(row.clientId)

    override fun onCleared() {
        super.onCleared()
        sub?.close()
        sub = null
        selectedSub?.close()
        selectedSub = null
        connectLocationSub?.close()
        connectLocationSub = null
        staySnapshot?.close()
        staySnapshot = null
        rowsSnapshot?.close()
        rowsSnapshot = null
        detachViewController()
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
    }
}
