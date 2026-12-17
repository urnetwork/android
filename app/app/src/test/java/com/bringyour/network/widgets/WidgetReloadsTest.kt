package com.bringyour.network.widgets

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reload tick each widget's composition reads its entry on
 * (rememberWidgetEntry): a reload of one kind moves that kind's tick by one
 * and no other, so a running composition reads its entry again exactly
 * when its own widget is asked to re-render. And how long a reload waits
 * (widgetWaitMillis).
 */
class WidgetReloadsTest {

    private val kinds = listOf(WidgetKinds.DASHBOARD, WidgetKinds.PROVIDER_GLOBE, WidgetKinds.CONTRACTS, WidgetKinds.OVERVIEW)

    private fun ticks(): Map<String, Long> = kinds.associateWith { WidgetReloads.tick(it).value }

    @Test
    fun aReloadMovesOnlyItsKindsTick() {
        for (kind in kinds) {
            val before = ticks()
            WidgetReloads.bump(kind)
            val after = ticks()
            for (other in kinds) {
                val moved = if (other == kind) 1L else 0L
                assertEquals("$other after a $kind reload", before.getValue(other) + moved, after.getValue(other))
            }
        }
    }

    @Test
    fun eachReloadMovesTheTickAgain() {
        // two reloads in one session are two re-reads, not one
        val before = WidgetReloads.tick(WidgetKinds.DASHBOARD).value
        WidgetReloads.bump(WidgetKinds.DASHBOARD)
        WidgetReloads.bump(WidgetKinds.DASHBOARD)
        assertEquals(before + 2, WidgetReloads.tick(WidgetKinds.DASHBOARD).value)
    }

    @Test
    fun aReloadWaitsOutItsInterval() {
        assertEquals(0L, widgetWaitMillis(null, nowMillis = 5_000, intervalMillis = 60_000))
        assertEquals(60_000L, widgetWaitMillis(100_000, nowMillis = 100_000, intervalMillis = 60_000))
        assertEquals(1L, widgetWaitMillis(100_000, nowMillis = 159_999, intervalMillis = 60_000))
        assertEquals(0L, widgetWaitMillis(100_000, nowMillis = 160_000, intervalMillis = 60_000))
        assertEquals(0L, widgetWaitMillis(100_000, nowMillis = 900_000, intervalMillis = 60_000))
    }

    @Test
    fun aClockSetBackHoldsAReloadForOneIntervalAtMost() {
        // an hour back: the wait was an hour and a minute
        assertEquals(60_000L, widgetWaitMillis(3_700_000, nowMillis = 100_000, intervalMillis = 60_000))
    }

    @Test
    fun theWaitsRunOnAClockThatIsNeverSet() {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/widgets/WidgetSnapshotWriter.kt") }
            .first { it.isFile }
        val source = file.readText()
        val schedule = source.substring(source.indexOf("    private fun scheduleContractRefresh() {"))
            .substringBefore("val snapshot = contractSnapshots(")
        val throttle = source.substring(source.indexOf("class WidgetReloadThrottle("))
        for (waits in listOf(schedule, throttle)) {
            assertTrue(waits, waits.contains("SystemClock.elapsedRealtime()"))
            assertFalse(waits, waits.contains("System.currentTimeMillis()"))
        }
    }
}
