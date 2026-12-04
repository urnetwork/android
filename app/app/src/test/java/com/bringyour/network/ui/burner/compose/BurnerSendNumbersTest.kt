package com.bringyour.network.ui.burner.compose

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sizes and delays as a person reads them, by the sdk's own cases (its sidecar_mail_send_test.go). */
class BurnerSendNumbersTest {

    private fun size(byteCount: Long, roundUp: Boolean) = burnerSize(byteCount, roundUp).let { "${it.number} ${it.unit}" }

    private fun shown(size: BurnerSize): BigDecimal = size.number * BigDecimal.valueOf(size.unit.byteCount)

    @Test
    fun aSizeReadsInTheSmallestUnitThatHoldsIt() {
        assertEquals("0 BYTE", size(0, roundUp = false))
        assertEquals("1 BYTE", size(1, roundUp = false))
        assertEquals("999 BYTE", size(999, roundUp = false))
        assertEquals("1 KILOBYTE", size(1_000, roundUp = false))
        assertEquals("999 KILOBYTE", size(999_999, roundUp = false))
        assertEquals("1.0 MEGABYTE", size(1_000_000, roundUp = false))
        assertEquals("1.2 MEGABYTE", size(1_234_567, roundUp = false))
        assertEquals("5.1 GIGABYTE", size(5_123_456_789, roundUp = false))
        assertEquals("0 BYTE", size(-1, roundUp = true))
    }

    @Test
    fun aMessageRoundsUpAndPast999IntoTheNextUnit() {
        assertEquals("999 BYTE", size(999, roundUp = true))
        assertEquals("2 KILOBYTE", size(1_001, roundUp = true))
        assertEquals("1.0 MEGABYTE", size(999_001, roundUp = true))
        assertEquals("1.3 MEGABYTE", size(1_234_567, roundUp = true))
        assertEquals("701 KILOBYTE", size(700_001, roundUp = true))
        assertEquals("614 KILOBYTE", size(614_400, roundUp = false))
    }

    @Test
    fun aMessageOverTheCapNeverReadsAsIfItFit() {
        val caps = listOf(
            1L, 2L, 999L, 1_000L, 1_001L, 1_999L, 614_400L, 999_499L, 999_500L, 999_999L, 1_000_000L, 1_048_576L,
            999_999_999L, 1_000_000_000L, 5_123_456_789L,
        )
        val overs = listOf(1L, 2L, 99L, 999L, 1_000L, 1_024L, 99_999L, 100_000L, 1_000_000L)
        for (cap in caps) {
            for (over in overs) {
                val shownSize = shown(burnerSize(cap + over, roundUp = true))
                val shownCap = shown(burnerSize(cap, roundUp = false))
                assertTrue("$cap $over", shownCap < shownSize)
                assertTrue("$cap $over", shownCap <= BigDecimal.valueOf(cap))
                assertTrue("$cap $over", BigDecimal.valueOf(cap + over) <= shownSize)
            }
        }
        // no size is too large to show
        assertEquals(BurnerSizeUnit.GIGABYTE, burnerSize(Long.MAX_VALUE, roundUp = true).unit)
    }

    @Test
    fun aDelayReadsInMinutesAndPastAnHourInTensOfThem() {
        val minute = 60_000L
        val hour = 60 * minute
        for ((millis, shown) in listOf(
            0L to BurnerDelay(0, 1),
            -5L to BurnerDelay(0, 1),
            30_000L to BurnerDelay(0, 1),
            minute to BurnerDelay(0, 1),
            minute + 1_000 to BurnerDelay(0, 2),
            40 * minute to BurnerDelay(0, 40),
            59 * minute to BurnerDelay(0, 59),
            hour to BurnerDelay(1, 0),
            hour + minute to BurnerDelay(1, 10),
            hour + 45 * minute to BurnerDelay(1, 50),
            hour + 51 * minute to BurnerDelay(2, 0),
            2 * hour to BurnerDelay(2, 0),
            2 * hour + 20 * minute to BurnerDelay(2, 20),
        )) {
            assertEquals("$millis", shown, burnerDelay(millis))
        }
        assertTrue(0 < burnerDelay(Long.MAX_VALUE).hours)
    }
}
