package com.bringyour.network.ui.shell

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bringyour.network.R
import com.bringyour.network.screenshots.AppWindow
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.components.NavigationLayout
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

private const val LARGEST = 2f

/** The five named tabs on a narrow phone, and in the 360 dp of height that a phone held sideways has. */
@Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
class ShellNavigationTest : ScreenshotTest() {

    private val sideways = WindowLayout(widthDp = 780f, heightDp = 360f, tabletop = false, hinge = null)
    private lateinit var view: View
    private lateinit var tabNames: List<String>

    private fun show(fontScale: Float, content: @Composable () -> Unit) = compose.setContent {
        view = LocalView.current
        val context = LocalContext.current
        tabNames = TopLevelTabs.open.map { context.getString(it.descriptionId) }
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale), content = content)
    }

    private fun setBars(top: Int, bottom: Int) {
        fun px(dp: Int) = (dp * view.resources.displayMetrics.density).toInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, px(top), 0, px(bottom)))
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(px(CUT_OUT), 0, 0, 0))
            .build()
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view.rootView, insets) }
        compose.waitForIdle()
    }

    private fun requireWholeName(name: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(name, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(name, 1, layouts.single().lineCount)
        assertFalse("$name is cut off", layouts.single().isLineEllipsized(0))
    }

    /** A line on top begins below the system's bar, and the page under it leaves that room no second time; without a line the page has it. */
    @Test
    fun aLineOnTopBeginsBelowTheSystemsBar() {
        var updates by mutableStateOf(true)
        show(1f) {
            URNetworkTheme {
                Column(Modifier.shellLinesTop(shown = updates)) {
                    ShellUpdateLine(required = updates) {}
                    Box(Modifier.testTag("page").systemBarsPadding()) { Text("Page") }
                }
            }
        }
        setBars(top = 24, bottom = 0)
        val line = compose.onNodeWithText(view.context.getString(R.string.sidecar_update_required)).getUnclippedBoundsInRoot()
        val page = compose.onNodeWithTag("page").getUnclippedBoundsInRoot()
        assertTrue("the line begins at ${line.top}", 24.dp <= line.top)
        assertEquals(page.top.value, compose.onNodeWithText("Page").getUnclippedBoundsInRoot().top.value, 0.5f)
        updates = false
        compose.waitForIdle()
        assertEquals(24f, compose.onNodeWithText("Page").getUnclippedBoundsInRoot().top.value, 0.5f)
    }

    @Test
    fun aNameIsWholeOnOneLineAtTheLargestTextSize() {
        // a long one among them: Connect in Russian
        val names = listOf("Подключить", "Burner", "Bot", "Support", "Account")
        show(LARGEST) {
            URNetworkTheme {
                NavigationBar(Modifier.width(360.dp)) {
                    names.forEach { name ->
                        NavigationBarItem(selected = false, onClick = {}, icon = { Box(Modifier.size(24.dp)) }, label = { ShellTabName(name) })
                    }
                }
            }
        }
        names.forEach(::requireWholeName)
    }

    /** The app's own rail between the bars: every tab whole, as high as its neighbours and as a finger, in none of their room. */
    private fun requireRail(top: Int, bottom: Int, named: Boolean) {
        setBars(top, bottom)
        val where = "with $top above and $bottom below"
        val tabs = compose.onAllNodes(isSelectable())
        tabs.assertCountEquals(tabNames.size)
        val bounds = tabNames.indices.map { tabs[it].getUnclippedBoundsInRoot() }
        val heights = bounds.map { it.bottom - it.top }
        // a rail at the camera's side stands beside it
        assertTrue("$where, under the camera: $bounds", bounds.all { CUT_OUT.dp <= it.left })
        assertTrue("$where, a tab is too low to touch: $heights", heights.all { 48.dp - ROUNDING <= it })
        assertTrue("$where, a tab is squeezed: $heights", heights.max() - heights.min() <= ROUNDING)
        assertTrue("$where, tabs overlap: $bounds", bounds.zipWithNext().all { (tab, next) -> tab.bottom <= next.top })
        assertTrue("$where, out of the free height: $bounds", top.dp <= bounds.first().top && bounds.last().bottom <= (360 - bottom).dp)
        tabNames.forEachIndexed { index, name ->
            if (named) {
                requireWholeName(name)
                val words = compose.onNodeWithText(name, useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertTrue("$where, $name leaves its tab: $words", bounds[index].top <= words.top && words.bottom <= bounds[index].bottom)
            } else {
                compose.onAllNodesWithText(name).assertCountEquals(0)
                compose.onNodeWithContentDescription(name).assertExists()
            }
            if (index == SELECTED) tabs[index].assertIsSelected() else tabs[index].assertIsNotSelected()
        }
    }

    private fun showTheApp(fontScale: Float) = show(fontScale) {
        AppWindow(viewModels, TopLevelTabs.open[SELECTED], tabs = TopLevelTabs.open) {}
    }

    private fun requireRailAtTheUsualTextSize() {
        showTheApp(1f)
        requireRail(top = 0, bottom = 0, named = true)
        requireRail(top = 24, bottom = 24, named = true)
        requireRail(top = 28, bottom = 48, named = false)
        requireRail(top = 48, bottom = 48, named = false)
    }

    @Test
    fun aPhoneHeldSidewaysShowsEveryTabInTheRail() = requireRailAtTheUsualTextSize()

    @Test
    @Config(qualifiers = "ar-ldrtl-" + WindowSizes.COMPACT_HEIGHT)
    fun aPhoneHeldSidewaysShowsEveryTabInArabic() = requireRailAtTheUsualTextSize()

    @Test
    @Config(qualifiers = "ru-" + WindowSizes.COMPACT_HEIGHT)
    fun aPhoneHeldSidewaysShowsEveryTabInRussian() = requireRailAtTheUsualTextSize()

    @Test
    fun aPhoneHeldSidewaysShowsEveryTabAtTheLargestTextSize() {
        showTheApp(LARGEST)
        requireRail(top = 24, bottom = 0, named = true)
        requireRail(top = 24, bottom = 24, named = false)
        requireRail(top = 48, bottom = 48, named = false)
    }

    @Test
    fun theNamedTabsTakeTheRailWhereItHoldsThemAll() {
        fun tabs(freeDp: Float, fontScale: Float = 1f, window: WindowLayout = sideways) =
            shellNavigationFor(window, titled = true, tabs = 5, freeDp = freeDp, fontScale = fontScale)
        val usual = ShellNavigation(NavigationLayout.Rail, named = true)
        assertEquals(usual, tabs(344f))
        assertEquals(usual.copy(icon = 24.dp), tabs(343f))
        assertEquals(usual.copy(icon = 24.dp), tabs(304f))
        val lowest = tabs(264f)
        assertEquals(NavigationLayout.Rail to false, lowest.layout to lowest.named)
        // five tabs of 48 dp and Material's spaces need 264 dp: below that the bar has them
        assertEquals(ShellNavigation(NavigationLayout.BottomBar, named = true), tabs(263f))
        // a larger text needs more, up to the size that a tab's name grows to
        assertEquals(usual, tabs(368f, LARGEST))
        assertFalse(tabs(312f, LARGEST).named)

        assertEquals(ShellNavigation(NavigationLayout.BottomBar, named = true), tabs(312f, window = sideways.copy(tabletop = true)))
        assertEquals(ShellNavigation(NavigationLayout.BottomBar, named = true), tabs(866f, window = sideways.copy(widthDp = 411f, heightDp = 914f)))
    }

    @Test
    fun theTabsTheAppAlwaysHadStayAsTheyWere() {
        fun tabs(window: WindowLayout, freeDp: Float) = shellNavigationFor(window, titled = false, tabs = 4, freeDp = freeDp, fontScale = LARGEST)
        assertEquals(ShellNavigation(NavigationLayout.BottomBar, named = false), tabs(sideways, 360f))
        assertEquals(ShellNavigation(NavigationLayout.Rail, named = false), tabs(sideways.copy(widthDp = 1280f, heightDp = 800f), 752f))
    }

    private companion object {
        /** Bot, whose tab stands between others. */
        const val SELECTED = 2

        /** The camera's, at the window's left. */
        const val CUT_OUT = 48

        /** A pixel or two, where the heights of a tab's parts are rounded. */
        val ROUNDING: Dp = 1.dp
    }
}
