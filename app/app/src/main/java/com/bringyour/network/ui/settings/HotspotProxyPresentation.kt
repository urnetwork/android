package com.bringyour.network.ui.settings

import java.util.concurrent.atomic.AtomicReference

/*
 * Everything the Hotspot proxy screen decides before it draws (sdk
 * PROXY-DEVICES.md, owner request 2026-12-05): the proxy's status and its
 * devices as plain values, which sections show and which actions work, the
 * count beside Connected devices, a row's connected time and rate, the device
 * a join notification's link put in focus and when it has been seen, the
 * device sheet with its Disconnect confirmation, the notify switch's
 * permission request, and which system screen turns blocked notifications
 * back on. The sdk decides the devices themselves (ProxyViewController);
 * HotspotProxyViewModel copies its getters into these values and runs the
 * actions, and HotspotProxyScreen draws them. Plain Kotlin, so the JVM tests
 * run it without the native sdk or Compose.
 */

/** What the screen shows of the proxy's status. available is false without a device. */
data class HotspotProxyUi(
    val available: Boolean = false,
    val enabled: Boolean = false,
    val listening: Boolean = false,
    val errorId: String = "",
    // the process that runs the proxy cannot be reached
    // (Sdk.HotspotProxyErrorNotRunning), so the device actions are dropped;
    // never on android, whose app runs the device
    val notRunning: Boolean = false,
    val username: String = "",
    val password: String = "",
    val endpoints: List<HotspotProxyEndpointUi> = emptyList(),
) {
    /**
     * The details another device needs, as proxy urls with the credentials:
     * the same text in every language, since tools read them.
     */
    val connectionDetails: String
        get() = endpoints.flatMap { listOf(it.httpProxyUrl, it.socksProxyUrl) }.joinToString("\n")
}

data class HotspotProxyEndpointUi(
    val interfaceName: String,
    val host: String,
    val httpPort: Long,
    val socksPort: Long,
    val httpProxyUrl: String,
    val socksProxyUrl: String,
)

/** A device using the proxy, as its row shows it (sdk HotspotProxyDevice). */
data class HotspotProxyDeviceUi(
    // opaque, passed back to the actions
    val deviceId: String,
    // the label, else the host name, else the address
    val displayName: String,
    // "" for none
    val label: String,
    // "" when the hotspot does not name it
    val hostName: String,
    val address: String,
    // unix ms when it joined, 0 for none
    val firstSeenTimeMillis: Long,
    // since it joined
    val bytesUp: Long,
    val bytesDown: Long,
    // bytes per second over the last second
    val rateUp: Long,
    val rateDown: Long,
)

/** A blocked address, as its row in Blocked devices shows it (sdk HotspotProxyBlockedDevice). */
data class HotspotProxyBlockedDeviceUi(
    // passed to AllowDevice
    val deviceId: String,
    val displayName: String,
    val address: String,
)

/** The controller's devices, usage and notify setting (sdk ProxyViewController). */
data class HotspotProxyDevicesUi(
    // in the order they joined
    val connected: List<HotspotProxyDeviceUi> = emptyList(),
    // oldest block first
    val blocked: List<HotspotProxyBlockedDeviceUi> = emptyList(),
    val deviceCount: Long = 0,
    val maxDeviceCount: Long = 0,
    // since the proxy was turned on
    val totalBytesUp: Long = 0,
    val totalBytesDown: Long = 0,
    val notifyOnJoin: Boolean = false,
    // the device a link opened the screen on, shown first and marked; "" for none
    val focusDeviceId: String = "",
    // the switch is on and the system blocks the notification: the warning shows
    val notificationsBlocked: Boolean = false,
)

/** Beside the Connected devices heading: the count, or "N of max devices" while full. */
sealed interface HotspotProxyDeviceCount {
    data class Plain(val count: Long) : HotspotProxyDeviceCount
    data class Full(val count: Long, val max: Long) : HotspotProxyDeviceCount
}

/** How long a device has been connected, in the provider_connected_duration_* units. */
sealed interface HotspotProxyConnectedTime {
    data object None : HotspotProxyConnectedTime
    data class Seconds(val seconds: Long) : HotspotProxyConnectedTime
    data class Minutes(val minutes: Long) : HotspotProxyConnectedTime
    data class HoursMinutes(val hours: Long, val minutes: Long) : HotspotProxyConnectedTime
}

