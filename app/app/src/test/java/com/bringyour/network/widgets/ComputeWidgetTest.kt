package com.bringyour.network.widgets

import com.bringyour.network.ui.components.ComputeBarUi
import com.bringyour.network.ui.kit.kitShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The compute balance on the widgets: what they keep of the app's bar, and where they have room for its words. */
class ComputeWidgetTest {

    @Test
    fun aWidgetKeepsTheAppsOwnAmountsAndWidths() {
        val bar = ComputeBarUi(
            shown = true, read = kitShown("content", "", false), usedNanoUsd = 3, setAsideNanoUsd = 4, availableNanoUsd = -5,
            usedPoints = 4_285, setAsidePoints = 5_715, availablePoints = 0,
        )
        assertEquals(
            WidgetComputeSnapshot(
                usedPoints = 4_285, setAsidePoints = 5_715, availablePoints = 0, usedNanoUsd = 3, setAsideNanoUsd = 4, availableNanoUsd = -5,
            ),
            widgetCompute(bar),
        )
        val stored = bar.copy(
            usedPoints = 3_771, setAsidePoints = 5_029, storageShown = true, storageUsedByteCount = 3_200_000_000, storageIncludedByteCount = 10_000_000_000,
            storageUsedPoints = 384, storageLeftPoints = 816,
        )
        assertEquals(
            WidgetComputeSnapshot(
                usedPoints = 3_771, setAsidePoints = 5_029, availablePoints = 0, usedNanoUsd = 3, setAsideNanoUsd = 4, availableNanoUsd = -5,
                storageShown = true, storageUsedByteCount = 3_200_000_000, storageIncludedByteCount = 10_000_000_000,
                storageUsedPoints = 384, storageLeftPoints = 816,
            ),
            widgetCompute(stored),
        )
        assertNull(widgetCompute(bar.copy(shown = false)))
        assertNull(widgetCompute(null))
    }

    /** Both bars always stay: the compute balance's words give way first, then the transfer balance's. */
    @Test
    fun theShortDashboardGivesUpWordsAndNoBar() {
        // 36 dp of header, 10 under it, two bars of 8 with 6 between, and 15 + 4 for each line of words
        assertEquals(DashboardLabels(balance = true, compute = true), dashboardShortLabels(106f, 36f, 15f))
        assertEquals(DashboardLabels(balance = true, compute = false), dashboardShortLabels(105f, 36f, 15f))
        assertEquals(DashboardLabels(balance = true, compute = false), dashboardShortLabels(87f, 36f, 15f))
        assertEquals(DashboardLabels(balance = false, compute = false), dashboardShortLabels(86f, 36f, 15f))
        // the shortest one has 72 dp, which the bars fit
        assertTrue(36f + 10f + 8f + 6f + 8f <= 72f)
    }

    @Test
    fun theTallDashboardKeepsItsChartsAtTheirSmallest() {
        assertTrue(dashboardTallFitsComputeLabel(243f, 0f))
        assertFalse(dashboardTallFitsComputeLabel(242f, 0f))
        assertFalse(dashboardTallFitsComputeLabel(243f, PILL_HEADER_GROWTH_DP))
        assertTrue(dashboardTallFits(224f, 14f))
        assertFalse(dashboardTallFits(223f, 14f))
    }

    @Test
    fun theCoversTrafficTileGivesItsHoursUp() {
        assertTrue(overviewFitsHours(339f, compute = false))
        assertFalse(overviewFitsHours(339f, compute = true))
        assertTrue(overviewFitsHours(400f, compute = true))
    }
}
