package com.bringyour.network.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the Hotspot proxy screen shows of its devices (HotspotProxyPresentation;
 * sdk PROXY-DEVICES.md): the device sections only while the proxy is on, the
 * count beside Connected devices and "N of max" while full, a row's connected
 * time and its rate only while it moves data, the blocked list only when not
 * empty, which actions work, the notify switch's permission request, which
 * system screen turns blocked notifications back on, and the device a link
 * opened the screen on: first, and cleared once seen.
 * Documentation addresses (RFC 5737) and synthetic names only.
 */
class HotspotProxyPresentationTest {

    private fun device(
        deviceId: String = "192.0.2.20",
        displayName: String = deviceId,
        label: String = "",
        hostName: String = "",
        firstSeenTimeMillis: Long = 0,
        rateUp: Long = 0,
        rateDown: Long = 0,
    ) = HotspotProxyDeviceUi(
        deviceId = deviceId,
        displayName = displayName,
        label = label,
        hostName = hostName,
        address = deviceId,
        firstSeenTimeMillis = firstSeenTimeMillis,
        bytesUp = 0,
        bytesDown = 0,
        rateUp = rateUp,
        rateDown = rateDown,
    )

    private val on = HotspotProxyUi(available = true, enabled = true, listening = true)

    @Test
    fun theDeviceSectionsShowOnlyWhileTheProxyIsOn() {
        assertTrue(HotspotProxyPresentation.devicesShown(on))
        assertFalse(HotspotProxyPresentation.devicesShown(on.copy(enabled = false)))
        // with no device the switch is off
        assertFalse(HotspotProxyPresentation.devicesShown(HotspotProxyUi()))
    }

    @Test
    fun theDeviceActionsNeedARunningProxy() {
        assertTrue(HotspotProxyPresentation.deviceActionsEnabled(on))
        assertFalse(HotspotProxyPresentation.deviceActionsEnabled(on.copy(available = false)))
        // a remote drops Disconnect, Allow and a label while its device process is away
        assertFalse(HotspotProxyPresentation.deviceActionsEnabled(on.copy(notRunning = true)))
    }

    @Test
    fun theNotifySwitchWorksWheneverAProxyAnswers() {
        assertTrue(HotspotProxyPresentation.notifySwitchEnabled(on))
        // the remote queues the setting for the next sync
        assertTrue(HotspotProxyPresentation.notifySwitchEnabled(on.copy(notRunning = true)))
        assertFalse(HotspotProxyPresentation.notifySwitchEnabled(on.copy(available = false)))
    }

    @Test
    fun theCountReadsFullOnlyAtTheLimit() {
        val devices = HotspotProxyDevicesUi(deviceCount = 3, maxDeviceCount = 64)
        assertEquals(HotspotProxyDeviceCount.Plain(3), HotspotProxyPresentation.deviceCount(devices))
        assertEquals(
            HotspotProxyDeviceCount.Plain(63),
            HotspotProxyPresentation.deviceCount(devices.copy(deviceCount = 63)),
        )
        assertEquals(
            HotspotProxyDeviceCount.Full(64, 64),
            HotspotProxyPresentation.deviceCount(devices.copy(deviceCount = 64)),
        )
        assertEquals(
            HotspotProxyDeviceCount.Plain(0),
            HotspotProxyPresentation.deviceCount(HotspotProxyDevicesUi()),
        )
        // no limit answered: never full
        assertEquals(
            HotspotProxyDeviceCount.Plain(5),
            HotspotProxyPresentation.deviceCount(devices.copy(deviceCount = 5, maxDeviceCount = 0)),
        )
    }

    @Test
    fun theRateShowsWhileTheDeviceMovesData() {
        assertFalse(HotspotProxyPresentation.rateShown(device()))
        assertTrue(HotspotProxyPresentation.rateShown(device(rateUp = 1)))
        assertTrue(HotspotProxyPresentation.rateShown(device(rateDown = 2_048)))
    }