/** What keeps the join notification from showing: nothing, the app's notifications, or its own channel. */
enum class HotspotProxyNotificationsBlock {
    None,
    // off for the app, or on Android 13 and later not permitted
    App,
    // the app's are on and the user turned the hotspot proxy's channel off
    Channel,
}

/** The system screen Notification settings opens. */
enum class HotspotProxyNotificationSettingsScreen {
    // the app's notification settings
    App,
    // the hotspot proxy channel's own settings
    Channel,
}

internal object HotspotProxyPresentation {

    private const val SECOND_MILLIS = 1_000L
    private const val MINUTE_MILLIS = 60 * SECOND_MILLIS
    private const val HOUR_MILLIS = 60 * MINUTE_MILLIS

    /** The device sections show while the proxy is on: off, it runs nothing. */
    fun devicesShown(status: HotspotProxyUi): Boolean = status.enabled

    /** Rename, Disconnect and Allow need a running proxy to apply them. */
    fun deviceActionsEnabled(status: HotspotProxyUi): Boolean = status.available && !status.notRunning

    /** The notify switch needs a device whose process has a proxy; a remote queues it while away. */
    fun notifySwitchEnabled(status: HotspotProxyUi): Boolean = status.available

    /** The app's notifications come first: with them off, the channel's setting shows nothing. */
    fun notificationsBlock(appNotificationsEnabled: Boolean, channelBlocked: Boolean): HotspotProxyNotificationsBlock =
        when {
            !appNotificationsEnabled -> HotspotProxyNotificationsBlock.App
            channelBlocked -> HotspotProxyNotificationsBlock.Channel
            else -> HotspotProxyNotificationsBlock.None
        }

    /** The channel's settings when only the channel is blocked, else the app's. */
    fun notificationSettingsScreen(block: HotspotProxyNotificationsBlock): HotspotProxyNotificationSettingsScreen =
        if (block == HotspotProxyNotificationsBlock.Channel) {
            HotspotProxyNotificationSettingsScreen.Channel
        } else {
            HotspotProxyNotificationSettingsScreen.App
        }

    fun blockedShown(devices: HotspotProxyDevicesUi): Boolean = devices.blocked.isNotEmpty()

    fun deviceCount(devices: HotspotProxyDevicesUi): HotspotProxyDeviceCount =
        if (0 < devices.maxDeviceCount && devices.maxDeviceCount <= devices.deviceCount) {
            HotspotProxyDeviceCount.Full(devices.deviceCount, devices.maxDeviceCount)
        } else {
            HotspotProxyDeviceCount.Plain(devices.deviceCount)
        }

    /** The current rate shows only while the device moves data. */
    fun rateShown(device: HotspotProxyDeviceUi): Boolean = 0 < device.rateUp || 0 < device.rateDown

    /** Seconds under a minute, minutes under an hour, then hours and minutes. A clock behind the join reads 0 s. */
    fun connectedTime(firstSeenTimeMillis: Long, nowMillis: Long): HotspotProxyConnectedTime {
        if (firstSeenTimeMillis <= 0) {
            return HotspotProxyConnectedTime.None
        }
        val elapsedMillis = maxOf(0L, nowMillis - firstSeenTimeMillis)
        return when {
            elapsedMillis < MINUTE_MILLIS -> HotspotProxyConnectedTime.Seconds(elapsedMillis / SECOND_MILLIS)
            elapsedMillis < HOUR_MILLIS -> HotspotProxyConnectedTime.Minutes(elapsedMillis / MINUTE_MILLIS)
            else -> HotspotProxyConnectedTime.HoursMinutes(
                elapsedMillis / HOUR_MILLIS,
                elapsedMillis % HOUR_MILLIS / MINUTE_MILLIS,
            )
        }
    }

