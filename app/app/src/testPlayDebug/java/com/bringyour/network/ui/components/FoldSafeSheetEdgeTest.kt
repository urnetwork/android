package com.bringyour.network.ui.components

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.DialogWindowProvider
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.URTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The edge around a bottom sheet is around the sheet, wherever the sheet is:
 * read from what the sheet's window draws, against where the sheet stands.
 * The sheet and what is behind it are one plain color here, so all there is
 * to see is the handle and the edge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Config(qualifiers = WindowSizes.COMPACT)
class FoldSafeSheetEdgeTest : ScreenshotTest() {

    @After
    fun restoreTheme() {
        URTheme.colors = DarkURColors
    }

    private fun show(fold: WindowFold? = null, heightDp: Int = 300, plain: Color = Color.Black) = compose.setContent {
        URNetworkTheme {
            val window = LocalWindowLayout.current.copy(hinge = fold, tabletop = fold?.vertical == false)
            CompositionLocalProvider(LocalWindowLayout provides window) {
                MaterialTheme(MaterialTheme.colorScheme.copy(scrim = plain)) {
                    FoldSafeModalBottomSheet(onDismissRequest = {}, containerColor = plain) {
                        Spacer(Modifier.fillMaxWidth().height(heightDp.dp))
                    }
                }
            }
        }
    }

    private fun sheet() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))

    /** Where the sheet stands in its window, whatever of it is below the window included. */
    private fun bounds(): IntRect = sheet().fetchSemanticsNode().let { IntRect(it.positionInWindow.round(), it.size) }

    /** What the sheet's window draws: a sheet has a window of its own, over the app's. */
    private fun picture(): Bitmap {
        val content = (sheet().fetchSemanticsNode().root as ViewRootForTest).view
        val window = generateSequence(content) { it.parent as? View }.filterIsInstance<DialogWindowProvider>().first().window
        val picture = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
        var copied = -1
        PixelCopy.request(window, picture, { copied = it }, Handler(Looper.getMainLooper()))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PixelCopy.SUCCESS, copied)
        return picture
    }

    /** A pixel's brightness over black, from 0 to 255. */
    private fun Bitmap.light(x: Int, y: Int): Int = getPixel(x, y).let { (it ushr 24) * (it shr 16 and 0xFF) / 255 }

    private fun checkEdge() {
        val sheet = bounds()
        val picture = picture()
        val seen = sheet.intersect(IntRect(0, 0, picture.width, picture.height))
        val lit = buildList {
            for (y in 0 until picture.height) for (x in 0 until picture.width) if (16 <= picture.light(x, y)) add(x to y)
        }
        assertTrue("an edge is drawn", lit.isNotEmpty())
        val drawn = IntRect(lit.minOf { it.first }, lit.minOf { it.second }, lit.maxOf { it.first } + 1, lit.maxOf { it.second } + 1)
        assertEquals("the edge is around the sheet", seen, drawn)
        // down the sheet, clear of its corners and its handle: its first and last line, and no other
        val line = with(compose.density) { 1.dp.roundToPx() }
        val lines = (sheet.top until sheet.top + line) + (sheet.bottom - line until sheet.bottom)
        val down = lit.filter { it.first == sheet.left + sheet.width / 4 }.map { it.second }
        assertEquals(lines.filter { it < picture.height }, down)
    }

    @Test
    fun atRest() {
        show()
        checkEdge()
    }

    @Test
    fun partWayThroughADrag() {
        show()
        val rest = bounds().top
        sheet().performTouchInput {
            down(Offset(centerX, 20.dp.toPx()))
            repeat(4) { moveBy(Offset(0f, 30.dp.toPx())) }
        }
        assertTrue("the sheet is part way down", rest + with(compose.density) { 60.dp.toPx() } < bounds().top)
        checkEdge()
    }

    @Test
    fun partWayThroughItsOpening() {
        compose.mainClock.autoAdvance = false
        show()
        val height = with(compose.density) { 914.dp.roundToPx() }
        var frames = 0
        while (height - 200 < bounds().top && frames++ < 120) compose.mainClock.advanceTimeByFrame()
        val partWay = bounds().top
        checkEdge()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertTrue("the sheet was still opening", bounds().top < partWay)
        checkEdge()
    }

    @Test @Config(qualifiers = WindowSizes.MEDIUM)
    fun halfOpenOverAFoldAcrossTheWindow() {
        show(WindowFold(vertical = false, start = 460f, end = 460f), heightDp = 700)
        assertEquals("the sheet is half open", picture().height / 2, bounds().top)
        checkEdge()
    }

    @Test @Config(qualifiers = WindowSizes.MEDIUM)
    fun besideABookFold() {
        show(WindowFold(vertical = true, start = 340f, end = 364f))
        assertTrue(bounds().right <= with(compose.density) { 340.dp.roundToPx() })
        checkEdge()
    }

    @Test @Config(qualifiers = "ar-ldrtl-" + WindowSizes.MEDIUM)
    fun besideABookFoldRightToLeft() {
        show(WindowFold(vertical = true, start = 340f, end = 364f))
        assertTrue(with(compose.density) { 364.dp.roundToPx() } <= bounds().left)
        checkEdge()
    }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun theLightThemesShadowIsTheSheetsToo() {
        URTheme.colors = LightURColors
        show(plain = Color.White)
        val sheet = bounds()
        val picture = picture()
        val beside = sheet.left - with(compose.density) { 3.dp.roundToPx() }
        val plain = picture.light(sheet.left / 2, sheet.center.y)
        assertTrue("a shadow beside the sheet", picture.light(beside, sheet.center.y) < plain)
        assertEquals("and none above it", plain, picture.light(beside, sheet.top / 4))
    }
}
