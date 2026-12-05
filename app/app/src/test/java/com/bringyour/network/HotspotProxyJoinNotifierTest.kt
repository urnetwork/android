package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The join notification's follower (HotspotProxyJoinNotifier; sdk
 * PROXY-DEVICES.md): one notification per join with the notify setting on,
 * tagged with the device's id and naming it; none for a leave, a rejoin or
 * with the setting off; one subscription per device, the former device's
 * closed, and nothing posted from a subscription that a newer device replaced.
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

    private fun joined(deviceId: String, displayName: String = deviceId, notify: Boolean = true, rejoin: Boolean = false) =
        HotspotProxyDeviceEventUi(
            joined = true,
            notify = notify,
            rejoin = rejoin,
            deviceId = deviceId,
            displayName = displayName,
        )

    private fun left(deviceId: String) =
        HotspotProxyDeviceEventUi(joined = false, notify = true, rejoin = false, deviceId = deviceId, displayName = deviceId)

    @Test
    fun aJoinWithTheSettingOnPostsOneNotificationNamingTheDevice() {
        val phone = FakeDevice("phone")
        notifier.setDevice(phone)
        phone.emit(joined("192.0.2.20", "laptop-example"))
        assertEquals(listOf(HotspotProxyJoinNotice(deviceId = "192.0.2.20", name = "laptop-example")), posted)
    }

    @Test
    fun aLeaveOrTheSettingOffPostsNothing() {
        val phone = FakeDevice("phone")
        notifier.setDevice(phone)
        phone.emit(left("192.0.2.20"))
        phone.emit(joined("192.0.2.21", notify = false))
        phone.emit(joined(""))
        assertTrue(posted.isEmpty())
        assertNull(HotspotProxyJoinNotifier.noticeFor(left("192.0.2.20")))
        assertNull(HotspotProxyJoinNotifier.noticeFor(joined("192.0.2.21", notify = false)))
    }

    /**
     * The devices that were joined when the proxy stopped or made new
     * credentials join again as it comes back: the sdk tells those joins as
     * rejoins, which post nothing, with the setting on too.
     */
    @Test
    fun aRejoinPostsNothing() {
        val phone = FakeDevice("phone")
        notifier.setDevice(phone)
        phone.emit(joined("192.0.2.20", rejoin = true))
        phone.emit(joined("192.0.2.21", notify = false, rejoin = true))
        assertTrue(posted.isEmpty())
        assertNull(HotspotProxyJoinNotifier.noticeFor(joined("192.0.2.20", rejoin = true)))
        // a later join of the same device, after it left, is a join again
        phone.emit(left("192.0.2.20"))
        phone.emit(joined("192.0.2.20"))
        assertEquals(listOf("192.0.2.20"), posted.map { it.deviceId })
    }

    @Test
    fun eachJoinPostsOnceAndAJoinAgainReusesTheDevicesTag() {
        val phone = FakeDevice("phone")
        notifier.setDevice(phone)
        phone.emit(joined("192.0.2.20"))
        phone.emit(left("192.0.2.20"))
        phone.emit(joined("192.0.2.20"))
        phone.emit(joined("192.0.2.21"))
        assertEquals(listOf("192.0.2.20", "192.0.2.20", "192.0.2.21"), posted.map { it.deviceId })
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
        assertEquals(listOf("192.0.2.21"), posted.map { it.deviceId })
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
        assertEquals(listOf("192.0.2.21"), posted.map { it.deviceId })
    }

    @Test
    fun aNamelessDeviceIsNamedByItsAddress() {
        assertEquals(
            HotspotProxyJoinNotice(deviceId = "192.0.2.20", name = "192.0.2.20"),
            HotspotProxyJoinNotifier.noticeFor(joined("192.0.2.20", displayName = "")),
        )
    }
}
