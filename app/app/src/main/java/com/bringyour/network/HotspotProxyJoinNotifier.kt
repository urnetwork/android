package com.bringyour.network

/** A join or leave of a device on the hotspot proxy, as the notification reads it (sdk HotspotProxyDeviceEvent). */
data class HotspotProxyDeviceEventUi(
    // Sdk.HotspotProxyDeviceEventJoined; false for a leave
    val joined: Boolean,
    // the notify setting at the moment of the join
    val notify: Boolean,
    // a device that was joined when the proxy last stopped or made new
    // credentials, joining again soon after: no notification
    val rejoin: Boolean,
    val deviceId: String,
    val displayName: String,
)

/** One join notification: tagged with the device's id, so a device that joins again replaces its own. */
data class HotspotProxyJoinNotice(
    val deviceId: String,
    // the device's name as the screen shows it
    val name: String,
)

/**
 * The join notification's half that follows the device (sdk PROXY-DEVICES.md:
 * on android the app process posts it, from a listener on its DeviceLocal).
 * One subscription to the current device's events: a new device closes the
 * old one's before it subscribes, and an event that a closed subscription
 * still delivers is dropped, so each join posts once. A join posts only with
 * the notify setting on; a rejoin (after New password or a restart of the
 * proxy) and a leave never do.
 *
 * Generic over the device so the JVM tests run it without the native sdk.
 * Safe for concurrent use: the device changes on DeviceManager's thread and
 * the events come on the sdk's. [subscribe] and [post] are called outside the
 * lock, [post] on the event's thread.
 */
internal class HotspotProxyJoinNotifier<D : Any>(
    private val subscribe: (device: D, onEvent: (HotspotProxyDeviceEventUi) -> Unit) -> AutoCloseable,
    private val post: (HotspotProxyJoinNotice) -> Unit,
) {

    companion object {
        /** The notice for an event, null for one that posts nothing. */
        fun noticeFor(event: HotspotProxyDeviceEventUi): HotspotProxyJoinNotice? {
            if (!event.joined || event.rejoin || !event.notify || event.deviceId.isEmpty()) {
                return null
            }
            return HotspotProxyJoinNotice(
                deviceId = event.deviceId,
                // the sdk's name is never empty; the id is the address
                name = event.displayName.ifEmpty { event.deviceId },
            )
        }
    }

    private val stateLock = Any()
    private var device: D? = null
    private var subscription: AutoCloseable? = null
    // moves with each device, so a former device's events are dropped
    private var generation = 0L

    /** Follows [next]: closes the former device's subscription and subscribes to its events. */
    fun setDevice(next: D?) {
        var previous: AutoCloseable? = null
        var nextGeneration = 0L
        synchronized(stateLock) {
            if (next === device) {
                return
            }
            device = next
            generation += 1
            nextGeneration = generation
            previous = subscription
            subscription = null
        }
        previous?.let { runCatching { it.close() } }
        if (next == null) {
            return
        }
        val nextSubscription = subscribe(next) { event -> onEvent(nextGeneration, event) }
        val superseded = synchronized(stateLock) {
            if (generation == nextGeneration) {
                subscription = nextSubscription
                false
            } else {
                true
            }
        }
        // a newer device came while this one subscribed
        if (superseded) {
            runCatching { nextSubscription.close() }
        }
    }

    /** Stops following any device. */
    fun close() {
        setDevice(null)
    }

    private fun onEvent(eventGeneration: Long, event: HotspotProxyDeviceEventUi) {
        val notice = noticeFor(event) ?: return
        val current = synchronized(stateLock) { generation == eventGeneration }
        if (current) {
            post(notice)
        }
    }
}
