package com.bringyour.network.screenshots

import java.time.LocalDateTime
import java.time.Year
import java.time.ZoneOffset

/**
 * A minute of this year in UTC, whichever year that is. The app names the year beside a date of any other one, so a
 * picture with a date of one fixed year would differ from its baseline from the next new year on.
 */
internal fun thisYear(month: Int, day: Int, hour: Int, minute: Int): Long =
    LocalDateTime.of(Year.now(ZoneOffset.UTC).value, month, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()
