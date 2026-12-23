package com.bringyour.network.ui.kit

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.WindowFold
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * A list and what it opens (KitPanes): where each stands as something opens
 * and closes, what Back does, and what either keeps.
 */
@Config(qualifiers = WindowSizes.EXPANDED)
class KitPanesTest : ScreenshotTest() {

    private var opened by mutableStateOf<String?>(null)
    private var widthDp by mutableStateOf(1280)
    // an app that was ended comes back before it has read what was open
    private var reading by mutableStateOf(false)
    private var left = 0
    private lateinit var back: OnBackPressedDispatcher

    private fun show(hinge: WindowFold? = null) = compose.setContent { Page(hinge) }

    @Composable
    private fun Page(hinge: WindowFold? = null) {
        DisposableEffect(Unit) { onDispose { reading = true } }
        back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
        URNetworkTheme {
            CompositionLocalProvider(LocalWindowLayout provides LocalWindowLayout.current.copy(hinge = hinge)) {
                // what holds the page: a Back that reaches it leaves the page
                BackHandler { left++ }
                Box(Modifier.width(widthDp.dp).fillMaxHeight()) {
                    val item = opened.takeUnless { reading }
                    KitPanes(detail = if (item == null) null else ({ Detail(item) }), onCloseDetail = { opened = null }) { Things() }
                }
            }
        }
    }

    @Composable
    private fun Things() = KitScreen(title = "Things", onBack = {}) {
        var taps by remember { mutableStateOf(0) }
        KitColumn {
            group("taps") { KitRow("tapped $taps", onClick = { taps++ }) }
            rows(listOf("one", "two"), key = { it }) { KitRow(it, onClick = { opened = it }) }
        }
    }

    @Composable
    private fun Detail(item: String) = KitScreen(title = "about $item", onBack = { opened = null }) {
        // tied to its item, as a form is: that alone does not hold when a closed one comes back
        var note by rememberSaveable(item) { mutableStateOf("empty") }
        KitColumn { group("note") { KitRow("note $note", onClick = { note = "for $item" }) } }
    }

    private fun row(text: String) = compose.onNodeWithText(text)

    private fun rowCenter() = row("one").getUnclippedBoundsInRoot().let { (it.left + it.right).value / 2f }

    private fun pressBack() = compose.runOnIdle { back.onBackPressed() }

    @Test
    fun aWidePageIsOneColumnUntilSomethingOpens() {
        show()
        assertEquals("centered", 640f, rowCenter(), 1f)
        row("one").performClick()
        row("about one").assertIsDisplayed()
        assertTrue("the list at the start", row("one").getUnclippedBoundsInRoot().right <= 400.dp)
        pressBack()
        assertEquals("centered again", 640f, rowCenter(), 1f)
    }

    @Test
    fun theListIsTheSameOneBesideWhatItOpens() {
        show()
        row("tapped 0").performClick()
        row("one").performClick()
        row("tapped 1").assertIsDisplayed()
        row("tapped 1").performClick()
        pressBack()
        row("tapped 2").assertIsDisplayed()
    }

    @Test
    fun backClosesWhatIsOpenBeforeItLeavesThePage() {
        show()
        row("one").performClick()
        pressBack()
        row("about one").assertDoesNotExist()
        compose.runOnIdle { assertEquals("still on the page", 0, left) }
        pressBack()
        compose.runOnIdle { assertEquals(1, left) }
    }

    @Test
    fun whatIsOpenStaysOpenAcrossAResize() {
        show()
        row("one").performClick()
        row("note empty").performClick()
        widthDp = 411
        row("note for one").assertIsDisplayed()
        row("tapped 0").assertDoesNotExist()
        widthDp = 1280
        row("note for one").assertIsDisplayed()
        row("tapped 0").assertIsDisplayed()
    }

    @Test
    fun aClosedDetailLeavesNothingForTheNext() {
        show()
        for (width in listOf(1280, 411)) {
            widthDp = width
            row("one").performClick()
            row("note empty").performClick()
            row("note for one").assertIsDisplayed()
            pressBack()
            row("two").performClick()
            row("note empty").assertIsDisplayed()
            compose.runOnIdle { opened = null }
        }
    }

    @Test
    fun aDraftWaitsForItsPageAfterTheAppWasEnded() {
        val app = StateRestorationTester(compose)
        app.setContent { Page() }
        row("one").performClick()
        row("note empty").performClick()
        row("note for one").assertIsDisplayed()
        app.emulateSavedInstanceStateRestore()
        row("about one").assertDoesNotExist()
        reading = false
        row("note for one").assertIsDisplayed()
    }

    @Test
    fun aHalfOpenFoldKeepsTheListOnOneSide() {
        show(WindowFold(vertical = true, start = 630f, end = 650f, separating = true))
        assertTrue(row("one").getUnclippedBoundsInRoot().right <= 630.dp)
    }

    @Test
    fun aFlatFoldDoesNotSplitAPageWithNothingOpen() {
        show(WindowFold(vertical = true, start = 640f, end = 640f, separating = false))
        assertEquals(640f, rowCenter(), 1f)
    }
}
