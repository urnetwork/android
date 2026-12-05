package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The join notification's follower (HotspotProxyJoinNotifier; sdk
 * PROXY-DEVICES.md): one notification exactly for each join whose notify is
 * true, with the event's tag and link and naming the device; none for a leave
 * or a join the sdk answers notify false for (the setting off, or a rejoin,
 * which the app never decides itself); one subscription per device, the former
 * device's closed, and nothing posted from a subscription that a newer device
 * replaced.
 */
class HotspotProxyJoinNotifierTest {

    /** A device whose subscriptions the test drives. */
    private class FakeDevice(val name: String) {
        val subscriptions = mutableListOf<FakeSubscription>()

        fun emit(event: HotspotProxyDeviceEventUi) {
            subscriptions.filter { !it.closed }.forEach { it.onEvent(event) }
        }

        /** Delivers to every subscription, closed ones too: a callback already under way as the sub closes. */
        fun emitToAll(event: HotspotProxyDeviceEventUi) {
            subscriptions.forEach { it.onEvent(event) }
        }
    }

    private class FakeSubscription(val onEvent: (HotspotProxyDeviceEventUi) -> Unit) : AutoCloseable {
        var closed = false
        override fun close() {
            closed = true
        }
    }

    private val posted = mutableListOf<HotspotProxyJoinNotice>()
    // runs inside a subscribe, before it returns
    private var duringSubscribe: (() -> Unit)? = null

    private val notifier = HotspotProxyJoinNotifier<FakeDevice>(
        subscribe = { device, onEvent ->
            val subscription = FakeSubscription(onEvent)
            device.subscriptions.add(subscription)
            duringSubscribe?.let {
                duringSubscribe = null
                it()
            }
            subscription
        },
        post = { posted.add(it) },
    )

    // the sdk's shapes (Sdk.hotspotProxyDeviceLink, hotspotProxyDeviceNotificationTag)
    private fun link(deviceId: String) = "urnetwork://hotspot-proxy/devices?device_id=$deviceId"
    private fun tag(deviceId: String) = "hotspot-proxy-device:$deviceId"

    private fun joined(deviceId: String, displayName: String = deviceId, notify: Boolean = true) =
        HotspotProxyDeviceEventUi(
            joined = true,
            notify = notify,
            deviceId = deviceId,
            displayName = displayName,
            link = link(deviceId),
            notificationTag = tag(deviceId),
        )

    private fun left(deviceId: String) =
        HotspotProxyDeviceEventUi(
            joined = false,
            notify = true,
            deviceId = deviceId,
            displayName = deviceId,
            link = link(deviceId),
            notificationTag = tag(deviceId),
        )

    @Test
    fun aJoinWhoseNotifyIsTruePostsOneNotificationWithItsTagAndLink() {
        val phone = FakeDevice("phone")
        notifier.setDevice(phone)
        phone.emit(joined("192.0.2.20", "laptop-example"))
        assertEquals(
            listOf(
                HotspotProxyJoinNotice(
                    tag = "hotspot-proxy-device:192.0.2.20",
                    name = "laptop-example",
                    link = "urnetwork://hotspot-proxy/devices?device_id=192.0.2.20",
                ),
            ),
            posted,
        )
    }

    /**
     * Notify is the sdk's whole answer: false with the setting off, and false
     * for a rejoin after New password or a restart of the proxy, which the app
     * never judges itself; true posts.
     */
    @Test
    fun aLeaveOrAJoinWhoseNotifyIsFalsePostsNothing() {
        val phone = FakeDevice("phone")
        notifier.setDevice(phone)
        phone.emit(left("192.0.2.20"))
        phone.emit(joined("192.0.2.21", notify = false))
        assertTrue(posted.isEmpty())
        assertNull(HotspotProxyJoinNotifier.noticeFor(left("192.0.2.20")))
        assertNull(HotspotProxyJoinNotifier.noticeFor(joined("192.0.2.21", notify = false)))
        // a device the sdk names by its address alone still posts
        phone.emit(joined("192.0.2.22", displayName = ""))
        assertEquals(listOf("hotspot-proxy-device:192.0.2.22"), posted.map { it.tag })
    }

    @Test
    fun eachJoinPostsOnceAndAJoinAgainReusesTheDevicesTag() {
        val phone = FakeDevice("phone")
        notifier.setDevice(phone)
        phone.emit(joined("192.0.2.20"))
        phone.emit(left("192.0.2.20"))
        phone.emit(joined("192.0.2.20"))
        phone.emit(joined("192.0.2.21"))
        assertEquals(
            listOf("hotspot-proxy-device:192.0.2.20", "hotspot-proxy-device:192.0.2.20", "hotspot-proxy-device:192.0.2.21"),
            posted.map { it.tag },
        )
    }

    @Test
    fun theSameDeviceAgainKeepsOneSubscription() {
        val phone = FakeDevice("phone")
        notifier.setDevice(phone)
        // DeviceManager delivers its device to each new listener, and again on a republish
        notifier.setDevice(phone)
        assertEquals(1, phone.subscriptions.size)
        phone.emit(joined("192.0.2.20"))
        assertEquals(1, posted.size)
    }

    @Test
    fun aNewDeviceClosesTheFormerOnesSubscription() {
        val first = FakeDevice("first")
        val second = FakeDevice("second")
        notifier.setDevice(first)
        notifier.setDevice(second)
        assertTrue(first.subscriptions.single().closed)
        assertFalse(second.subscriptions.single().closed)
        // a callback the former device already had under way posts nothing
        first.emitToAll(joined("192.0.2.20"))
        assertTrue(posted.isEmpty())
        second.emit(joined("192.0.2.21"))
        assertEquals(listOf("192.0.2.21"), posted.map { it.name })
    }

    @Test
    fun noDeviceClosesTheSubscription() {
        val phone = FakeDevice("phone")
        notifier.setDevice(phone)
        notifier.close()
        assertTrue(phone.subscriptions.single().closed)
        phone.emitToAll(joined("192.0.2.20"))
        assertTrue(posted.isEmpty())
    }

    @Test
    fun aDeviceReplacedWhileItSubscribesKeepsNoSubscription() {
        val first = FakeDevice("first")
        val second = FakeDevice("second")
        // the next device comes while the first one's subscribe runs
        duringSubscribe = { notifier.setDevice(second) }
        notifier.setDevice(first)
        assertTrue(first.subscriptions.single().closed)
        assertFalse(second.subscriptions.single().closed)
        first.emitToAll(joined("192.0.2.20"))
        second.emit(joined("192.0.2.21"))
        assertEquals(listOf("192.0.2.21"), posted.map { it.name })
    }

    @Test
    fun aNamelessDeviceIsNamedByItsAddress() {
        assertEquals(
            HotspotProxyJoinNotice(
                tag = "hotspot-proxy-device:192.0.2.20",
                name = "192.0.2.20",
                link = "urnetwork://hotspot-proxy/devices?device_id=192.0.2.20",
            ),
            HotspotProxyJoinNotifier.noticeFor(joined("192.0.2.20", displayName = "")),
        )
    }
}
