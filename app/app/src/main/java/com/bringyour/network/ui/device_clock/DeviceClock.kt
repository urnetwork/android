package com.bringyour.network.ui.device_clock

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * The device clock message (sdk device_clock.go; owner 2026-12-18: "Server-clock
 * offset + tell the user"). connect judges URnetwork's signed deadlines on the
 * platform's clock as the device measures it, so a device whose clock is hours
 * off still connects, but its clock is still wrong and other checks fail for
 * it. The sdk says so in the window status, and the app tells the user how to
 * fix it:
 *
 *   - a signed-in connect's window that cannot reach the platform on such a
 *     device says device-clock-wrong, not platform-unreachable: the message
 *     shows prominently, in place of the "Can't reach URnetwork" prompt
 *     (the sdk's DeviceClockWrongOnStall, once per turn; its CantReachOnStall
 *     stays false, so the region picker never opens);
 *   - connected, the same message shows as a less prominent banner while
 *     WindowStatus.deviceClockWrong is true.
 *
 * Both say how far the clock is off, WindowStatus.deviceClockSkewMillis (to the
 * minute, positive when the device is ahead), and a tap opens the system date
 * and time settings. The sdk owns the state; the app only draws it.
 */

/**
 * The sdk's one rule for a signed-in connect (sdk cant_reach.go
 * DeviceClockWrongOnStall): whether the window's diagnosis has just turned to
 * the device clock being wrong (WindowStatus.stallReason).
 */
internal fun sdkDeviceClockWrongOnStall(previousStallReason: String, stallReason: String): Boolean =
    Sdk.deviceClockWrongOnStall(previousStallReason, stallReason)

/**
 * The window status's device clock, as MainService's window status listener
 * reports it: the skew while WindowStatus.deviceClockWrong, and the prompt the
 * sdk's rule raises on a stall. A prompt the window raised goes once the
 * window says something else, as the can't-reach prompt's does
 * (CantReachPrompt.reportStall): the app opened hours later does not say what
 * was over long before. Safe for concurrent use.
 */
class DeviceClockMessage(
    private val deviceClockWrongOnStall: (String, String) -> Boolean = ::sdkDeviceClockWrongOnStall,
) {
    private val skewState = MutableStateFlow<Long?>(null)

    /**
     * WindowStatus.deviceClockSkewMillis while WindowStatus.deviceClockWrong,
     * null while the clock is right or no window reports
     */
    val skewMillis: StateFlow<Long?> = skewState.asStateFlow()

    private val promptState = MutableStateFlow(false)

    /** The prominent message, raised by a stall */
    val prompt: StateFlow<Boolean> = promptState.asStateFlow()

    // the window's diagnosis that raised the prompt, null while none did
    private var raisedByStallReason: String? = null

    /**
     * A signed-in connect's window report: its device clock fields, and its
     * diagnosis with the one of the report before. Raises the prompt when the
     * sdk says the diagnosis has just turned to the device clock being wrong,
     * once per turn, and takes it away when the diagnosis turns to anything
     * else. True when raised.
     */
    fun reportWindowStatus(
        previousStallReason: String,
        stallReason: String,
        deviceClockWrong: Boolean,
        deviceClockSkewMillis: Long,
    ): Boolean {
        val raised = deviceClockWrongOnStall(previousStallReason, stallReason)
        synchronized(this) {
            skewState.value = if (deviceClockWrong) deviceClockSkewMillis else null
            if (raised) {
                raisedByStallReason = stallReason
                promptState.value = true
            } else if (raisedByStallReason != null && raisedByStallReason != stallReason) {
                dismiss()
            }
        }
        return raised
    }

    /** The window is gone: no clock to say, and no prompt. Asks the sdk nothing. */
    fun windowGone() {
        synchronized(this) {
            skewState.value = null
            dismiss()
        }
    }

    /** The user closed the prompt, or tapped it. */
    fun dismiss() {
        synchronized(this) {
            raisedByStallReason = null
            promptState.value = false
        }
    }

    companion object {
        /** The app-wide message, reported by MainService and drawn by the screens */
        val shared = DeviceClockMessage()
    }
}

/**
 * The message for the skew's sign: the device clock is ahead when positive,
 * behind otherwise (localizations keys device_clock_ahead, device_clock_behind)
 */
@StringRes
fun deviceClockMessageId(skewMillis: Long): Int =
    if (0 < skewMillis) R.string.device_clock_ahead else R.string.device_clock_behind

/** The units a clock skew is said in, largest first: Android's wide unit words name each (DeviceClockUi). */
enum class DeviceClockSkewUnit { YEARS, MONTHS, DAYS, HOURS, MINUTES }

/**
 * How far the clock is off, |skewMillis| to the minute, as the counts the
 * duration says: at most the two largest units that are not zero, largest
 * first, the smaller ones left out (owner 2026-12-19, "Two largest units"):
 * "8 hours", "1 hour, 12 minutes", "55 years, 11 months". Years and months are
 * calendar ones in UTC, counted from [fromMillis] forward by the skew, as
 * Apple's DateComponentsFormatter counts an interval from now; days are 24
 * hours. The sdk measures more than 5 minutes before it says the clock is
 * wrong, so a count is always there; a skew under a minute is "0 minutes".
 */
fun deviceClockSkewMeasures(
    skewMillis: Long,
    fromMillis: Long = System.currentTimeMillis(),
): List<Pair<Long, DeviceClockSkewUnit>> {
    val magnitude = if (skewMillis == Long.MIN_VALUE) Long.MAX_VALUE else abs(skewMillis)
    val totalMinutes = magnitude / 60_000L + if (30_000L <= magnitude % 60_000L) 1L else 0L
    val counts = runCatching { calendarCounts(totalMinutes, fromMillis) }.getOrElse {
        // past the calendar's range: whole days, hours and minutes
        listOf(
            totalMinutes / (24L * 60L) to DeviceClockSkewUnit.DAYS,
            totalMinutes / 60L % 24L to DeviceClockSkewUnit.HOURS,
            totalMinutes % 60L to DeviceClockSkewUnit.MINUTES,
        )
    }
    val measures = counts.filter { (count, _) -> 0L < count }.take(2)
    return measures.ifEmpty { listOf(0L to DeviceClockSkewUnit.MINUTES) }
}

// the years, months, days, hours and minutes from fromMillis (to the minute, UTC)
// to totalMinutes later, each the whole count left after the larger ones
private fun calendarCounts(totalMinutes: Long, fromMillis: Long): List<Pair<Long, DeviceClockSkewUnit>> {
    val start = LocalDateTime.ofEpochSecond(Math.floorDiv(fromMillis, 1000L), 0, ZoneOffset.UTC)
        .truncatedTo(ChronoUnit.MINUTES)
    val end = start.plusMinutes(totalMinutes)
    var at = start
    val years = ChronoUnit.YEARS.between(at, end)
    at = at.plusYears(years)
    val months = ChronoUnit.MONTHS.between(at, end)
    at = at.plusMonths(months)
    val days = ChronoUnit.DAYS.between(at, end)
    at = at.plusDays(days)
    val hours = ChronoUnit.HOURS.between(at, end)
    at = at.plusHours(hours)
    val minutes = ChronoUnit.MINUTES.between(at, end)
    return listOf(
        years to DeviceClockSkewUnit.YEARS,
        months to DeviceClockSkewUnit.MONTHS,
        days to DeviceClockSkewUnit.DAYS,
        hours to DeviceClockSkewUnit.HOURS,
        minutes to DeviceClockSkewUnit.MINUTES,
    )
}
