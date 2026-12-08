package com.bringyour.network.ui.settings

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
import com.bringyour.network.HotspotProxyManager
import com.bringyour.network.VisibleDeviceControllerOwner
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.HotspotProxyStatus
import com.bringyour.sdk.ProxyViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Account > Settings > Hotspot proxy: the current device's hotspot proxy and
 * the devices using it, through the sdk's ProxyViewController (sdk
 * PROXY-DEVICES.md). The controller decides everything; this copies its
 * getters into the screen's values (HotspotProxyPresentation.kt) on each
 * change and passes the owner's actions on, which return at once.
 *
 * The controller is open on DeviceManager's device while this view model
 * lives and the app is in the foreground, and started, so the device pushes
 * the usage about once a second, only while the screen shows
 * (VisibleDeviceControllerOwner). A replaced device closes the former
 * device's controller. As a controller opens it takes the devices link that
 * opened the screen, if any (HotspotProxyLinks; vc.OpenLink), whose device
 * the screen shows first until it has been seen (HotspotProxyFocusSeen), and
 * the screen's last report of whether the system lets the app post
 * notifications. Main thread only.
 *
 * Every reading is the status and the connected and blocked devices over JNI,
 * which the open and each change, about once a second while the screen
 * shows, made on the main thread: each is read off the main thread and
 * published on it (ConflatedSnapshot), as the throughput screen's are
 * (factury crash/android A12). An edit shown at once is not overwritten by a
 * reading that started before it (HotspotProxyEdits).
 */
@HiltViewModel
class HotspotProxyViewModel @Inject constructor(
    deviceManager: DeviceManager,
    hotspotProxyManager: HotspotProxyManager,
) : ViewModel(), DefaultLifecycleObserver {

    var status by mutableStateOf(HotspotProxyUi())
        private set

    var devices by mutableStateOf(HotspotProxyDevicesUi())
        private set

    var sheet by mutableStateOf<HotspotProxyDeviceSheet>(HotspotProxyDeviceSheet.Closed)
        private set

    private var proxyVc: ProxyViewController? = null
    private val subs = mutableListOf<Sub>()
    // the open controller's readings, off the main thread
    private var liveSnapshot: ConflatedSnapshot<HotspotProxyReading>? = null
    // the edits shown before the controller confirms them
    private val edits = HotspotProxyEdits()
    private val focusSeen = HotspotProxyFocusSeen()
    // the screen's last report, for the next controller; null before the first
    private var systemNotificationsAllowed: Boolean? = null
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val controllerOwner =
        VisibleDeviceControllerOwner<DeviceLocal, ProxyViewController>(
            open = { openProxy(it) },
            close = { device, vc -> closeProxy(device, vc) },
            start = { it.start() },
            stop = { it.stop() },
        )

    init {
        processLifecycle.addObserver(this)
        // the screen's controller: open for as long as the screen's view model
        controllerOwner.setEnabled(true)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                controllerOwner.setDevice(device)
            }
        }
        // the screen opens after the hotspot may have changed
        hotspotProxyManager.refresh()
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    /** Whether the screen shows: the device pushes the usage only then. */
    fun setVisible(visible: Boolean) {
        if (focusSeen.visibilityChanged(visible, devices)) {
            proxyVc?.setFocusDeviceId("")
        }
        controllerOwner.setVisible(visible)
    }

    /**
     * Whether the system lets the app post notifications
     * (HotspotProxyJoinNotification.permitted), as the screen opens, resumes
     * and hears the permission's answer: the controller warns from it.
     */
    fun setSystemNotificationsAllowed(allowed: Boolean) {
        systemNotificationsAllowed = allowed
        proxyVc?.setSystemNotificationsAllowed(allowed)
    }

    fun setEnabled(enabled: Boolean) {
        proxyVc?.setEnabled(enabled)
    }

    /** New credentials, which disconnect the devices signed in with the old ones. */
    fun regenerateCredentials() {
        proxyVc?.regenerateCredentials()
    }

    fun openDevice(device: HotspotProxyDeviceUi) {
        if (focusSeen.deviceOpened(device.deviceId, devices)) {
            proxyVc?.setFocusDeviceId("")
        }
        sheet = HotspotProxyDeviceSheetFlow.opened(
            device,
            HotspotProxyPresentation.deviceActionsEnabled(status),
        )
    }

    fun dismissDevice() {
        sheet = HotspotProxyDeviceSheetFlow.dismissed()
    }

    /** Disconnect on the device's sheet: asks first. */
    fun disconnectTapped() {
        sheet = HotspotProxyDeviceSheetFlow.disconnectTapped(sheet)
    }

    fun disconnectCanceled() {
        sheet = HotspotProxyDeviceSheetFlow.disconnectCanceled(sheet)
    }

    /** The confirmation's Disconnect: the device's connections close and its address is blocked until Allow. */
    fun disconnectConfirmed() {
        apply(HotspotProxyDeviceSheetFlow.disconnectConfirmed(sheet))
    }

    fun renameDevice(label: String) {
        apply(HotspotProxyDeviceSheetFlow.renamed(sheet, label))
    }

    fun allowDevice(deviceId: String) {
        if (!HotspotProxyPresentation.deviceActionsEnabled(status)) {
            return
        }
        proxyVc?.allowDevice(deviceId)
    }

    /** Shown at once; the controller's next change confirms it. */
    fun setNotifyOnJoin(notifyOnJoin: Boolean) {
        val vc = proxyVc ?: return
        edits.edited()
        devices = devices.copy(notifyOnJoin = notifyOnJoin)
        vc.setNotifyOnJoin(notifyOnJoin)
        // a reading made before the edit is dropped; this one reads it
        liveSnapshot?.request()
    }

    private fun apply(step: HotspotProxyDeviceSheetStep) {
        sheet = step.sheet
        val vc = proxyVc ?: return
        when (val action = step.action) {
            HotspotProxyDeviceAction.None -> {}
            is HotspotProxyDeviceAction.Disconnect -> vc.disconnectDevice(action.deviceId)
            is HotspotProxyDeviceAction.SetLabel -> vc.setDeviceLabel(action.deviceId, action.label)
        }
    }

    /** Opens the device's controller and follows its changes. */
    private fun openProxy(device: DeviceLocal): ProxyViewController {
        val vc = device.openProxyViewController()
        proxyVc = vc
        val snapshot = ConflatedSnapshot(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readProxy(vc) },
            publish = { publish(it) },
        )
        liveSnapshot = snapshot
        // on an sdk thread, for every change of what the getters answer
        vc.addProxyDevicesListener { snapshot.request() }?.let { subs.add(it) }
        // a link opens the screen on its device; it never acts on one
        HotspotProxyLinks.take()?.let { vc.openLink(it) }
        systemNotificationsAllowed?.let { vc.setSystemNotificationsAllowed(it) }
        snapshot.request()
        return vc
    }

    /** Stops following [vc], stops and closes it, and clears what it showed. */
    private fun closeProxy(device: DeviceLocal, vc: ProxyViewController) {
        // a reading under way is not published; the closed controller still
        // answers it
        if (proxyVc === vc) {
            liveSnapshot?.close()
            liveSnapshot = null
        }
        subs.forEach { it.close() }
        subs.clear()
        vc.stop()
        device.closeProxyViewController(vc)
        if (proxyVc === vc) {
            proxyVc = null
            status = HotspotProxyUi()
            devices = HotspotProxyDevicesUi()
            sheet = HotspotProxyDeviceSheet.Closed
        }
    }

    /** One reading of the open controller's copy. Off the main thread, one at a time. */
    private fun readProxy(vc: ProxyViewController): HotspotProxyReading {
        val taken = edits.take()
        return HotspotProxyReading(
            status = vc.status?.let { hotspotProxyUi(it) } ?: HotspotProxyUi(),
            devices = hotspotProxyDevicesUi(vc),
            edits = taken,
        )
    }

    /** A reading into the screen's values, on the main thread. */
    private fun publish(reading: HotspotProxyReading) {
        // an edit shown since the reading started: the reading asked after
        // it publishes instead
        if (!edits.current(reading.edits)) {
            return
        }
        status = reading.status
        devices = reading.devices
        focusSeen.devicesChanged(devices)
        sheet = HotspotProxyDeviceSheetFlow.devicesChanged(
            sheet,
            devices.connected,
            HotspotProxyPresentation.deviceActionsEnabled(status),
        )
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }
}