    /**
     * When the rows' connected times next read differently: at the next second
     * while one shows seconds, else at the next minute of any; null with
     * nothing to show.
     */
    fun millisUntilConnectedTimesChange(connected: List<HotspotProxyDeviceUi>, nowMillis: Long): Long? =
        connected
            .filter { 0 < it.firstSeenTimeMillis }
            .minOfOrNull { device ->
                val elapsedMillis = maxOf(0L, nowMillis - device.firstSeenTimeMillis)
                val unitMillis = if (elapsedMillis < MINUTE_MILLIS) SECOND_MILLIS else MINUTE_MILLIS
                unitMillis - elapsedMillis % unitMillis
            }

    /** "↑ up ↓ down", each amount formatted. */
    fun upDown(up: Long, down: Long, format: (Long) -> String): String = "↑ ${format(up)} ↓ ${format(down)}"

    /** The device sheet's lines under its title: the address, and the host name when the title is not it. */
    fun sheetDetails(device: HotspotProxyDeviceUi): List<String> =
        listOfNotNull(
            device.address,
            device.hostName.takeIf { it.isNotEmpty() && it != device.displayName && it != device.address },
        )

    /** The name field's hint: what the device shows without a label. */
    fun labelPlaceholder(device: HotspotProxyDeviceUi): String = device.hostName.ifEmpty { device.address }

    fun isFocus(deviceId: String, focusDeviceId: String): Boolean =
        focusDeviceId.isNotEmpty() && deviceId == focusDeviceId

    /** The focus device first, the others in the controller's order. */
    fun <T> focusFirst(items: List<T>, focusDeviceId: String, deviceId: (T) -> String): List<T> {
        val focus = items.firstOrNull { isFocus(deviceId(it), focusDeviceId) } ?: return items
        return listOf(focus) + items.filter { it !== focus }
    }

    /** The focus device is in one of the lists: a device that left shows nowhere. */
    fun focusShown(devices: HotspotProxyDevicesUi): Boolean =
        devices.connected.any { isFocus(it.deviceId, devices.focusDeviceId) } ||
            devices.blocked.any { isFocus(it.deviceId, devices.focusDeviceId) }
}

/**
 * When the focus a link set (vc.GetFocusDeviceId) has been seen, so the screen
 * clears it (vc.SetFocusDeviceId("")): once the screen showed its device while
 * visible, it clears as the screen hides; a tap that opens the device's sheet
 * clears it at once. A focus that was never shown stays. Each method answers
 * whether to clear it now. Main thread only.
 */
internal class HotspotProxyFocusSeen {
    private var visible = false
    private var seen = false

    /** After each read of the controller. */
    fun devicesChanged(devices: HotspotProxyDevicesUi): Boolean {
        if (devices.focusDeviceId.isEmpty()) {
            seen = false
        } else if (visible && HotspotProxyPresentation.focusShown(devices)) {
            seen = true
        }
        return false
    }

    fun visibilityChanged(visible: Boolean, devices: HotspotProxyDevicesUi): Boolean {
        this.visible = visible
        if (visible) {
            return devicesChanged(devices)
        }
        val clear = seen
        seen = false
        return clear
    }

    fun deviceOpened(deviceId: String, devices: HotspotProxyDevicesUi): Boolean {
        if (!HotspotProxyPresentation.isFocus(deviceId, devices.focusDeviceId)) {
            return false
        }
        seen = false
        return true
    }
}

/**
 * A link to the devices screen (a join notification's tap, or any app's) on
 * its way from the activity that received it to the screen's controller,
 * which opens it (vc.OpenLink): the activity delivers it and asks the nav
 * host for the screen, and the screen's view model takes it as its controller
 * opens. A link only opens the screen and names a device; it never acts on
 * one. Safe for concurrent use.
 */
object HotspotProxyLinks {
    private val pending = AtomicReference<String?>(null)

    fun deliver(link: String) {
        pending.set(link)
    }

    /** The waiting link, taken once. */
    fun take(): String? = pending.getAndSet(null)
}

/** The device sheet: closed, a connected device's sheet, or the confirmation of its disconnect. */
sealed interface HotspotProxyDeviceSheet {
    data object Closed : HotspotProxyDeviceSheet

    // the device as its row showed it when tapped: the confirmation names it so
    data class Open(val device: HotspotProxyDeviceUi) : HotspotProxyDeviceSheet

    data class Confirming(val device: HotspotProxyDeviceUi) : HotspotProxyDeviceSheet
}

