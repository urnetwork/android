package com.bringyour.network.ui.device_clock

import com.bringyour.network.R
import com.bringyour.network.ui.connection_region.CantReachPrompt
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The device clock message (sdk device_clock.go, owner 2026-12-18): the turn
 * of a signed-in window's diagnosis to device-clock-wrong raises it once, in
 * the can't-reach prompt's place; connected, the window status's skew shows
 * as a banner; and how the skew is said.
 */
class DeviceClockTest {

    // the sdk's rules (cant_reach.go, tested in the sdk): each true once per
    // turn to its own diagnosis, and CantReachOnStall never for a wrong clock
    private val deviceClockWrongOnStall = { previous: String, current: String ->
        current == "device-clock-wrong" && previous != current
    }
    private val cantReachOnStall = { previous: String, current: String ->
        current == "platform-unreachable" && previous != current
    }

    private val twoHoursFiveMinutes = (2 * 60 + 5) * 60_000L

    @Test
    fun aTurnToDeviceClockWrongRaisesThePromptOnceByTheSdksRule() {
        val asked = mutableListOf<Pair<String, String>>()
        val message = DeviceClockMessage { previous, current ->
            asked.add(previous to current)
            deviceClockWrongOnStall(previous, current)
        }

        assertFalse(message.reportWindowStatus("", "evaluating", true, twoHoursFiveMinutes))
        assertFalse(message.prompt.value)

        assertTrue(message.reportWindowStatus("evaluating", "device-clock-wrong", true, twoHoursFiveMinutes))
        assertTrue(message.prompt.value)
        assertEquals(twoHoursFiveMinutes, message.skewMillis.value)

        // still so: no second raise, and the prompt stays
        assertFalse(message.reportWindowStatus("device-clock-wrong", "device-clock-wrong", true, twoHoursFiveMinutes))
        assertTrue(message.prompt.value)

        assertEquals(
            listOf(
                "" to "evaluating",
                "evaluating" to "device-clock-wrong",
                "device-clock-wrong" to "device-clock-wrong",
            ),
            asked,
        )
    }

    // MainService reports with the app closed: a prompt the window raised goes
    // once the window says something else, as the can't-reach prompt's does
    @Test
    fun thePromptGoesOnceTheWindowSaysSomethingElseAndComesBackOnTheNextTurn() {
        val message = DeviceClockMessage(deviceClockWrongOnStall)
        message.reportWindowStatus("evaluating", "device-clock-wrong", true, -twoHoursFiveMinutes)
        assertTrue(message.prompt.value)

        // connected: the prompt goes, and the banner's skew stays
        assertFalse(message.reportWindowStatus("device-clock-wrong", "", true, -twoHoursFiveMinutes))
        assertFalse(message.prompt.value)
        assertEquals(-twoHoursFiveMinutes, message.skewMillis.value)

        // the next turn raises it again
        assertTrue(message.reportWindowStatus("evaluating", "device-clock-wrong", true, -twoHoursFiveMinutes))
        assertTrue(message.prompt.value)
    }

    @Test
    fun aClosedPromptStaysClosedUntilTheNextTurn() {
        val message = DeviceClockMessage(deviceClockWrongOnStall)
        message.reportWindowStatus("evaluating", "device-clock-wrong", true, twoHoursFiveMinutes)
        message.dismiss()
        message.reportWindowStatus("device-clock-wrong", "device-clock-wrong", true, twoHoursFiveMinutes)
        assertFalse(message.prompt.value)
        // a turn away and back is a new turn
        message.reportWindowStatus("device-clock-wrong", "evaluating", true, twoHoursFiveMinutes)
        assertFalse(message.prompt.value)
        message.reportWindowStatus("evaluating", "device-clock-wrong", true, twoHoursFiveMinutes)
        assertTrue(message.prompt.value)
    }

    // the sdk owns the state: the banner's skew is the window status's, as it is
    @Test
    fun theSkewIsTheWindowStatussWhileItSaysTheClockIsWrong() {
        val message = DeviceClockMessage(deviceClockWrongOnStall)
        assertNull(message.skewMillis.value)

        message.reportWindowStatus("", "", true, 6 * 60_000L)
        assertEquals(6 * 60_000L, message.skewMillis.value)
        assertFalse(message.prompt.value)

        message.reportWindowStatus("", "", true, -7 * 60_000L)
        assertEquals(-7 * 60_000L, message.skewMillis.value)

        // the clock was set right
        message.reportWindowStatus("", "", false, 0L)
        assertNull(message.skewMillis.value)
    }

    // the service reports no window before first unlock, when no sdk object is
    // loaded: the window going asks the sdk nothing, and clears both
    @Test
    fun theWindowGoingClearsBothAndAsksTheSdkNothing() {
        var askSdk = true
        val message = DeviceClockMessage { previous, current ->
            if (!askSdk) throw AssertionError("asked the sdk")
            deviceClockWrongOnStall(previous, current)
        }
        message.reportWindowStatus("evaluating", "device-clock-wrong", true, twoHoursFiveMinutes)
        askSdk = false
        message.windowGone()
        assertFalse(message.prompt.value)
        assertNull(message.skewMillis.value)
    }

