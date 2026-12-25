package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** The drawing of a program's agents (T14), which a controller makes for the width it was told. */
@Config(qualifiers = WindowSizes.COMPACT)
class ProgramGraphTest : ScreenshotTest() {
    // the controller of before ended while the app was away, and the next one knows no width
    @Test
    fun anotherControllerIsToldTheWidth() {
        val drawn = ProgramGraph(
            version = 1, width = 1f, height = 1f, boxWidth = 1f, boxHeight = 1f, boxes = listOf(ProgramGraphBox("lead", Offset.Zero)), lines = emptyList(),
        )
        var graph by mutableStateOf<ProgramGraph?>(null)
        val told = mutableListOf<Int>()
        compose.setContent {
            URNetworkTheme { ProgramGraphView(graph, listOf(ProgramNode("lead")), emptyList(), onColumns = { told += it }, onFold = {}, onAgent = {}) }
        }
        compose.runOnIdle { assertEquals(1, told.size) }
        compose.runOnIdle { graph = drawn }
        compose.runOnIdle { told.clear() }
        compose.runOnIdle { graph = null }
        compose.runOnIdle { assertEquals(1, told.size) }
    }
}