    @Test
    fun theBlockedSectionShowsWhenNotEmpty() {
        assertFalse(HotspotProxyPresentation.blockedShown(HotspotProxyDevicesUi()))
        assertTrue(
            HotspotProxyPresentation.blockedShown(
                HotspotProxyDevicesUi(
                    blocked = listOf(HotspotProxyBlockedDeviceUi("192.0.2.30", "192.0.2.30", "192.0.2.30")),
                )
            )
        )
    }

    @Test
    fun theConnectedTimeReadsInSecondsMinutesThenHours() {
        val joined = 1_000_000_000_000L
        fun at(elapsedMillis: Long) = HotspotProxyPresentation.connectedTime(joined, joined + elapsedMillis)
        assertEquals(HotspotProxyConnectedTime.Seconds(0), at(0))
        assertEquals(HotspotProxyConnectedTime.Seconds(59), at(59_999))
        assertEquals(HotspotProxyConnectedTime.Minutes(1), at(60_000))
        assertEquals(HotspotProxyConnectedTime.Minutes(59), at(3_599_999))
        assertEquals(HotspotProxyConnectedTime.HoursMinutes(1, 0), at(3_600_000))
        assertEquals(HotspotProxyConnectedTime.HoursMinutes(2, 5), at(2 * 3_600_000L + 5 * 60_000 + 59_000))
        assertEquals(HotspotProxyConnectedTime.HoursMinutes(50, 0), at(50 * 3_600_000L))
        // a clock behind the join reads as just joined
        assertEquals(HotspotProxyConnectedTime.Seconds(0), at(-5_000))
        assertEquals(HotspotProxyConnectedTime.None, HotspotProxyPresentation.connectedTime(0, joined))
    }

    @Test
    fun theClockTicksWhenARowWouldReadDifferently() {
        val now = 1_000_000_000_000L
        // 12.3 s: the next second
        assertEquals(
            700L,
            HotspotProxyPresentation.millisUntilConnectedTimesChange(listOf(device(firstSeenTimeMillis = now - 12_300)), now),
        )
        // 3 m 20 s: the next minute
        assertEquals(
            40_000L,
            HotspotProxyPresentation.millisUntilConnectedTimesChange(listOf(device(firstSeenTimeMillis = now - 200_000)), now),
        )
        // the soonest of them
        assertEquals(
            700L,
            HotspotProxyPresentation.millisUntilConnectedTimesChange(
                listOf(
                    device(deviceId = "192.0.2.21", firstSeenTimeMillis = now - 200_000),
                    device(deviceId = "192.0.2.22", firstSeenTimeMillis = now - 12_300),
                ),
                now,
            ),
        )
        assertNull(HotspotProxyPresentation.millisUntilConnectedTimesChange(listOf(device()), now))
        assertNull(HotspotProxyPresentation.millisUntilConnectedTimesChange(emptyList(), now))
    }

    @Test
    fun usageReadsUpThenDown() {
        assertEquals(
            "↑ 10 B ↓ 20 B",
            HotspotProxyPresentation.upDown(10, 20) { "$it B" },
        )
    }

    @Test
    fun theSheetNamesTheAddressAndAHostNameTheTitleIsNot() {
        assertEquals(listOf("192.0.2.20"), HotspotProxyPresentation.sheetDetails(device()))
        // no label: the title is the host name already
        assertEquals(
            listOf("192.0.2.20"),
            HotspotProxyPresentation.sheetDetails(device(displayName = "laptop-example", hostName = "laptop-example")),
        )
        // a label: the host name too
        assertEquals(
            listOf("192.0.2.20", "laptop-example"),
            HotspotProxyPresentation.sheetDetails(
                device(displayName = "Work laptop", label = "Work laptop", hostName = "laptop-example")
            ),
        )
    }

    @Test
    fun theNameFieldHintsWhatTheDeviceShowsWithoutALabel() {
        assertEquals("192.0.2.20", HotspotProxyPresentation.labelPlaceholder(device()))
        assertEquals("laptop-example", HotspotProxyPresentation.labelPlaceholder(device(hostName = "laptop-example")))
    }

