package com.bringyour.network.ui.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.openLiveReadings
import com.bringyour.sdk.AdvancedCarrier
import com.bringyour.sdk.AdvancedCarrierList
import com.bringyour.sdk.AdvancedSettingsViewController
import com.bringyour.sdk.AdvancedSpeedRow
import com.bringyour.sdk.AdvancedSpeedRowList
import com.bringyour.sdk.AdvancedSummaryItemList
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One chip of the connect drawer's Advanced row: an item of the sdk's summary
 * of the advanced provider settings that differ from their defaults (the
 * panel snapshot's Chips), in the editor's order. The row renders it with the
 * app's strings; a kind it does not know shows no chip.
 */
data class AdvancedSummaryChip(
    // one of Sdk.AdvancedSummaryKind*
    val kind: String,
    val minProviders: Int,
    val maxProviders: Int,
    // the excluded places
    val count: Int,
    val carrierName: String,
)

/** The chips of an sdk summary, whole and in its order. */
fun advancedSummaryChips(summary: AdvancedSummaryItemList?): List<AdvancedSummaryChip> {
    val chips = mutableListOf<AdvancedSummaryChip>()
    for (i in 0 until (summary?.len() ?: 0L)) {
        val item = summary?.get(i) ?: continue
        chips.add(
            AdvancedSummaryChip(
                kind = item.kind,
                minProviders = item.minProviders.toInt(),
                maxProviders = item.maxProviders.toInt(),
                count = item.count.toInt(),
                carrierName = item.carrierName,
            )
        )
    }
    return chips
}

/** The snapshot's carriers, in its order. */
fun advancedCarriers(carriers: AdvancedCarrierList?): List<AdvancedCarrier> =
    (0 until (carriers?.len() ?: 0L)).mapNotNull { carriers?.get(it) }

/** The snapshot's speed check rows, in its order. */
fun advancedSpeedRows(rows: AdvancedSpeedRowList?): List<AdvancedSpeedRow> =
    (0 until (rows?.len() ?: 0L)).mapNotNull { rows?.get(it) }

/**
 * The connect drawer's Advanced row and its editor, both drawn from the sdk's
 * Advanced panel, AdvancedSettingsViewController
 * (Device.OpenAdvancedSettingsViewController, sdk
 * advanced_settings_view_controller.go), which holds every rule of them: the
 * settings with their steppers' bounds, the row's chips, the carriers where
 * the connection would draw (asked only while the carrier picker wants them,
 * with their loading and failed states), Fixed IP's backup, which rows pick
 * and why a row is greyed, the exit filter status, and the speed check with
 * its button and each row's indicator, progress and tone.
 *
 * The panel is open while the row shows ([openPanel] to [closePanel]; the
 * drawer's two arrangements may both hold it for a moment): it asks nothing
 * of the network until the carrier picker wants the carriers
 * ([setCarriersWanted]), and its first readout, taken as it opens, already
 * carries the stored settings, bounds and chips. A change of the signed-in
 * device while it is open opens it again on the new device. The app draws the
 * snapshot with its own strings and calls the panel's actions, which return
 * at once and run on the panel's goroutine in the order made.
 *
 * Every snapshot is read off the main thread, its values and lists taken off
 * the gomobile objects (AdvancedSettingsReading, readAdvancedSettings), and
 * published on the main thread: the opening one as the panel opens, then one
 * for each of the panel's reports, with the reports made during a read
 * conflated into one more (openLiveReadings). Drawn from the gomobile
 * snapshot, each value was a call over JNI on the main thread at every
 * redraw (factury crash/android A12).
 */
@HiltViewModel
class AdvancedSettingsViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel() {

    /**
     * The panel as last read: null while no row holds it; from the
     * controller's opening, its reading. Main thread.
     */
    var snapshot by mutableStateOf<AdvancedSettingsReading?>(null)
        private set

    // main thread
    // the rows that show the panel
    private var holders = 0
    // the carrier picker shows
    private var carriersWanted = false
    private var controller: AdvancedSettingsViewController? = null
    private var controllerDevice: DeviceLocal? = null
    private var controllerSub: Sub? = null
    // the controller's readings, off the main thread
    private var readings: ConflatedSnapshot<AdvancedSettingsReading?>? = null

    private val removeDeviceChangeListener: () -> Unit

    init {
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener {
            viewModelScope.launch(Dispatchers.Main) { deviceChanged() }
        }
    }

    private fun deviceChanged() {
        // the controller is of one device
        if (0 < holders && deviceManager.device !== controllerDevice) {
            closeController()
            openController()
        }
    }

    /** Holds the panel open while a row shows it. Main thread. */
    fun openPanel() {
        holders += 1
        openController()
    }

    /** Lets the panel go as a row goes away; the last one closes it. Main thread. */
    fun closePanel() {
        holders = maxOf(0, holders - 1)
        if (holders == 0) {
            closeController()
        }
    }

    /**
     * Whether the carrier picker shows: the panel asks for the carriers only
     * while it does. Main thread.
     */
    fun setCarriersWanted(wanted: Boolean) {
        carriersWanted = wanted
        controller?.setCarriersWanted(wanted)
    }

    private fun openController() {
        if (controller != null) {
            return
        }
        val device = deviceManager.device ?: return
        val vc = device.openAdvancedSettingsViewController() ?: return
        controller = vc
        controllerDevice = device
        // the opening reading is requested as the controller starts and drawn
        // before its first event, so the row and the editor never wait for one
        readings = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readAdvancedSettings(vc) },
            publish = { reading ->
                if (controller === vc && reading != null) {
                    snapshot = reading
                }
            },
            subscribe = { request ->
                controllerSub = vc.addListener { request() }
            },
            start = {
                vc.start()
                if (carriersWanted) {
                    vc.setCarriersWanted(true)
                }
            },
        )
    }

    private fun closeController() {
        val vc = controller ?: return
        val device = controllerDevice
        controllerSub?.close()
        controllerSub = null
        readings?.close()
        readings = null
        controller = null
        controllerDevice = null
        snapshot = null
        vc.stop()
        device?.closeViewController(vc)
    }

    // the panel's actions: each returns at once, and the snapshot follows

    /** One more of the fewest providers, or one fewer with [step] -1. */
    fun stepMinProviders(step: Int) {
        controller?.stepMinProviders(step.toLong())
    }

    /** One more of the most providers, or one fewer with [step] -1. */
    fun stepMaxProviders(step: Int) {
        controller?.stepMaxProviders(step.toLong())
    }

    fun setResidentialOnly(residentialOnly: Boolean) {
        controller?.setResidentialOnly(residentialOnly)
    }

    fun setUniqueIp(uniqueIp: Boolean) {
        controller?.setUniqueIp(uniqueIp)
    }

    /**
     * Another exit that no other device of the network uses, in the same
     * location: Unique IP's New address. The panel's note says how it goes.
     */
    fun requestNewAddress() {
        controller?.requestNewAddress()
    }

    /** One carrier, or any with an empty [carrierId]. */
    fun setCarrier(carrierId: String, carrierName: String) {
        controller?.setCarrier(carrierId, carrierName)
    }

    /**
     * Fixed IP's backup, or none with null; a location that cannot be one
     * changes nothing (the sdk's CanBeFixedIpBackup).
     */
    fun setFixedIpBackup(location: ConnectLocation?) {
        controller?.setFixedIpBackup(location)
    }

    fun setUseNearbyLocations(useNearbyLocations: Boolean) {
        controller?.setUseNearbyLocations(useNearbyLocations)
    }

    fun setPostQuantumEncryption(postQuantumEncryption: Boolean) {
        controller?.setPostQuantumEncryption(postQuantumEncryption)
    }

    fun resetToDefaults() {
        controller?.resetToDefaults()
    }

    /** Asks for the carriers again, after a failed ask. */
    fun reloadCarriers() {
        controller?.reloadCarriers()
    }

    /** Measures each connected provider: the speed check's Test connected providers. */
    fun testConnectedProviders() {
        controller?.testConnectedProviders()
    }

    /**
     * Stops the running test: the speed check's Stop testing (owner,
     * 2026-12-07: "There needs to be a way to stop testing").
     */
    fun stopTest() {
        controller?.stopTest()
    }

    /** Disconnects the providers the speed check found slow. */
    fun removeSlowProviders() {
        controller?.removeSlowProviders()
    }

    /**
     * Disconnects one provider, a row's swipe-to-reveal remove: the sdk drops
     * its row at once and skips the rest of its test.
     */
    fun removeProvider(clientId: String) {
        controller?.removeProvider(clientId)
    }

    override fun onCleared() {
        closeController()
        removeDeviceChangeListener()
        super.onCleared()
    }
}
