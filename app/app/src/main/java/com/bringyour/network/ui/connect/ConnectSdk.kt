package com.bringyour.network.ui.connect

import com.bringyour.network.TransportDelayUi
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.ConnectPillStackSnapshot
import com.bringyour.sdk.ConnectPillStackViewController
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

    /**
     * Opens the connect screen's pill stack controller on [controller], a
     * connect view controller this device opened, whose status and notices
     * it follows. None by default, for a fake with no stack.
     */
    fun openConnectPillStackViewController(controller: ConnectController): ConnectPillStack? = null

    /** Closes a pill stack controller this device opened, before its connect view controller. */
    fun closeConnectPillStackViewController(pillStack: ConnectPillStack) {}
}

/**
 * The sdk's connect pill stack view controller (ConnectPillStackViewController,
 * owner 2026-12-21): which pills the connect screen's top end shows, and the
 * mode pill's switch with its toast. The sdk decides all of it; the app tells
 * it the platform and the plan, and draws its snapshot (ConnectPillStack).
 */
internal interface ConnectPillStack {
    /** Read off the main thread: a call over JNI for each field of each pill. */
    val snapshot: ConnectPillStackUi

    /**
     * Reports each change of the snapshot, on the thread that made it: the
     * main thread's own for a plan or a platform it sets.
     */
    fun addListener(listener: () -> Unit): Sub

    /** A Sdk.SplitPlatform* value, once. */
    fun setPlatform(platform: String)

    /** The plan is Pro, at each change; false while it is not known. */
    fun setAccountPro(pro: Boolean)

    /**
     * A tap on the mode pill: the window type to apply through the connect
     * drawer (Sdk.WindowTypeSpeed or Sdk.WindowTypeAuto), "" for none. The sdk
     * shows the toast and never writes the profile itself.
     */
    fun toggleMode(): String
}

/**
 * One pill of the sdk's stack (ConnectPill) as plain data. The keys are
 * localization key ids ([connectPillStringId]), the icons Sdk.ConnectPillIcon*
 * values, the kind and tone Sdk.ConnectPillKind* and Sdk.ConnectPillTone*.
 */
internal data class ConnectPillUi(
    val kind: String,
    val visible: Boolean,
    val labelKey: String,
    // "" for no tag
    val tagKey: String,
    val iconId: String,
    val trailingIconId: String,
    val accessibilityLabelKey: String,
    val tappable: Boolean,
    val tone: String,
)

/**
 * The sdk's pill stack snapshot (ConnectPillStackSnapshot) as plain data: the
 * pills in stack order, the hidden ones too, and the toast to show now ("" for
 * none), a new [toastId] for each toast. A later [version] for each change of
 * the controller that made it.
 */
internal data class ConnectPillStackUi(
    val version: Long,
    val pills: List<ConnectPillUi>,
    val toastKey: String,
    val toastId: Long,
) {
    companion object {
        /** No controller: no pill and no toast. */
        val None = ConnectPillStackUi(version = 0L, pills = listOf(), toastKey = "", toastId = 0L)
    }
}

/** The sdk's snapshot as plain data, read whole once; none reads as [ConnectPillStackUi.None]. */
internal fun connectPillStackUi(snapshot: ConnectPillStackSnapshot?): ConnectPillStackUi {
    if (snapshot == null) {
        return ConnectPillStackUi.None
    }
    val pills = mutableListOf<ConnectPillUi>()
    snapshot.pills?.let { list ->
        for (i in 0 until list.len()) {
            val pill = list.get(i) ?: continue
            pills.add(
                ConnectPillUi(
                    kind = pill.kind.orEmpty(),
                    visible = pill.visible,
                    labelKey = pill.labelKey.orEmpty(),
                    tagKey = pill.tagKey.orEmpty(),
                    iconId = pill.iconId.orEmpty(),
                    trailingIconId = pill.trailingIconId.orEmpty(),
                    accessibilityLabelKey = pill.accessibilityLabelKey.orEmpty(),
                    tappable = pill.tappable,
                    tone = pill.tone.orEmpty(),
                )
            )
        }
    }
    return ConnectPillStackUi(
        version = snapshot.version,
        pills = pills,
        toastKey = snapshot.toastKey.orEmpty(),
        toastId = snapshot.toastId,
    )
}

/** A pill stack controller an [SdkConnectDevice] opened. */
internal class SdkConnectPillStack(val controller: ConnectPillStackViewController) : ConnectPillStack {
    override val snapshot: ConnectPillStackUi get() = connectPillStackUi(controller.snapshot)

    override fun addListener(listener: () -> Unit): Sub = controller.addListener { listener() }

    override fun setPlatform(platform: String) = controller.setPlatform(platform)
    override fun setAccountPro(pro: Boolean) = controller.setAccountPro(pro)
    override fun toggleMode(): String = controller.toggleMode().orEmpty()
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
    /**
     * The grid as plain data. Read off the main thread: a call over JNI for
     * each field of each provider in the window.
     */
    val grid: ConnectGridUi
    val selectedLocation: SelectedLocationUi?
    /**
     * The selected location's name while the sdk's no post-quantum exits
     * notice holds (ConnectViewController.getPostQuantumUnavailable), null
     * otherwise.
     */
    val postQuantumUnavailableLocationName: String?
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

    /**
     * The app's system stop (MainApplication.vpnSystemStop), which the sdk's
     * notices read (the pill stack's kill switch and system stop pills): it
     * shows the system stop notice and hides the kill switch notice. Nothing
     * by default, for a fake with no notices.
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

    override fun openConnectPillStackViewController(controller: ConnectController): ConnectPillStack =
        SdkConnectPillStack(device.openConnectPillStackViewController((controller as SdkConnectController).controller))

    override fun closeConnectPillStackViewController(pillStack: ConnectPillStack) {
        device.closeConnectPillStackViewController((pillStack as SdkConnectPillStack).controller)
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
    override val grid: ConnectGridUi get() = connectGridUi(controller.grid)
    override val selectedLocation: SelectedLocationUi? get() = selectedLocationUi(controller.selectedLocation)
    override val postQuantumUnavailableLocationName: String?
        get() = controller.postQuantumUnavailable?.let { it.location?.name ?: "" }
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

    override fun setVpnSystemStopped(stopped: Boolean) = controller.setVpnSystemStopped(stopped)

    override fun start() = controller.start()
    override fun stop() = controller.stop()

    override fun connect(location: ConnectLocation) = controller.connect(location)
    override fun connectBestAvailable() = controller.connectBestAvailable()
    override fun disconnect() = controller.disconnect()
    override fun excludedExitLocationsChanged() = controller.excludedExitLocationsChanged()
}