    @Test
    fun turningTheNotifySwitchOnAsksForThePermissionWhereAndroidAsks() {
        // Android 13 and later, not granted: asks, and writes the setting
        assertEquals(
            HotspotProxyNotifyToggle.Tap(notifyOnJoin = true, askPermission = true),
            HotspotProxyNotifyToggle.tapped(on = false, sdkInt = 33, permissionGranted = false),
        )
        assertEquals(
            HotspotProxyNotifyToggle.Tap(notifyOnJoin = true, askPermission = false),
            HotspotProxyNotifyToggle.tapped(on = false, sdkInt = 36, permissionGranted = true),
        )
        // before 13 the permission is granted at install
        assertEquals(
            HotspotProxyNotifyToggle.Tap(notifyOnJoin = true, askPermission = false),
            HotspotProxyNotifyToggle.tapped(on = false, sdkInt = 32, permissionGranted = false),
        )
        // turning it off never asks
        assertEquals(
            HotspotProxyNotifyToggle.Tap(notifyOnJoin = false, askPermission = false),
            HotspotProxyNotifyToggle.tapped(on = true, sdkInt = 36, permissionGranted = false),
        )
    }

    @Test
    fun theAppsNotificationsBlockBeforeTheChannel() {
        assertEquals(
            HotspotProxyNotificationsBlock.None,
            HotspotProxyPresentation.notificationsBlock(appNotificationsEnabled = true, channelBlocked = false),
        )
        // off for the app, or not permitted on Android 13 and later
        assertEquals(
            HotspotProxyNotificationsBlock.App,
            HotspotProxyPresentation.notificationsBlock(appNotificationsEnabled = false, channelBlocked = false),
        )
        assertEquals(
            HotspotProxyNotificationsBlock.Channel,
            HotspotProxyPresentation.notificationsBlock(appNotificationsEnabled = true, channelBlocked = true),
        )
        // with both off the app's are what shows nothing
        assertEquals(
            HotspotProxyNotificationsBlock.App,
            HotspotProxyPresentation.notificationsBlock(appNotificationsEnabled = false, channelBlocked = true),
        )
    }

    @Test
    fun notificationSettingsOpensTheChannelOnlyWhenOnlyItIsBlocked() {
        assertEquals(
            HotspotProxyNotificationSettingsScreen.Channel,
            HotspotProxyPresentation.notificationSettingsScreen(HotspotProxyNotificationsBlock.Channel),
        )
        assertEquals(
            HotspotProxyNotificationSettingsScreen.App,
            HotspotProxyPresentation.notificationSettingsScreen(HotspotProxyNotificationsBlock.App),
        )
        // the button shows only while blocked; the app's screen holds the channel's too
        assertEquals(
            HotspotProxyNotificationSettingsScreen.App,
            HotspotProxyPresentation.notificationSettingsScreen(HotspotProxyNotificationsBlock.None),
        )
    }

    @Test
    fun theConnectionDetailsAreEveryProxyUrlALine() {
        val status = on.copy(
            endpoints = listOf(
                HotspotProxyEndpointUi(
                    interfaceName = "wlan1",
                    host = "192.0.2.1",
                    httpPort = 8080,
                    socksPort = 1080,
                    httpProxyUrl = "http://u:p@192.0.2.1:8080",
                    socksProxyUrl = "socks5h://u:p@192.0.2.1:1080",
                ),
            ),
        )
        assertEquals("http://u:p@192.0.2.1:8080\nsocks5h://u:p@192.0.2.1:1080", status.connectionDetails)
    }

    private fun blocked(deviceId: String) = HotspotProxyBlockedDeviceUi(deviceId, deviceId, deviceId)

    private val focused = HotspotProxyDevicesUi(
        connected = listOf(device("192.0.2.20"), device("192.0.2.21"), device("192.0.2.22")),
        blocked = listOf(blocked("192.0.2.30"), blocked("192.0.2.31")),
        focusDeviceId = "192.0.2.22",
    )