/** One reading of the proxy controller: the status, the devices, and the edits it has seen. */
private class HotspotProxyReading(
    val status: HotspotProxyUi,
    val devices: HotspotProxyDevicesUi,
    val edits: Long,
)

private fun hotspotProxyUi(status: HotspotProxyStatus): HotspotProxyUi {
    val endpoints = status.endpoints
    return HotspotProxyUi(
        available = status.available,
        enabled = status.enabled,
        listening = status.listening,
        errorId = status.errorId,
        notRunning = status.errorId == Sdk.HotspotProxyErrorNotRunning,
        username = status.username,
        password = status.password,
        endpoints = (0 until (endpoints?.len() ?: 0L)).map { i ->
            val endpoint = endpoints.get(i)
            HotspotProxyEndpointUi(
                interfaceName = endpoint.interfaceName,
                host = endpoint.host,
                httpPort = endpoint.httpPort,
                socksPort = endpoint.socksPort,
                httpProxyUrl = endpoint.httpProxyUrl,
                socksProxyUrl = endpoint.socksProxyUrl,
            )
        },
    )
}

private fun hotspotProxyDevicesUi(vc: ProxyViewController): HotspotProxyDevicesUi {
    val connected = vc.devices
    val blocked = vc.blockedDevices
    return HotspotProxyDevicesUi(
        connected = (0 until (connected?.len() ?: 0L)).mapNotNull { i ->
            val device = connected.get(i) ?: return@mapNotNull null
            HotspotProxyDeviceUi(
                deviceId = device.deviceId,
                displayName = device.displayName,
                label = device.label,
                hostName = device.hostName,
                address = device.address,
                firstSeenTimeMillis = device.firstSeenTime,
                bytesUp = device.bytesUp,
                bytesDown = device.bytesDown,
                rateUp = device.rateUp,
                rateDown = device.rateDown,
            )
        },
        blocked = (0 until (blocked?.len() ?: 0L)).mapNotNull { i ->
            val device = blocked.get(i) ?: return@mapNotNull null
            HotspotProxyBlockedDeviceUi(
                deviceId = device.deviceId,
                displayName = device.displayName,
                address = device.address,
            )
        },
        deviceCount = vc.deviceCount,
        maxDeviceCount = vc.maxDeviceCount,
        totalBytesUp = vc.totalBytesUp,
        totalBytesDown = vc.totalBytesDown,
        notifyOnJoin = vc.notifyOnJoin,
        focusDeviceId = vc.focusDeviceId.orEmpty(),
        notificationsBlocked = vc.notificationsBlocked,
    )
}
