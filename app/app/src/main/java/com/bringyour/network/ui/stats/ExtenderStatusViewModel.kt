package com.bringyour.network.ui.stats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.ExtenderStatus
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

/**
 * Publishes the device's extender status for the connect drawer's extender
 * panel (EXTENDER.md K4, K5), and its always use extenders switch (sdk
 * EXTENDER-ALWAYS.md).
 *
 * The status is read from the device, not the space: it describes the
 * directory whose dials the panel draws, which on other platforms lives in a
 * separate process. The sdk coalesces the change listener to one callback a
 * second, so there is no polling here and no further throttling.
 *
 * The switch is seeded from the device when the subscription opens, then
 * follows each status (AlwaysUseExtendersUi). A tap goes to the device, which
 * saves the setting and applies it at once. It is always available: with no
 * device yet it shows and writes the account's saved setting, which the next
 * device starts with (DeviceManager.alwaysUseExtenders).
 *
 * The status, its extenders over JNI, was read on the main thread as the
 * subscription opened: every reading, that one too, is read off the main
 * thread and published on it (ConflatedSnapshot), as the throughput screen's
 * are (factury crash/android A12).
 */
@HiltViewModel
class ExtenderStatusViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel(), DefaultLifecycleObserver {

    private val subs = mutableListOf<Sub>()
    private var subscribedDevice: DeviceLocal? = null
    // the subscribed device's readings, off the main thread
    private var liveSnapshot: ConflatedSnapshot<ExtenderStatusReading>? = null
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val subscriptionOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, Unit>(
            open = { openDeviceSubscription(it) },
            close = { device, _ -> closeDeviceSubscription(device) },
        )

    var panel by mutableStateOf(ExtenderPanelUi())
        private set

    var alwaysUseExtenders by mutableStateOf(AlwaysUseExtendersUi())
        private set

    init {
        // the device's setting, or with no device yet the saved one
        alwaysUseExtenders = alwaysUseExtenders.seeded(deviceManager.alwaysUseExtenders)
        processLifecycle.addObserver(this)
        subscriptionOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        // the device is (re)created asynchronously (login, network change),
        // so wire per device, every time
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                panel = ExtenderPanelUi()
                // the new device's setting, or with none the saved one; the
                // subscription seeds from the device again as it opens
                alwaysUseExtenders = AlwaysUseExtendersUi().seeded(deviceManager.alwaysUseExtenders)
                subscriptionOwner.setDevice(device)
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        subscriptionOwner.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        subscriptionOwner.setForeground(false)
    }

    private fun openDeviceSubscription(device: DeviceLocal) {
        subscribedDevice = device
        // the switch's first value is the device's own answer, read with the
        // first status (AlwaysUseExtendersUi)
        val seedPending = AtomicBoolean(true)
        // the newest status the device reported and no reading has taken: the
        // sdk builds one for each report and never changes it after
        val reportedStatus = AtomicReference<ExtenderStatus?>(null)
        val snapshot = ConflatedSnapshot(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = {
                val seed = if (seedPending.getAndSet(false)) device.alwaysUseExtenders else null
                // the reported status, its rows over JNI; the device builds
                // another one only for the opening reading, before any report
                val status = reportedStatus.getAndSet(null) ?: device.extenderStatus
                ExtenderStatusReading(panel = extenderPanelUi(status), seed = seed)
            },
            publish = { publish(it) },
        )
        liveSnapshot = snapshot
        subs.add(device.addExtenderStatusChangeListener { status ->
            reportedStatus.set(status)
            snapshot.request()
        })
        snapshot.request()
    }

    private fun closeDeviceSubscription(device: DeviceLocal) {
        if (subscribedDevice === device) {
            // a reading under way is not published
            liveSnapshot?.close()
            liveSnapshot = null
        }
        subs.forEach { it.close() }
        subs.clear()
        if (subscribedDevice === device) {
            subscribedDevice = null
        }
    }

    /** A reading, on the main thread: the device's switch first, then the status. */
    private fun publish(reading: ExtenderStatusReading) {
        reading.seed?.let { alwaysUseExtenders = alwaysUseExtenders.seeded(it) }
        applyStatus(reading.panel)
    }

    private fun applyStatus(next: ExtenderPanelUi) {
        panel = next
        alwaysUseExtenders = alwaysUseExtenders.withStatus(next.alwaysUseExtenders)
    }

    val setAlwaysUseExtenders: (Boolean) -> Unit = { on ->
        alwaysUseExtenders = alwaysUseExtenders.tapped(on)
        deviceManager.alwaysUseExtenders = on
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        subscriptionOwner.close()
        super.onCleared()
    }
}

/** One reading of the device's extender status, with the device's switch value at the first. */
private class ExtenderStatusReading(
    val panel: ExtenderPanelUi,
    val seed: Boolean?,
)

/**
 * The panel snapshot of one sdk status. A device that reports none — an older
 * device process, or a space with no extender directory — reads as the empty
 * panel rather than a missing one.
 */
private fun extenderPanelUi(status: ExtenderStatus?): ExtenderPanelUi {
    status ?: return ExtenderPanelUi()
    val extenders = mutableListOf<ExtenderUi>()
    val infos = status.extenders
    if (infos != null) {
        for (i in 0 until infos.len()) {
            val info = infos.get(i) ?: continue
            extenders.add(
                ExtenderUi(
                    ip = info.ip,
                    colorHex = info.colorHex,
                    inUse = info.inUse.toInt(),
                )
            )
        }
    }
    return ExtenderPanelUi(
        extenders = extenders,
        activeCount = status.activeCount.toInt(),
        reserveCount = status.reserveCount.toInt(),
        gossipState = status.gossipState,
        eventCountLastMinute = status.eventCountLastMinute.toInt(),
        alwaysUseExtenders = status.alwaysUseExtenders,
        noExtenderReachable = status.noExtenderReachable,
    )
}
