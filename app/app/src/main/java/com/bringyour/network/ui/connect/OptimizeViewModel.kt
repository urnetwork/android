package com.bringyour.network.ui.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.openLiveReadings
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.OptimizeViewController
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The connect screen's Optimize line, drawn from the sdk's
 * OptimizeViewController (Device.OpenOptimizeViewController), which holds
 * every rule of it. The run lives in the device, not in the controller: it
 * goes on, or starts by itself, with no screen open, and a controller opened
 * in the middle of one shows it at once.
 *
 * The controller is open while the line shows on a started screen ([open] to
 * [close]; two arrangements may both hold it for a moment), and opens again on
 * a new device. Each snapshot is read off the main thread and published on it,
 * as the Advanced panel's (AdvancedSettingsViewModel).
 */
@HiltViewModel
class OptimizeViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel() {

    /** The line as last read, kept while closed; null before the first reading. Main thread. */
    var line by mutableStateOf<OptimizeLineReading?>(null)
        private set

    // main thread
    // the lines on a started screen
    private var holders = 0
    private var controller: OptimizeViewController? = null
    // the device of the controller and of the line, also once closed
    private var device: DeviceLocal? = null
    private var controllerSub: Sub? = null
    // the controller's readings, off the main thread
    private var readings: ConflatedSnapshot<OptimizeLineReading?>? = null

    private val removeDeviceChangeListener: () -> Unit

    init {
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener {
            viewModelScope.launch(Dispatchers.Main) { deviceChanged() }
        }
    }

    private fun deviceChanged() {
        if (deviceManager.device === device) {
            return
        }
        // the controller and its line are of one device
        closeController()
        device = null
        line = null
        if (0 < holders) {
            openController()
        }
    }

    /** Holds the controller open while a line shows. Main thread. */
    fun open() {
        holders += 1
        openController()
    }

    /** Lets it go as a line goes away; the last one closes it. Main thread. */
    fun close() {
        holders = maxOf(0, holders - 1)
        if (holders == 0) {
            closeController()
        }
    }

    /** The tap: the sdk starts a run, or does nothing when it cannot. Returns at once. */
    fun optimize() {
        controller?.optimize()
    }

    private fun openController() {
        if (controller != null) {
            return
        }
        val device = deviceManager.device ?: return
        val vc = device.openOptimizeViewController() ?: return
        controller = vc
        this.device = device
        readings = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readOptimizeLine(vc) },
            publish = { reading ->
                if (controller === vc && reading != null) {
                    line = reading
                }
            },
            subscribe = { request ->
                controllerSub = vc.addListener { request() }
            },
            start = { vc.start() },
        )
    }

    private fun closeController() {
        val vc = controller ?: return
        controllerSub?.close()
        controllerSub = null
        readings?.close()
        readings = null
        controller = null
        // ends no run
        vc.stop()
        device?.closeViewController(vc)
    }

    override fun onCleared() {
        closeController()
        removeDeviceChangeListener()
        super.onCleared()
    }
}