/** What a step of the sheet asks of the controller. */
sealed interface HotspotProxyDeviceAction {
    data object None : HotspotProxyDeviceAction
    data class Disconnect(val deviceId: String) : HotspotProxyDeviceAction
    data class SetLabel(val deviceId: String, val label: String) : HotspotProxyDeviceAction
}

data class HotspotProxyDeviceSheetStep(
    val sheet: HotspotProxyDeviceSheet,
    val action: HotspotProxyDeviceAction = HotspotProxyDeviceAction.None,
)

/**
 * The device sheet's flow: a row opens it while the device actions work;
 * Disconnect asks first, and only the confirmation disconnects, once; Cancel
 * on the confirmation returns to the sheet; Rename saves the label. A device
 * that leaves, or actions that stop working, close it.
 */
internal object HotspotProxyDeviceSheetFlow {

    fun opened(device: HotspotProxyDeviceUi, actionsEnabled: Boolean): HotspotProxyDeviceSheet =
        if (actionsEnabled) HotspotProxyDeviceSheet.Open(device) else HotspotProxyDeviceSheet.Closed

    fun disconnectTapped(sheet: HotspotProxyDeviceSheet): HotspotProxyDeviceSheet =
        if (sheet is HotspotProxyDeviceSheet.Open) HotspotProxyDeviceSheet.Confirming(sheet.device) else sheet

    fun disconnectCanceled(sheet: HotspotProxyDeviceSheet): HotspotProxyDeviceSheet =
        if (sheet is HotspotProxyDeviceSheet.Confirming) HotspotProxyDeviceSheet.Open(sheet.device) else sheet

    fun disconnectConfirmed(sheet: HotspotProxyDeviceSheet): HotspotProxyDeviceSheetStep =
        if (sheet is HotspotProxyDeviceSheet.Confirming) {
            HotspotProxyDeviceSheetStep(
                HotspotProxyDeviceSheet.Closed,
                HotspotProxyDeviceAction.Disconnect(sheet.device.deviceId),
            )
        } else {
            HotspotProxyDeviceSheetStep(sheet)
        }

    /** The sdk trims the label and cuts it to 64 characters; empty removes it. */
    fun renamed(sheet: HotspotProxyDeviceSheet, label: String): HotspotProxyDeviceSheetStep =
        if (sheet is HotspotProxyDeviceSheet.Open) {
            HotspotProxyDeviceSheetStep(
                HotspotProxyDeviceSheet.Closed,
                HotspotProxyDeviceAction.SetLabel(sheet.device.deviceId, label),
            )
        } else {
            HotspotProxyDeviceSheetStep(sheet)
        }

    fun dismissed(): HotspotProxyDeviceSheet = HotspotProxyDeviceSheet.Closed

    fun devicesChanged(
        sheet: HotspotProxyDeviceSheet,
        connected: List<HotspotProxyDeviceUi>,
        actionsEnabled: Boolean,
    ): HotspotProxyDeviceSheet {
        val deviceId = when (sheet) {
            HotspotProxyDeviceSheet.Closed -> return sheet
            is HotspotProxyDeviceSheet.Open -> sheet.device.deviceId
            is HotspotProxyDeviceSheet.Confirming -> sheet.device.deviceId
        }
        return if (actionsEnabled && connected.any { it.deviceId == deviceId }) {
            sheet
        } else {
            HotspotProxyDeviceSheet.Closed
        }
    }
}

/**
 * The notify switch: a tap writes the opposite of what it shows, and turning
 * it on asks for the notification permission where Android asks at run time
 * (13 and later) and it is not granted. The setting is written either way: a
 * denied permission only keeps the notification from showing.
 */
internal object HotspotProxyNotifyToggle {

    // Build.VERSION_CODES.TIRAMISU, when POST_NOTIFICATIONS became a runtime permission
    const val RUNTIME_PERMISSION_SDK_INT = 33

    data class Tap(val notifyOnJoin: Boolean, val askPermission: Boolean)

    fun tapped(on: Boolean, sdkInt: Int, permissionGranted: Boolean): Tap =
        Tap(
            notifyOnJoin = !on,
            askPermission = !on && RUNTIME_PERMISSION_SDK_INT <= sdkInt && !permissionGranted,
        )
}