    // MainService reports each window status to both: a wrong clock raises
    // the device clock message, never the can't-reach prompt and its picker
    @Test
    fun aWrongClocksStallRaisesTheClockMessageNotTheCantReachPrompt() {
        val cantReach = CantReachPrompt(cantReachText = { false }, cantReachOnStall = cantReachOnStall)
        val deviceClock = DeviceClockMessage(deviceClockWrongOnStall)

        fun report(previous: String, current: String) {
            cantReach.reportStall(previous, current)
            deviceClock.reportWindowStatus(previous, current, true, twoHoursFiveMinutes)
        }

        report("evaluating", "device-clock-wrong")
        assertTrue(deviceClock.prompt.value)
        assertFalse(cantReach.visible.value)

        // the clock set right while connecting: the platform is unreachable
        // for another reason, and the can't-reach prompt is the one
        cantReach.reportStall("device-clock-wrong", "platform-unreachable")
        deviceClock.reportWindowStatus("device-clock-wrong", "platform-unreachable", false, 0L)
        assertFalse(deviceClock.prompt.value)
        assertNull(deviceClock.skewMillis.value)
        assertTrue(cantReach.visible.value)
    }

    @Test
    fun aheadWhenPositiveBehindOtherwise() {
        assertEquals(R.string.device_clock_ahead, deviceClockMessageId(twoHoursFiveMinutes))
        assertEquals(R.string.device_clock_behind, deviceClockMessageId(-twoHoursFiveMinutes))
        assertEquals(R.string.device_clock_behind, deviceClockMessageId(0L))
    }

    // owner 2026-12-19, "Two largest units": at most the two largest units
    // that are not zero, the smaller ones left out
    @Test
    fun theDurationIsTheSkewsMagnitudeInItsTwoLargestUnits() {
        val from = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli()
        val measures = { skewMillis: Long -> deviceClockSkewMeasures(skewMillis, from) }
        assertEquals(
            listOf(2L to DeviceClockSkewUnit.HOURS, 5L to DeviceClockSkewUnit.MINUTES),
            measures(twoHoursFiveMinutes),
        )
        // the sign is ahead or behind, not the duration's
        assertEquals(measures(twoHoursFiveMinutes), measures(-twoHoursFiveMinutes))
        assertEquals(listOf(6L to DeviceClockSkewUnit.MINUTES), measures(6 * 60_000L))
        assertEquals(listOf(3L to DeviceClockSkewUnit.HOURS), measures(-3 * 3_600_000L))
        // the owner's examples: "8 hours", "1 hour, 12 minutes"
        assertEquals(listOf(8L to DeviceClockSkewUnit.HOURS), measures(8 * 3_600_000L))
        assertEquals(
            listOf(1L to DeviceClockSkewUnit.HOURS, 12L to DeviceClockSkewUnit.MINUTES),
            measures(72 * 60_000L),
        )
        // a zero between is left out
        assertEquals(
            listOf(1L to DeviceClockSkewUnit.DAYS, 3L to DeviceClockSkewUnit.MINUTES),
            measures(-(24 * 60 + 3) * 60_000L),
        )
        // never a third unit
        assertEquals(
            listOf(1L to DeviceClockSkewUnit.DAYS, 2L to DeviceClockSkewUnit.HOURS),
            measures(((24 + 2) * 60 + 3) * 60_000L),
        )
        // calendar years and months from now: 2026-12-21 12:00 to 2028-01-26 11:59
        assertEquals(
            listOf(1L to DeviceClockSkewUnit.YEARS, 1L to DeviceClockSkewUnit.MONTHS),
            measures(((400L * 24 + 23) * 60 + 59) * 60_000L),
        )
        // the sdk rounds to the minute; so does this, for any other value
        assertEquals(listOf(1L to DeviceClockSkewUnit.MINUTES), measures(89_999L))
        assertEquals(listOf(2L to DeviceClockSkewUnit.MINUTES), measures(-90_000L))
        assertEquals(listOf(0L to DeviceClockSkewUnit.MINUTES), measures(0L))
        assertTrue(measures(Long.MIN_VALUE).let { it.size in 1..2 && it.all { (count, _) -> 0L < count } })
    }

    // the owner's "55 years, 11 months": a clock reset to early 1971, read
    // against 2026-12-21, counted from the device's own now as Apple counts it
    @Test
    fun aClockDecadesBehindSaysYearsAndMonths() {
        val deviceNow = Instant.parse("1971-01-05T00:00:00Z").toEpochMilli()
        val platformNow = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli()
        assertEquals(
            listOf(55L to DeviceClockSkewUnit.YEARS, 11L to DeviceClockSkewUnit.MONTHS),
            deviceClockSkewMeasures(deviceNow - platformNow, deviceNow),
        )
        // the epoch: 1970-01-01 against 2026-12-21 12:00
        assertEquals(
            listOf(56L to DeviceClockSkewUnit.YEARS, 11L to DeviceClockSkewUnit.MONTHS),
            deviceClockSkewMeasures(0L - platformNow, 0L),
        )
    }

