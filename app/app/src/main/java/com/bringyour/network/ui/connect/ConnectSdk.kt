package com.bringyour.network.ui.connect

import com.bringyour.network.TransportDelayUi
import com.bringyour.sdk.ConnectGrid
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.ConnectViewController
import com.bringyour.sdk.ContractStatus
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import com.bringyour.sdk.TransportDelay

/**
 * What the connect screen's view model uses of the sdk device and its connect
 * view controller. The sdk's classes are final and need the native library,
 * so the view model reaches them through these two interfaces, and its tests
 * run it on a fake sdk (ConnectViewModelTest). The members are the sdk's own,
 * one call each ([SdkConnectDevice], [SdkConnectController]); listeners report
 * on the sdk's threads, as the sdk's do.
 */
internal interface ConnectDevice {
    /**
     * The sdk device this is, the same object for every wrapper of it: what
     * the connect command queue keys a device's commands on (ConnectCommands).
     */
    val identity: Any

    val connectEnabled: Boolean
    val tunnelStarted: Boolean
    val contractStatus: ContractStatus?
    /** The saved connection's location, null for none. */
    val connectLocation: ConnectLocation?
    /** The transport delay the device measures, as plain data ([transportDelayUi]). */
    val transportDelay: TransportDelayUi

    fun addTunnelChangeListener(listener: (tunnelStarted: Boolean) -> Unit): Sub
    fun addContractStatusChangeListener(listener: () -> Unit): Sub
    /**
     * Reports each change of a direction's quality level, or of the fallback
     * flag; the numbers ride along. It does not report the current value.
     */
    fun addTransportDelayChangeListener(listener: (TransportDelayUi) -> Unit): Sub

    fun openConnectViewController(): ConnectController

    /** Closes a controller this device opened. */
    fun closeViewController(controller: ConnectController)
}

/** The sdk's connect view controller, as [ConnectDevice] describes. */
internal interface ConnectController {
    val connectionStatus: String?
    /**
     * The sdk's display state (ConnectViewController.getSnapshot()'s
     * displayState): what the status line says of the connection, the same
     * on every app (owner, 2026-12-08: "Extras for all apps").
     */
    val displayState: String?
    val grid: ConnectGrid?
    val selectedLocation: ConnectLocation?
    /**
     * The selected location's name while the sdk's no post-quantum exits
     * notice holds (ConnectViewController.getPostQuantumUnavailable), null
     * otherwise.
     */
    val postQuantumUnavailableLocationName: String?
    /**
     * Whether the sdk's kill switch notice shows
     * (ConnectViewController.getKillSwitchNoticeVisible): the kill switch on
     * while the connection is disconnected.
     */
    val killSwitchNoticeVisible: Boolean
    /**
     * Whether the sdk's system stop notice shows
     * (ConnectViewController.getSystemStopNoticeVisible): Android stopped the
     * VPN from outside the app and the connection is disconnected (owner
     * decision 2026-12-17, "System stop always wins"). None by default, for a
     * fake with no stop.
     */
    val systemStopNoticeVisible: Boolean get() = false
    /**
     * The sdk snapshot's upgrade (owner, 2026-12-08: out of balance, the
     * connect controls are "Insufficient balance", then upgrade, on every
     * app): the main control's upgrade with nothing connected (the start
     * gate's out of balance, or its last balance read with nothing left), or
     * out of balance with a connection, which keeps its Disconnect beside it.
     */
    val outOfBalanceUpgrade: Boolean get() = false

    fun addGridListener(listener: () -> Unit): Sub
    fun addConnectionStatusListener(listener: () -> Unit): Sub
    /**
     * Reports each change of the controller's snapshot, the display state's
     * included: its degrade hold runs out with no status or grid event.
     */
    fun addSnapshotListener(listener: () -> Unit): Sub
    fun addSelectedLocationListener(listener: () -> Unit): Sub
    fun addPostQuantumUnavailableListener(listener: () -> Unit): Sub
    fun addKillSwitchNoticeListener(listener: () -> Unit): Sub
    fun addSystemStopNoticeListener(listener: () -> Unit): Sub = object : Sub {
        override fun close() {}
    }

    /**
     * The app's system stop (MainApplication.vpnSystemStop), which the sdk's
     * notices read: it shows the system stop notice and hides the kill switch
     * notice. Nothing by default, for a fake with no notices.
     */
    fun setVpnSystemStopped(stopped: Boolean) {}

    fun start()
    fun stop()

    fun connect(location: ConnectLocation)
    fun connectBestAvailable()
    fun disconnect()

