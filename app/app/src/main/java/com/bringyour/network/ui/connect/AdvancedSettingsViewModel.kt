package com.bringyour.network.ui.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.sdk.AdvancedCarrier
import com.bringyour.sdk.AdvancedCarrierList
import com.bringyour.sdk.AdvancedSettingsSnapshot
import com.bringyour.sdk.AdvancedSettingsViewController
import com.bringyour.sdk.AdvancedSpeedRow
import com.bringyour.sdk.AdvancedSpeedRowList
import com.bringyour.sdk.AdvancedSummaryItemList
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.LocalState
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One chip of the connect drawer's Advanced row: an item of the sdk's summary
 * of the advanced provider settings that differ from their defaults
 * (LocalState.GetAdvancedSummary, and the editor's snapshot's Chips), in the
 * editor's order. The row renders it with the app's strings; a kind it does
 * not know shows no chip.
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
 * The connect drawer's Advanced row and its editor.
 *
 * The editor draws the sdk's Advanced panel, AdvancedSettingsViewController
 * (Device.OpenAdvancedSettingsViewController, sdk
 * advanced_settings_view_controller.go), which holds every rule of it: the
 * settings with their steppers' bounds, the chips, the carriers where the
 * connection would draw (asked for the connect location, with their loading
 * and failed states), Fixed IP's backup and whether it applies to the mode,
 * the exit filter status, and the speed check with its button and each row's
 * indicator, progress and tone. The editor opens the controller as it shows
 * ([openEditor]) and closes it as it goes away ([closeEditor]); a change of
 * the signed-in device while it shows opens it again on the new device. The
 * app draws the snapshot with its own strings and calls the controller's
 * actions, which return at once and run on the controller's goroutine in the
 * order made. Each snapshot reaches the main thread from the controller's
 * listener.
 *
 * The row's chips keep their source for now: the local state's summary
 * (LocalState.GetAdvancedSummary), read off the main thread whenever its
 * listener fires and when the signed-in device changes. The row shows with
 * the editor closed, when no controller is open.
 */
@HiltViewModel
class AdvancedSettingsViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel() {

    /** The row's chips, the local state's summary. Main thread. */
    var chips by mutableStateOf<List<AdvancedSummaryChip>>(listOf())
        private set

    /**
     * The editor's panel as the controller last read it: null while the
     * editor is closed, and until the controller has read its sources. Main
     * thread.
     */
    var snapshot by mutableStateOf<AdvancedSettingsSnapshot?>(null)
        private set

    // the summary's reads, in order, off the main thread
    private val chipReads = Channel<() -> Unit>(Channel.UNLIMITED)

    // main thread
    private var chipsLocalState: LocalState? = null
    private var chipsSub: Sub? = null
    private var editorOpen = false
    private var controller: AdvancedSettingsViewController? = null
    private var controllerDevice: DeviceLocal? = null
    private var controllerSub: Sub? = null

    private val removeDeviceChangeListener: () -> Unit

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (read in chipReads) {
                runCatching { read() }
            }
        }
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener {
            viewModelScope.launch(Dispatchers.Main) { deviceChanged() }
        }
        deviceChanged()
    }

    private fun deviceChanged() {
        followChips()
        // the controller is of one device
        if (editorOpen && deviceManager.device !== controllerDevice) {
            closeController()
            openController()
        }
    }

    // follows the current local state's summary, and reads it
    private fun followChips() {
        val localState = deviceManager.asyncLocalState?.localState
        if (localState !== chipsLocalState) {
            chipsSub?.close()
            chipsSub = localState?.addAdvancedProviderSettingsChangeListener {
                readChips()
            }
            chipsLocalState = localState
        }
        readChips()
    }

    private fun readChips() {
        chipReads.trySend {
            val read = advancedSummaryChips(deviceManager.asyncLocalState?.localState?.advancedSummary)
            viewModelScope.launch(Dispatchers.Main) {
                chips = read
            }
        }
    }

    /** Opens the panel's controller, as the editor shows. Main thread. */
    fun openEditor() {
        editorOpen = true
        openController()
    }

    /** Closes the panel's controller, as the editor goes away. Main thread. */
    fun closeEditor() {
        editorOpen = false
        closeController()
    }

    private fun openController() {
        if (controller != null) {
            return
        }
        val device = deviceManager.device ?: return
        val vc = device.openAdvancedSettingsViewController() ?: return
        controller = vc
        controllerDevice = device
        controllerSub = vc.addListener { next ->
            viewModelScope.launch(Dispatchers.Main) {
                if (controller === vc) {
                    snapshot = next?.takeIf { it.loaded }
                }
            }
        }
        vc.start()
        // a readout the controller made before its listener was added
        vc.snapshot?.takeIf { it.loaded }?.let { snapshot = it }
    }

    private fun closeController() {
        val vc = controller ?: return
        val device = controllerDevice
        controllerSub?.close()
        controllerSub = null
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
        chipsSub?.close()
        chipsSub = null
        chipReads.close()
        super.onCleared()
    }
}
