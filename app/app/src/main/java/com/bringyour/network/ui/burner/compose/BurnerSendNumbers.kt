package com.bringyour.network.ui.burner.compose

import java.math.BigDecimal

/*
 * A message's size and the time a send takes, as a person reads them, by the
 * sdk's own rounding (sidecar_mail_send.go). The screen writes them in the
 * person's language.
 */

/** A unit of size, each a thousand of the one before. */
internal enum class BurnerSizeUnit(val byteCount: Long, val stepByteCount: Long) {
    BYTE(1, 1),
    KILOBYTE(1_000, 1_000),
    MEGABYTE(1_000_000, 100_000),
    GIGABYTE(1_000_000_000, 100_000_000),
}

/** A size as shown: kilobytes whole, megabytes and gigabytes to a tenth. */
internal data class BurnerSize(val number: BigDecimal, val unit: BurnerSizeUnit)

/**
 * A size in the smallest unit that holds it under a thousand. A message's
 * size is rounded up and the most a domain takes down, so a message over it
 * never reads as if it fit.
 */
internal fun burnerSize(byteCount: Long, roundUp: Boolean): BurnerSize {
    val held = byteCount.coerceAtLeast(0)
    for (unit in BurnerSizeUnit.entries) {
        var steps = held / unit.stepByteCount
        if (roundUp && held % unit.stepByteCount != 0L) {
            steps += 1
        }
        val stepsOfOne = unit.byteCount / unit.stepByteCount
        // rounding up past 999 of a unit reads in the next
        if (unit == BurnerSizeUnit.entries.last() || steps < BurnerSizeUnit.KILOBYTE.byteCount * stepsOfOne) {
            val scale = if (stepsOfOne == 1L) 0 else 1
            return BurnerSize(BigDecimal.valueOf(steps, scale), unit)
        }
    }
    error("the last unit holds any size")
}

/** A time as shown after "about": minutes, or hours and tens of minutes. */
internal data class BurnerDelay(val hours: Long, val minutes: Long)

private const val MINUTE_MILLIS = 60_000L
private const val HOUR_MINUTES = 60L
private const val TEN_MINUTES = 10L

/** A time rounded up, and never less than a minute. */
internal fun burnerDelay(millis: Long): BurnerDelay {
    val held = millis.coerceAtLeast(0)
    val minutes = (held / MINUTE_MILLIS + if (held % MINUTE_MILLIS == 0L) 0 else 1).coerceAtLeast(1)
    if (minutes < HOUR_MINUTES) {
        return BurnerDelay(hours = 0, minutes = minutes)
    }
    val tens = (minutes % HOUR_MINUTES + TEN_MINUTES - 1) / TEN_MINUTES
    return if (tens * TEN_MINUTES == HOUR_MINUTES) {
        BurnerDelay(hours = minutes / HOUR_MINUTES + 1, minutes = 0)
    } else {
        BurnerDelay(hours = minutes / HOUR_MINUTES, minutes = tens * TEN_MINUTES)
    }
}
