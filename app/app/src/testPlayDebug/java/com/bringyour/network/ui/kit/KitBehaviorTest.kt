package com.bringyour.network.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * What the kit does under a finger and a screen reader: what a tap on a row
 * is, how a group folds, and where a windowed list stands as its rows come,
 * go and grow.
 */
@Config(qualifiers = WindowSizes.COMPACT)
class KitBehaviorTest : ScreenshotTest() {

    @Test
    fun aTapAnywhereOnASwitchRowTurnsIt() {
        var on by mutableStateOf(false)
        compose.setContent {
            URNetworkTheme { KitGroup { KitRow("TEE only", supporting = "Remote models only", end = KitEnd.Switch(on) { on = it }) } }
        }
        // one control to a screen reader: the row, a switch with its words
        compose.onAllNodes(isToggleable()).assertCountEquals(1)
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertIsOff()
        compose.onNodeWithText("TEE only").performClick()
        compose.runOnIdle { assertTrue(on) }
    }

    // what is switched on is a person's word for the sentence: none of it is out of sight
    @Test
    fun aSwitchRowsSentenceIsNeverCutAtAnyTextSize() {
        val sentence = "I compared the safety number with the other device, and both show the same one"
        var scale by mutableStateOf(1f)
        var end by mutableStateOf<KitEnd>(KitEnd.Switch(false) {})
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                URNetworkTheme { KitGroup { KitRow(sentence, end = end) } }
            }
        }
        fun layout(): TextLayoutResult = mutableListOf<TextLayoutResult>().also { found ->
            compose.onNodeWithText(sentence, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(found) }
        }.single()
        for (size in listOf(1f, 2f)) {
            compose.runOnIdle { scale = size }
            compose.runOnIdle {}
            assertFalse("at $size", layout().hasVisualOverflow)
            assertTrue("at $size", 1 < layout().lineCount)
        }
        // a place to go keeps its one line
        compose.runOnIdle {
            scale = 1f
            end = KitEnd.Go()
        }
        compose.runOnIdle {}
        assertEquals(1, layout().lineCount)
    }

    @Test
    fun aRowWithOneActionIsThatAction() {
        var switched = 0
        compose.setContent {
            URNetworkTheme { KitGroup { KitRow("notes", supporting = "Another device", end = KitEnd.Act(KitAction("Switch", onClick = { switched++ }))) } }
        }
        compose.onAllNodes(hasClickAction()).assertCountEquals(1)
        compose.onNodeWithText("notes").performClick()
        compose.runOnIdle { assertEquals(1, switched) }
    }

    @Test
    fun aMenusSettingSaysWhetherItIsOn() {
        var on by mutableStateOf(false)
        compose.setContent {
            URNetworkTheme {
                KitMenuButton(
                    listOf(
                        KitAction("Send when approved", checked = on) { on = !on },
                        KitAction("Discard", danger = true) {},
                    ),
                    label = "More options",
                )
            }
        }
        val menu = compose.onNodeWithContentDescription("More options")
        val setting = compose.onNodeWithText("Send when approved")
        menu.performClick()
        // the setting alone is on or off, a plain action is neither
        compose.onAllNodes(isToggleable()).assertCountEquals(1)
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox) and hasText("Send when approved")).assertIsOff()
        setting.performClick()
        compose.runOnIdle { assertTrue(on) }
        setting.assertDoesNotExist()
        menu.performClick()
        setting.assertIsOn()
    }

    @Test
    fun aFoldedGroupOpensAtItsName() {
        val sections = listOf(
            KitSection("today", "Today", List(10) { "a$it" }),
            KitSection("earlier", "Earlier", List(10) { "b$it" }),
        )
        compose.setContent {
            URNetworkTheme {
                val folds = rememberKitFolds(20, wide = false)
                KitColumn { sections(sections, folds, key = { it }) { KitRow(it) } }
            }
        }
        compose.onAllNodesWithText("b0").assertCountEquals(0)
        compose.onNodeWithText("Today (10)").performClick()
        compose.onAllNodesWithText("a0").assertCountEquals(0)
        compose.onNodeWithText("Earlier (10)").performClick()
        compose.onNodeWithText("b0").assertExists()
    }

    @Test
    fun aPageThatEndsAsksForTheNextOnceShown() {
        var asked = 0
        compose.setContent {
            URNetworkTheme { KitColumn { rows(List(3) { it }, key = { it }) { KitRow("item $it") }; more(KitMore.Ready, "Failed") { asked++ } } }
        }
        compose.runOnIdle { assertEquals(1, asked) }
    }

    // a computer with its limits and its models, on the page of the person's plans
    private fun requireUnderOneAnother() {
        val (first, second) = listOf("Dana's Mac", "Gemini 4 Pro").map { compose.onNodeWithText(it, useUnmergedTree = true).getUnclippedBoundsInRoot() }
        assertTrue("$first, $second", first.bottom <= second.top)
    }

    @Test
    fun aThingOfTwoRowsShowsThemUnderOneAnother() {
        compose.setContent {
            URNetworkTheme { KitColumn { rows(listOf("mac"), key = { it }) { KitRow("Dana's Mac"); KitRow("Gemini 4 Pro") } } }
        }
        requireUnderOneAnother()
    }

    @Test
    fun aThingOfTwoRowsShowsThemUnderOneAnotherInAWindowedList() {
        compose.setContent {
            URNetworkTheme {
                KitWindowList(KitWindow(listOf(Line(1)), KitNewest.First), "Failed", onOlder = {}, onNewer = {}) { KitRow("Dana's Mac"); KitRow("Gemini 4 Pro") }
            }
        }
        requireUnderOneAnother()
    }

    private data class Line(val id: Int, val lines: Int = 1) : KitRowValue {
        override val key get() = "line:$id"
    }

    private var window by mutableStateOf(KitWindow<Line>(listOf(), KitNewest.Last))
    private var height by mutableStateOf(600)
    private var older = 0
    private var newer = 0
    private val following = mutableListOf<Boolean>()
    private lateinit var state: KitWindowState

    private fun lines(range: IntRange) = range.map { Line(it) }

    private fun held(rows: List<Line>, older: KitMore = KitMore.End, newer: KitMore = KitMore.End, newest: KitNewest = KitNewest.Last) =
        KitWindow(rows, newest, older, newer, version = window.version + 1)

    private fun thread(head: KitColumnScope.() -> Unit = {}) = compose.setContent {
        URNetworkTheme {
            state = rememberKitWindowState()
            Box(Modifier.fillMaxWidth().height(height.dp)) {
                KitWindowList(
                    window, "Older messages couldn’t be read.", { older++ }, { newer++ },
                    state = state, onFollowing = { following += it }, onCard = false, head = head,
                ) {
                    Text("line ${it.id}", Modifier.height((it.lines * 60).dp))
                }
            }
        }
    }

    private fun top(id: Int) = compose.onNodeWithText("line $id").getUnclippedBoundsInRoot().top.value

    private fun list() = compose.onNode(hasScrollAction())

    @Test
    fun aThreadOpensAtItsNewestAndFollowsIt() {
        window = held(lines(1..40))
        thread()
        compose.onNodeWithText("line 40").assertIsDisplayed()
        window = held(lines(1..42))
        compose.onNodeWithText("line 42").assertIsDisplayed()
        // the newest grows as its text arrives, past the height of the view, and its end stays in view
        for (grown in listOf(3, 9, 14)) {
            window = held(lines(1..41) + Line(42, grown))
            compose.waitForIdle()
            assertFalse("$grown", state.list.canScrollForward)
        }
        // the keyboard takes part of the view
        height = 300
        compose.waitForIdle()
        assertFalse(state.list.canScrollForward)
        assertTrue(state.following)
    }

    @Test
    fun aShortThreadStandsAtItsEndAndItsHeadAtTheTop() {
        window = held(lines(1..2))
        thread { block("head") { Text("what may be sent") } }
        fun bounds(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot()
        val head = bounds("what may be sent").top
        val end = bounds("line 2").bottom
        assertTrue("the head at the top, $head", head.value < 60)
        assertTrue("the newest at the end, $end", 520 < end.value)
        window = held(lines(1..3))
        assertEquals(end.value, bounds("line 3").bottom.value, 0.5f)
        assertEquals(head.value, bounds("what may be sent").top.value, 0.5f)
        // a search that finds nothing moves neither
        window = held(listOf())
        assertEquals(head.value, bounds("what may be sent").top.value, 0.5f)
    }

    @Test
    fun aThreadStaysWhereItIsReadWhileTheNewestArrives() {
        window = held(lines(1..40))
        thread()
        list().performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertFalse(state.following)
        val seen = state.list.layoutInfo.visibleItemsInfo.first { 0 <= it.offset }.key.toString().substringAfter(':').toInt()
        val at = top(seen)
        window = held(lines(1..39) + Line(40, 8) + lines(41..45))
        assertEquals(at, top(seen), 0.5f)
        // back at the end, it follows again
        repeat(8) { list().performTouchInput { swipeUp() } }
        compose.runOnIdle { assertTrue(state.following) }
        // the controller heard of each: it keeps the rows being read meanwhile
        assertEquals(listOf(true, false, true), following)
        window = held(window.rows + lines(46..46))
        compose.onNodeWithText("line 46").assertIsDisplayed()
    }

    @Test
    fun olderRowsComeOverTheOneBeingRead() {
        window = held(lines(101..140), older = KitMore.Ready)
        thread()
        compose.runOnIdle { assertEquals(0, older) }
        // to the very top, where the line for the older rows is in view
        repeat(12) { list().performTouchInput { swipeDown() } }
        compose.runOnIdle { assertEquals(1, older) }
        val at = top(101)
        window = window.copy(older = KitMore.Loading)
        assertEquals(at, top(101), 0.5f)
        window = held(lines(61..140), older = KitMore.Ready)
        assertEquals(at, top(101), 0.5f)
        compose.runOnIdle { assertEquals("not near the top any more", 1, older) }
        // the controller drops the newest and says so, and the row being read doesn't move
        window = held(lines(61..120), older = KitMore.Ready, newer = KitMore.Ready)
        assertEquals(at, top(101), 0.5f)
        assertFalse(state.following)
    }

    @Test
    fun theEndOfAWindowIsNotTheNewest() {
        window = held(lines(1..40))
        thread()
        repeat(4) { list().performTouchInput { swipeDown() } }
        window = held(lines(1..40), newer = KitMore.Ready)
        compose.runOnIdle { assertEquals("not near the end", 0, newer) }
        repeat(12) { list().performTouchInput { swipeUp() } }
        compose.runOnIdle {
            assertTrue("asked near the end", 0 < newer)
            assertFalse(state.following)
        }
        val at = top(40)
        window = held(lines(11..60), newer = KitMore.Ready)
        assertEquals("the next rows come under it", at, top(40), 0.5f)
    }

    @Test
    fun aMailboxFollowsItsTopAndKeepsAReadersPlace() {
        window = held(lines(1..40), newest = KitNewest.First)
        thread()
        assertTrue(state.following)
        window = held(lines(0..40), newest = KitNewest.First)
        compose.onNodeWithText("line 0").assertIsDisplayed()
        list().performScrollToKey("line:20")
        compose.runOnIdle { assertFalse(state.following) }
        val at = top(20)
        window = held(lines(-3..40), newest = KitNewest.First)
        assertEquals(at, top(20), 0.5f)
    }

    @Test
    fun rowsThatCouldNotBeReadLeaveTheOthersAndOfferRetry() {
        window = held(lines(1..4), older = KitMore.Failed)
        thread()
        compose.onNodeWithText("line 1").assertIsDisplayed()
        compose.runOnIdle { assertEquals("not by itself", 0, older) }
        compose.onNodeWithText("Retry").performClick()
        compose.runOnIdle { assertEquals(1, older) }
    }
}
