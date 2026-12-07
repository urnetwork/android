package com.bringyour.network

import android.content.Context
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.HotspotProxyDeviceEvent
import com.bringyour.sdk.Sdk
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts "Device joined your proxy" for each device that joins this phone's
 * hotspot proxy while Notify when a device joins is on (sdk
 * PROXY-DEVICES.md). The app process runs the device and its proxy, so it is
 * the one process that posts on android. It follows DeviceManager's device for
 * the app's lifetime, whether or not a screen shows (HotspotProxyJoinNotifier),
 * and posts on the sdk's thread (HotspotProxyJoinNotification).
 */
@Singleton
class HotspotProxyJoinNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceManager: DeviceManager,
) {

    private val notifier = HotspotProxyJoinNotifier<DeviceLocal>(
        subscribe = { device, onEvent ->
            val sub = device.addHotspotProxyDeviceEventListener { event ->
                onEvent(hotspotProxyDeviceEventUi(event))
            }
            AutoCloseable { sub?.close() }
        },
        post = { notice -> HotspotProxyJoinNotification.post(context, notice) },
    )

    private var started = false

    /** Follows the device from now on. */
    @Synchronized
    fun start() {
        if (started) {
            return
        }
        started = true
        deviceManager.addDeviceChangeListener { device ->
            notifier.setDevice(device)
        }
    }
}

/** The sdk's event as the notifier reads it. Whether to post is notify alone: never the rejoin or the setting. */
internal fun hotspotProxyDeviceEventUi(event: HotspotProxyDeviceEvent): HotspotProxyDeviceEventUi {
    val device = event.device
    val deviceId = device?.deviceId.orEmpty()
    return HotspotProxyDeviceEventUi(
        joined = event.eventType == Sdk.HotspotProxyDeviceEventJoined,
        notify = event.notify,
        deviceId = deviceId,
        displayName = device?.displayName.orEmpty(),
        link = event.link.orEmpty().ifEmpty { Sdk.hotspotProxyDeviceLink(deviceId) },
        notificationTag = event.notificationTag.orEmpty().ifEmpty { Sdk.hotspotProxyDeviceNotificationTag(deviceId) },
    )
}
