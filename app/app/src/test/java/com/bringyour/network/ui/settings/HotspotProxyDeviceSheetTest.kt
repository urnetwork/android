package com.bringyour.network.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The device sheet and its Disconnect confirmation (HotspotProxyDeviceSheetFlow;
 * sdk PROXY-DEVICES.md: "Disconnect confirms first"). Only the confirmation
 * disconnects, once, with the device's id; Cancel returns to the sheet and
 * disconnects nothing; Rename saves the label; a device that leaves, or
 * actions that stop working, close the sheet and its confirmation.
 */
class HotspotProxyDeviceSheetTest {

    private val laptop = HotspotProxyDeviceUi(
        deviceId = "192.0.2.20",
        displayName = "laptop-example",
        label = "",
        hostName = "laptop-example",
        address = "192.0.2.20",
        firstSeenTimeMillis = 1_000_000_000_000L,
        bytesUp = 1_024,
        bytesDown = 4_096,
        rateUp = 0,
        rateDown = 0,
    )
    private val phone = laptop.copy(deviceId = "192.0.2.21", displayName = "192.0.2.21", hostName = "", address = "192.0.2.21")

    private val none = HotspotProxyDeviceAction.None

    @Test
    fun aRowOpensItsSheetOnlyWhileTheActionsWork() {
        assertEquals(HotspotProxyDeviceSheet.Open(laptop), HotspotProxyDeviceSheetFlow.opened(laptop, actionsEnabled = true))
        assertEquals(HotspotProxyDeviceSheet.Closed, HotspotProxyDeviceSheetFlow.opened(laptop, actionsEnabled = false))
    }

    @Test
    fun disconnectAsksFirstAndOnlyTheConfirmationDisconnects() {
        val open = HotspotProxyDeviceSheetFlow.opened(laptop, actionsEnabled = true)
        // a confirmation that was never shown disconnects nothing
        assertEquals(HotspotProxyDeviceSheetStep(open, none), HotspotProxyDeviceSheetFlow.disconnectConfirmed(open))

        val confirming = HotspotProxyDeviceSheetFlow.disconnectTapped(open)
        assertEquals(HotspotProxyDeviceSheet.Confirming(laptop), confirming)

        val confirmed = HotspotProxyDeviceSheetFlow.disconnectConfirmed(confirming)
        assertEquals(
            HotspotProxyDeviceSheetStep(HotspotProxyDeviceSheet.Closed, HotspotProxyDeviceAction.Disconnect("192.0.2.20")),
            confirmed,
        )
        // a second tap on a closed confirmation disconnects nothing more
        assertEquals(
            HotspotProxyDeviceSheetStep(HotspotProxyDeviceSheet.Closed, none),
            HotspotProxyDeviceSheetFlow.disconnectConfirmed(confirmed.sheet),
        )
    }

    @Test
    fun cancelReturnsToTheSheetAndDisconnectsNothing() {
        val confirming = HotspotProxyDeviceSheetFlow.disconnectTapped(HotspotProxyDeviceSheet.Open(laptop))
        val canceled = HotspotProxyDeviceSheetFlow.disconnectCanceled(confirming)
        assertEquals(HotspotProxyDeviceSheet.Open(laptop), canceled)
        assertEquals(HotspotProxyDeviceSheetStep(canceled, none), HotspotProxyDeviceSheetFlow.disconnectConfirmed(canceled))
        // and a dismissed sheet has nothing to confirm
        val dismissed = HotspotProxyDeviceSheetFlow.dismissed()
        assertEquals(HotspotProxyDeviceSheet.Closed, dismissed)
        assertEquals(HotspotProxyDeviceSheet.Closed, HotspotProxyDeviceSheetFlow.disconnectTapped(dismissed))
        assertEquals(HotspotProxyDeviceSheetStep(dismissed, none), HotspotProxyDeviceSheetFlow.disconnectConfirmed(dismissed))
    }

    @Test
    fun renameSavesTheLabelOfTheSheetsDevice() {
        assertEquals(
            HotspotProxyDeviceSheetStep(
                HotspotProxyDeviceSheet.Closed,
                HotspotProxyDeviceAction.SetLabel("192.0.2.20", "Work laptop"),
            ),
            HotspotProxyDeviceSheetFlow.renamed(HotspotProxyDeviceSheet.Open(laptop), "Work laptop"),
        )
        // an empty name removes the label: the sdk returns to the host name
        assertEquals(
            HotspotProxyDeviceAction.SetLabel("192.0.2.20", ""),
            HotspotProxyDeviceSheetFlow.renamed(HotspotProxyDeviceSheet.Open(laptop), "").action,
        )
        // not from the confirmation
        val confirming = HotspotProxyDeviceSheet.Confirming(laptop)
        assertEquals(HotspotProxyDeviceSheetStep(confirming, none), HotspotProxyDeviceSheetFlow.renamed(confirming, "x"))
    }

    @Test
    fun aDeviceThatLeavesClosesItsSheetAndConfirmation() {
        val open = HotspotProxyDeviceSheet.Open(laptop)
        val confirming = HotspotProxyDeviceSheet.Confirming(laptop)
        // still connected, with new usage: the sheet stays, and names the device as tapped
        val updated = listOf(laptop.copy(displayName = "Work laptop", bytesDown = 9_999), phone)
        assertEquals(open, HotspotProxyDeviceSheetFlow.devicesChanged(open, updated, actionsEnabled = true))
        assertEquals(confirming, HotspotProxyDeviceSheetFlow.devicesChanged(confirming, updated, actionsEnabled = true))
        // left: idle, disconnected elsewhere, or the proxy stopped
        assertEquals(
            HotspotProxyDeviceSheet.Closed,
            HotspotProxyDeviceSheetFlow.devicesChanged(open, listOf(phone), actionsEnabled = true),
        )
        assertEquals(
            HotspotProxyDeviceSheet.Closed,
            HotspotProxyDeviceSheetFlow.devicesChanged(confirming, emptyList(), actionsEnabled = true),
        )
        // the device process went away: the actions would be dropped
        assertEquals(
            HotspotProxyDeviceSheet.Closed,
            HotspotProxyDeviceSheetFlow.devicesChanged(confirming, updated, actionsEnabled = false),
        )
        assertEquals(
            HotspotProxyDeviceSheet.Closed,
            HotspotProxyDeviceSheetFlow.devicesChanged(HotspotProxyDeviceSheet.Closed, updated, actionsEnabled = true),
        )
    }
}