    // the smaller units are dropped, never rounded into the last one shown:
    // Apple's formatter rounded, and read "55 years, 12 months" and "1 day, 24 hours"
    @Test
    fun theUnitsLeftOutNeverRoundTheLastOneUp() {
        val from = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli()
        // 1 day, 23 hours, 45 minutes
        assertEquals(
            listOf(1L to DeviceClockSkewUnit.DAYS, 23L to DeviceClockSkewUnit.HOURS),
            deviceClockSkewMeasures(-((24 + 23) * 60 + 45) * 60_000L, from),
        )
        // 1 hour, 12 minutes and 29 seconds is "1 hour, 12 minutes" (the sdk's minute)
        assertEquals(
            listOf(1L to DeviceClockSkewUnit.HOURS, 12L to DeviceClockSkewUnit.MINUTES),
            deviceClockSkewMeasures(72 * 60_000L + 29_000L, from),
        )
        // 55 years, 11 months, 30 days and 23 hours: a day short of 56 years
        val deviceNow = Instant.parse("1971-01-05T00:00:00Z").toEpochMilli()
        val platformNow = Instant.parse("2027-01-04T23:00:00Z").toEpochMilli()
        assertEquals(
            listOf(55L to DeviceClockSkewUnit.YEARS, 11L to DeviceClockSkewUnit.MONTHS),
            deviceClockSkewMeasures(deviceNow - platformNow, deviceNow),
        )
    }

    private fun source(path: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { java.io.File(it + "src/main/java/com/bringyour/network/$path") }
            .firstOrNull { it.isFile }
        assertTrue("$path not found", file != null)
        return file!!.readText()
    }

    // MainService's window status listener reports every status, with the
    // diagnosis before it, and the window going clears the message
    @Test
    fun theWindowStatusListenerReportsTheClockAndTheWindowGoingClearsIt() {
        val service = source("MainService.kt")
        val update = service.substring(
            service.indexOf("fun updateWindowStatus(windowStatus: WindowStatus) {"),
            service.indexOf("windowStatusChangeSub = currentDevice.addWindowStatusChangeListener"),
        )
        val report = update.indexOf(
            "DeviceClockMessage.shared.reportWindowStatus(\n" +
                "                windowStallReason,\n" +
                "                stallReason,\n" +
                "                windowStatus.deviceClockWrong,\n" +
                "                windowStatus.deviceClockSkewMillis,\n" +
                "            )"
        )
        assertTrue(update, 0 <= report)
        assertTrue(update, report < update.indexOf("windowStallReason = stallReason"))

        val detach = service.substring(
            service.indexOf("    private fun detachDeviceBindings(closePacketFlow: Boolean) {"),
        ).substringBefore("windowStallReason = \"\"")
        assertTrue(detach, detach.contains("DeviceClockMessage.shared.windowGone()"))
    }

    // the prompt in the can't-reach prompt's place, the banner only connected,
    // and a tap to the system date and time settings
    @Test
    fun theScreensDrawTheSdksState() {
        val regionUi = source("ui/connection_region/ConnectionRegionUi.kt")
        val prompt = regionUi.substring(regionUi.indexOf("fun CantReachRegionPrompt("))
        assertTrue(
            prompt,
            prompt.contains(
                "    if (deviceClockSkew != null) {\n" +
                    "        DeviceClockPrompt(skewMillis = deviceClockSkew, dismiss = { deviceClock.dismiss() })\n" +
                    "    } else if (visible && !showPicker) {"
            ),
        )

        // in both arrangements: the connect pane beside the statistics, and
        // the drawer's above-the-fold notices, on the status the screen shows
        val connectScreen = source("ui/connect/ConnectScreen.kt")
        assertTrue(connectScreen.contains("DeviceClockNotice(connected = displayConnectStatus == ConnectStatus.CONNECTED)"))
        val drawer = source("ui/connect/ConnectActions.kt")
        val fold = drawer.indexOf("// the fold marker: a zero-height anchor")
        val notice = drawer.indexOf("DeviceClockNotice(connected = connectStatus == ConnectStatus.CONNECTED)")
        assertTrue(drawer, 0 <= notice && notice < fold)
        assertTrue(connectScreen.contains("connectStatus = displayConnectStatus,"))

        val ui = source("ui/device_clock/DeviceClockUi.kt")
        assertTrue(ui.contains("Intent(Settings.ACTION_DATE_SETTINGS)"))
        assertTrue(ui.contains("MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)"))
    }
}