    @Test
    fun theFocusDeviceComesFirstAndTheRestKeepTheirOrder() {
        val id = { device: HotspotProxyDeviceUi -> device.deviceId }
        assertEquals(
            listOf("192.0.2.22", "192.0.2.20", "192.0.2.21"),
            HotspotProxyPresentation.focusFirst(focused.connected, focused.focusDeviceId, id).map(id),
        )
        // a blocked device can be the focus too
        assertEquals(
            listOf("192.0.2.31", "192.0.2.30"),
            HotspotProxyPresentation.focusFirst(focused.blocked, "192.0.2.31") { it.deviceId }.map { it.deviceId },
        )
        // none, or a device that left: the controller's order
        assertEquals(focused.connected, HotspotProxyPresentation.focusFirst(focused.connected, "", id))
        assertEquals(focused.connected, HotspotProxyPresentation.focusFirst(focused.connected, "192.0.2.99", id))
        assertTrue(HotspotProxyPresentation.isFocus("192.0.2.22", "192.0.2.22"))
        assertFalse(HotspotProxyPresentation.isFocus("192.0.2.20", "192.0.2.22"))
        assertFalse(HotspotProxyPresentation.isFocus("", ""))
    }

    @Test
    fun theFocusIsShownWhileItsDeviceIsInAList() {
        assertTrue(HotspotProxyPresentation.focusShown(focused))
        assertTrue(HotspotProxyPresentation.focusShown(focused.copy(focusDeviceId = "192.0.2.30")))
        assertFalse(HotspotProxyPresentation.focusShown(focused.copy(focusDeviceId = "192.0.2.99")))
        assertFalse(HotspotProxyPresentation.focusShown(focused.copy(focusDeviceId = "")))
    }

    @Test
    fun aFocusSeenOnTheVisibleScreenClearsAsTheScreenHides() {
        val seen = HotspotProxyFocusSeen()
        // the link opened the screen: it shows, then the controller names the focus
        assertFalse(seen.visibilityChanged(true, HotspotProxyDevicesUi()))
        assertFalse(seen.devicesChanged(focused))
        assertTrue(seen.visibilityChanged(false, focused))
        // cleared once
        assertFalse(seen.visibilityChanged(true, focused.copy(focusDeviceId = "")))
        assertFalse(seen.visibilityChanged(false, focused.copy(focusDeviceId = "")))
    }

    @Test
    fun aFocusNeverShownStays() {
        val seen = HotspotProxyFocusSeen()
        // read while the screen was hidden
        assertFalse(seen.devicesChanged(focused))
        assertFalse(seen.visibilityChanged(false, focused))
        // its device left before the screen showed it
        val left = focused.copy(focusDeviceId = "192.0.2.99")
        assertFalse(seen.visibilityChanged(true, left))
        assertFalse(seen.visibilityChanged(false, left))
        // shown as the screen comes back
        assertFalse(seen.visibilityChanged(true, focused))
        assertTrue(seen.visibilityChanged(false, focused))
    }

    @Test
    fun openingTheFocusDevicesSheetClearsItAtOnce() {
        val seen = HotspotProxyFocusSeen()
        assertFalse(seen.visibilityChanged(true, focused))
        assertFalse(seen.deviceOpened("192.0.2.20", focused))
        assertTrue(seen.deviceOpened("192.0.2.22", focused))
        // nothing left to clear as the screen hides
        assertFalse(seen.visibilityChanged(false, focused.copy(focusDeviceId = "")))
    }

    @Test
    fun aLinkIsTakenOnceAndTheNewestWins() {
        assertNull(HotspotProxyLinks.take())
        HotspotProxyLinks.deliver("urnetwork://hotspot-proxy/devices?device_id=192.0.2.20")
        HotspotProxyLinks.deliver("urnetwork://hotspot-proxy/devices?device_id=192.0.2.21")
        assertEquals("urnetwork://hotspot-proxy/devices?device_id=192.0.2.21", HotspotProxyLinks.take())
        assertNull(HotspotProxyLinks.take())
    }
}