    /**
     * The user's excluded exit locations changed: the sdk connects again a
     * connection the change affects, and does nothing otherwise. Nothing by
     * default, for a fake with no connection to change.
     */
    fun excludedExitLocationsChanged() {}
}

/** The sdk device the device manager publishes. */
internal class SdkConnectDevice(val device: DeviceLocal) : ConnectDevice {
    override val identity: Any get() = device
    override val connectEnabled: Boolean get() = device.connectEnabled
    override val tunnelStarted: Boolean get() = device.tunnelStarted
    override val contractStatus: ContractStatus? get() = device.contractStatus
    override val connectLocation: ConnectLocation? get() = device.connectLocation
    override val transportDelay: TransportDelayUi get() = transportDelayUi(device.transportDelay)

    override fun addTunnelChangeListener(listener: (tunnelStarted: Boolean) -> Unit): Sub =
        device.addTunnelChangeListener { listener(it) }

    override fun addContractStatusChangeListener(listener: () -> Unit): Sub =
        device.addContractStatusChangeListener { listener() }

    override fun addTransportDelayChangeListener(listener: (TransportDelayUi) -> Unit): Sub =
        device.addTransportDelayChangeListener { listener(transportDelayUi(it)) }

    override fun openConnectViewController(): ConnectController =
        SdkConnectController(device.openConnectViewController())

    override fun closeViewController(controller: ConnectController) {
        // a controller this device opened is always the sdk's
        device.closeViewController((controller as SdkConnectController).controller)
    }
}

/**
 * The sdk's transport delay reading (connect/DELAY.md §10.4) as plain data, for
 * the connect screen and the VPN notification; none reads as
 * [TransportDelayUi.None].
 */
internal fun transportDelayUi(delay: TransportDelay?): TransportDelayUi {
    if (delay == null) {
        return TransportDelayUi.None
    }
    return TransportDelayUi(
        upQuality = delay.upQuality,
        downQuality = delay.downQuality,
        upBitsPerSecond = delay.upBitsPerSecond,
        downBitsPerSecond = delay.downBitsPerSecond,
        upQueueDelayMillis = delay.upQueueDelayMillis,
        downQueueDelayMillis = delay.downQueueDelayMillis,
        fallback = delay.fallback,
        noNetwork = delay.noNetwork,
    )
}

/** A connect view controller an [SdkConnectDevice] opened. */
internal class SdkConnectController(val controller: ConnectViewController) : ConnectController {
    override val connectionStatus: String? get() = controller.connectionStatus
    override val displayState: String? get() = controller.snapshot?.displayState
    override val grid: ConnectGrid? get() = controller.grid
    override val selectedLocation: ConnectLocation? get() = controller.selectedLocation
    override val postQuantumUnavailableLocationName: String?
        get() = controller.postQuantumUnavailable?.let { it.location?.name ?: "" }
    override val killSwitchNoticeVisible: Boolean get() = controller.killSwitchNoticeVisible
    override val systemStopNoticeVisible: Boolean get() = controller.systemStopNoticeVisible
    override val outOfBalanceUpgrade: Boolean
        get() = controller.snapshot?.let { snapshot ->
            snapshot.outOfBalance || snapshot.mainControl?.action == Sdk.ConnectMainActionUpgrade
        } ?: false

    override fun addGridListener(listener: () -> Unit): Sub =
        controller.addGridListener { listener() }

    override fun addConnectionStatusListener(listener: () -> Unit): Sub =
        controller.addConnectionStatusListener { listener() }

    override fun addSnapshotListener(listener: () -> Unit): Sub =
        controller.addSnapshotListener { listener() }

    override fun addSelectedLocationListener(listener: () -> Unit): Sub =
        controller.addSelectedLocationListener { listener() }

    override fun addPostQuantumUnavailableListener(listener: () -> Unit): Sub =
        controller.addPostQuantumUnavailableListener { listener() }

    override fun addKillSwitchNoticeListener(listener: () -> Unit): Sub =
        controller.addKillSwitchNoticeListener { listener() }

    override fun addSystemStopNoticeListener(listener: () -> Unit): Sub =
        controller.addSystemStopNoticeListener { listener() }

    override fun setVpnSystemStopped(stopped: Boolean) = controller.setVpnSystemStopped(stopped)

    override fun start() = controller.start()
    override fun stop() = controller.stop()

    override fun connect(location: ConnectLocation) = controller.connect(location)
    override fun connectBestAvailable() = controller.connectBestAvailable()
    override fun disconnect() = controller.disconnect()
    override fun excludedExitLocationsChanged() = controller.excludedExitLocationsChanged()
}
