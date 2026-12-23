package com.bringyour.network.ui.shell

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.components.NavigationLayout
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LARGEST = 2f

/** The five named tabs on a narrow phone, and in the 360 dp of height that a phone held sideways has. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = WindowSizes.COMPACT_HEIGHT)
class ShellNavigationTest {

    @get:Rule
    val compose = createComposeRule()

    // a long one among them: Connect in Russian
    private val names = listOf("Подключить", "Burner", "Bot", "Support", "Account")
    private val sideways = WindowLayout(widthDp = 780f, heightDp = 360f, tabletop = false, hinge = null)
    private lateinit var view: View

    private fun show(fontScale: Float, content: @Composable () -> Unit) = compose.setContent {
        view = LocalView.current
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            URNetworkTheme(content = content)
        }
    }

    private fun setBars(top: Int = 0, bottom: Int = 0, cutOutAtTheStart: Int = 0) {
        fun px(dp: Int) = (dp * view.resources.displayMetrics.density).toInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, px(top), 0, px(bottom)))
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(px(cutOutAtTheStart), 0, 0, 0))
            .build()
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view.rootView, insets) }
        compose.waitForIdle()
    }

    private fun requireWholeNames() {
        for (name in names) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(name, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(name, 1, layouts.single().lineCount)
            assertFalse("$name is cut off", layouts.single().isLineEllipsized(0))
        }
    }

    @Test
    fun aNameIsWholeOnOneLineAtTheLargestTextSize() {
        show(LARGEST) {
            NavigationBar(Modifier.width(360.dp)) {
                names.forEach { name ->
                    NavigationBarItem(selected = false, onClick = {}, icon = { Box(Modifier.size(24.dp)) }, label = { ShellTabName(name) })
                }
            }
        }
        requireWholeNames()
    }

    // Material's own rail, which the rule reckons with
    @Test
    fun aPhoneHeldSidewaysShowsEveryNamedTabInTheRail() {
        show(LARGEST) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail {
                    names.forEachIndexed { index, name ->
                        NavigationRailItem(
                            selected = false,
                            onClick = {},
                            icon = { Box(Modifier.size(24.dp).testTag("icon$index")) },
                            label = { ShellTabName(name) },
                            modifier = Modifier.testTag("tab$index"),
                        )
                    }
                }
            }
        }
        setBars(top = 24, cutOutAtTheStart = 40)
        val first = compose.onNodeWithTag("tab0").getUnclippedBoundsInRoot()
        val last = compose.onNodeWithTag("tab4").getUnclippedBoundsInRoot()
        assertTrue("under the status bar: $first", 24.dp <= first.top)
        assertTrue("below the window: $last", last.bottom <= 360.dp)
        assertEquals("what the rule reckons", namedRailHeightDp(5, LARGEST), (last.bottom - first.top).value + 8f, 1f)
        for (index in names.indices) {
            val icon = compose.onNodeWithTag("icon$index", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("under the cut-out: $icon", 40.dp <= icon.left)
        }
        requireWholeNames()
    }

    @Test
    fun theNamedTabsTakeTheRailWhereItHoldsThemAll() {
        val chosen = mutableMapOf<String, NavigationLayout>()
        fun rail(name: String, isRail: Boolean) =
            assertEquals(name, if (isRail) NavigationLayout.Rail else NavigationLayout.BottomBar, chosen[name])
        compose.setContent {
            view = LocalView.current
            val density = LocalDensity.current.density
            for ((size, fontScale) in listOf("usual" to 1f, "largest" to LARGEST)) {
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    chosen["$size text"] = shellNavigationLayout(sideways, titled = true, tabs = 5)
                    chosen["$size text, today's tabs"] = shellNavigationLayout(sideways, titled = false, tabs = 4)
                    chosen["$size text, tabletop"] = shellNavigationLayout(sideways.copy(tabletop = true), titled = true, tabs = 5)
                    chosen["$size text, upright"] = shellNavigationLayout(sideways.copy(widthDp = 411f, heightDp = 914f), titled = true, tabs = 5)
                    chosen["$size text, a tablet"] = shellNavigationLayout(sideways.copy(widthDp = 1280f, heightDp = 800f), titled = false, tabs = 4)
                }
            }
        }
        // the system's buttons at the side, then its gesture line below
        for ((bottom, largest) in listOf(0 to true, 24 to false)) {
            setBars(top = 24, bottom = bottom, cutOutAtTheStart = 40)
            rail("usual text", true)
            rail("largest text", largest)
            for (size in listOf("usual", "largest")) {
                rail("$size text, today's tabs", false)
                rail("$size text, tabletop", false)
                rail("$size text, upright", false)
                rail("$size text, a tablet", true)
            }
        }
    }
}
