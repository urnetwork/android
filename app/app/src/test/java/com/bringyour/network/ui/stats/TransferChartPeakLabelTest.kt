package com.bringyour.network.ui.stats

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferChartPeakLabelTest {
    @Test
    fun labelFollowsThePeakAndStaysInsideTheChart() {
        // half of the label and its 2 px margin: 22
        assertEquals(100f, peakLabelCenterX(peakX = 100f, labelWidth = 40f, chartWidth = 200f), 0f)
        assertEquals(22f, peakLabelCenterX(peakX = -5f, labelWidth = 40f, chartWidth = 200f), 0f)
        assertEquals(178f, peakLabelCenterX(peakX = 205f, labelWidth = 40f, chartWidth = 200f), 0f)
    }

    // Play Android vitals, 1111074470: "Cannot coerce value to an empty range"
    // from the transfer chart's draw
    @Test
    fun labelWiderThanTheChartStartsAtItsLeftEdge() {
        for (chartWidth in listOf(0f, 1f, 43f)) {
            for (peakX in listOf(-10f, 0f, 20f, 100f)) {
                assertEquals(
                    "chartWidth=$chartWidth peakX=$peakX",
                    22f,
                    peakLabelCenterX(peakX, labelWidth = 40f, chartWidth = chartWidth),
                    0f,
                )
            }
        }
        // just as wide as the label and its margins
        assertEquals(22f, peakLabelCenterX(peakX = 40f, labelWidth = 40f, chartWidth = 44f), 0f)
    }
}
