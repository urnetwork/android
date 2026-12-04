package com.bringyour.network.ui.burner

import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.components.WindowFold
import com.bringyour.network.ui.components.WindowLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Burner's panes: how many fit a window, which stand at the start for what is
 * open, and how wide each is.
 */
class BurnerPanesTest {

    private val settings = BurnerPaneSettings.default()

    private fun window(width: Float, hinge: WindowFold? = null) = WindowLayout(width, 800f, tabletop = false, hinge = hinge)

    private fun count(width: Float, hinge: WindowFold? = null) = burnerPaneCount(window(width, hinge), settings)

    @Test
    fun aCompactWindowShowsOneScreenAMediumOneTwoAndAWideOneAllThree() {
        assertEquals(listOf(1, 1, 2, 2, 2, 3, 3), listOf(360f, 599f, 600f, 840f, 1039f, 1040f, 1280f).map { count(it) })
    }

    @Test
    fun twoPanesMeetOnAFoldThatRunsDownTheWindow() {
        val fold = WindowFold(vertical = true, start = 640f, end = 640f)
        assertEquals(2, count(1280f, fold))
        assertEquals(2, count(1280f, fold.copy(separating = false)))
        // one that runs across it changes nothing
        assertEquals(3, count(1280f, WindowFold(vertical = false, start = 400f, end = 400f)))
        assertEquals(1, count(411f, fold))
    }

    @Test
    fun aMessageKeepsItsListBesideIt() {
        // the home alone, a list open, a message or any other screen above the list
        fun start(count: Int, hasList: Boolean, listOnTop: Boolean) = burnerStartPanes(count, hasList, listOnTop)
        for ((hasList, listOnTop) in listOf(false to false, true to true, true to false)) {
            assertEquals(listOf<BurnerPane>(), start(1, hasList, listOnTop))
        }
        assertEquals(listOf(BurnerPane.HOME), start(2, hasList = false, listOnTop = false))
        assertEquals(listOf(BurnerPane.HOME), start(2, hasList = true, listOnTop = true))
        assertEquals(listOf(BurnerPane.LIST), start(2, hasList = true, listOnTop = false))
        assertEquals(listOf(BurnerPane.HOME), start(3, hasList = false, listOnTop = false))
        assertEquals(listOf(BurnerPane.HOME, BurnerPane.LIST), start(3, hasList = true, listOnTop = true))
        assertEquals(listOf(BurnerPane.HOME, BurnerPane.LIST), start(3, hasList = true, listOnTop = false))
    }

    @Test
    fun threePanesLeaveAMessageRoomToRead() {
        fun width(pane: BurnerPane, row: Float) = burnerPaneWidth(pane, 3, row, 123.dp, settings)
        assertEquals(settings.homeWidthDp.dp, width(BurnerPane.HOME, 1200f))
        // the list takes its share of the rest, within its bounds
        assertEquals(360.dp, width(BurnerPane.LIST, 1200f))
        assertEquals(settings.listMinWidthDp.dp, width(BurnerPane.LIST, 960f))
        assertEquals(settings.listMaxWidthDp.dp, width(BurnerPane.LIST, 1800f))
        // in the narrowest window of three, beside a rail, 360 dp are left for the message
        val rail = 80f
        val row = settings.threePaneMinWidthDp - rail
        assertTrue(360f <= row - width(BurnerPane.HOME, row).value - width(BurnerPane.LIST, row).value)
    }

    @Test
    fun twoPanesSplitWhereAccountsDo() {
        for (pane in BurnerPane.entries) {
            assertEquals(123.dp, burnerPaneWidth(pane, 2, 700f, 123.dp, settings))
        }
    }
}
