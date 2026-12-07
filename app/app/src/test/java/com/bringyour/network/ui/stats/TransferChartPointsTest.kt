package com.bringyour.network.ui.stats

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The points the transfer chart draws (transferChartPoints), from samples as
 * the device reports them, oldest first, against the chart's ticker clock.
 * Play Android vitals: an OutOfMemoryError (1105365180) and two ANRs
 * (1073121200, 1111074470) in the draw, which filled the window with one zero
 * for each step between the first sample and a window start taken from a
 * ticker clock that had stopped while the chart was idle.
 */
class TransferChartPointsTest {
    companion object {
        // a synthetic clock, unix millis
        private const val T0 = 1_000_000_000_000L
        private const val HOUR_MILLIS = 60L * 60L * 1000L
        private const val WINDOW_MILLIS = 60_000L
        private const val TRANSITION_MILLIS = 500L

        // the zeros a window may hold: one at its start, and one per step of
        // at least 200 ms back to it
        private const val MAX_ZEROS = (WINDOW_MILLIS / 200L).toInt() + 1

        // the sample values are plain counts here
        private fun lerp(from: Long, to: Long, fraction: Float): Long =
            from + ((to - from) * fraction).toLong()

        // count samples stepMillis apart, the newest at newestMillis
        private fun samples(count: Int, newestMillis: Long, stepMillis: Long = 1000L): List<Pair<Long, Long>> =
            (0 until count).map { newestMillis - (count - 1 - it) * stepMillis to 0L }

        private fun points(samples: List<Pair<Long, Long>>, nowMillis: Long): TransferChartPoints<Long> =
            transferChartPoints(
                samples = samples,
                nowMillis = nowMillis,
                windowMillis = WINDOW_MILLIS,
                transitionMillis = TRANSITION_MILLIS,
                zero = 0L,
                lerp = ::lerp,
            )

        // the points stay inside the window drawn back from the newest sample
        private fun assertOnlyTheWindow(samples: List<Pair<Long, Long>>, chart: TransferChartPoints<Long>) {
            val newestMillis = samples.maxOf { it.first }
            assertTrue(
                "${chart.points.size} points for ${samples.size} samples",
                chart.points.size <= samples.size + MAX_ZEROS,
            )
            assertEquals("the right edge", newestMillis, chart.clockMillis)
            val zeros = chart.points.filter { point -> samples.none { it.first == point.first } }
            assertTrue(
                "a zero outside the window: ${zeros.firstOrNull { it.first < newestMillis - WINDOW_MILLIS }}",
                zeros.all { newestMillis - WINDOW_MILLIS <= it.first && it.first <= newestMillis },
            )
        }

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }
    }

    // the ticker stops when nothing moves: a chart left open on an idle device,
    // whose next samples come six hours after its last tick
    @Test
    fun aChartWhoseTickerStoppedHoursAgoDrawsOnlyItsWindow() {
        val samples = samples(60, newestMillis = T0)
        assertOnlyTheWindow(samples, points(samples, nowMillis = T0 - 6 * HOUR_MILLIS))
    }

    // the device's clock set a day forward under the chart: the samples are a
    // day ahead of the ticker's last tick, at the shortest step
    @Test
    fun aClockSetForwardUnderTheChartDrawsOnlyItsWindow() {
        val samples = samples(60, newestMillis = T0 + 24 * HOUR_MILLIS, stepMillis = 200L)
        assertOnlyTheWindow(samples, points(samples, nowMillis = T0))
    }

    // the device's clock set an hour back under the chart: the samples taken
    // before the change are an hour ahead of the ones after it
    @Test
    fun aClockSetBackUnderTheChartDrawsOnlyItsWindow() {
        val before = samples(30, newestMillis = T0 + HOUR_MILLIS)
        val after = samples(30, newestMillis = T0)
        assertOnlyTheWindow(before + after, points(before + after, nowMillis = T0))
    }

    // a running ticker draws the window as before: the window start, zeros a
    // sample step apart up to the first sample, the samples with the newest
    // eased in, and the newest held out to the clock
    @Test
    fun aRunningTickerDrawsTheWindowAsBefore() {
        val samples = (0 until 10).map { T0 - 400L - (9 - it) * 1000L to (it + 1) * 100L }
        val chart = points(samples, nowMillis = T0)
        assertEquals(T0, chart.clockMillis)
        val zeroTimes = listOf(T0 - WINDOW_MILLIS) + (49 downTo 0).map { T0 - 10_400L - it * 1000L }
        assertEquals(zeroTimes + samples.map { it.first } + T0, chart.points.map { it.first })
        assertTrue(chart.points.take(zeroTimes.size).all { it.second == 0L })
        assertEquals(samples.dropLast(1).map { it.second }, chart.points.drop(zeroTimes.size).take(9).map { it.second })
        // 400 ms into the 500 ms ease: 1 - 0.2^3 of the way from 900 to 1000
        assertEquals(999L, chart.points[chart.points.size - 2].second)
        assertEquals(999L, chart.points.last().second)
    }

    // a single sample has no cadence: zeros a second apart back to the window start
    @Test
    fun aSingleSampleFillsTheWindowAtOneSecond() {
        val chart = points(listOf(T0 - 30_000L to 5L), nowMillis = T0)
        assertEquals(listOf(T0 - WINDOW_MILLIS) + (29 downTo 1).map { T0 - 30_000L - it * 1000L } + (T0 - 30_000L) + T0, chart.points.map { it.first })
    }

    // the chart draws these points against their clock, and fills its window
    // nowhere else
    @Test
    fun theChartDrawsThesePointsAgainstTheirClock() {
        val source = moduleFile("src/main/java/com/bringyour/network/ui/stats/TransferChart.kt").readText()
        val from = source.indexOf("private fun DrawScope.drawTransferChart(")
        assertTrue("drawTransferChart not found", 0 <= from)
        val to = source.indexOf("\n}\n", from)
        assertTrue(0 <= to)
        val draw = source.substring(from, to)
        assertTrue(draw, draw.contains("transferChartPoints("))
        assertTrue(draw, draw.contains("(clockMillis - timeMillis)"))
        assertEquals(2, Regex("""drawPeakLabel\([^\n]*, clockMillis, windowMillis,""").findAll(draw).count())
        assertFalse("the draw fills the window itself", draw.contains("while ("))
        // past the call, the draw reads the clock only from the points
        assertFalse(draw.substringAfter("val clockMillis = chart.clockMillis").contains("nowMillis"))
    }
}
