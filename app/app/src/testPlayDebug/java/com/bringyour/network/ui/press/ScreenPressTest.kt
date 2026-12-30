package com.bringyour.network.ui.press

import android.app.Application
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitSaid
import org.junit.Assert.assertEquals
import org.robolectric.annotation.Config

/**
 * A screen of a main thing of Sidecar, drawn from a stand-in state: a person's press makes the row's call of the screen's actions, and
 * the page says what came of it, and why where it was refused. The calls themselves are the journeys' to prove.
 */
@Config(qualifiers = WindowSizes.COMPACT)
abstract class ScreenPressTest : ScreenshotTest() {

    protected val calls = mutableListOf<String>()

    protected fun called(vararg expected: String) = compose.runOnIdle {
        assertEquals(expected.toList(), calls.toList())
        calls.clear()
    }

    protected val application: Application get() = ApplicationProvider.getApplicationContext()

    protected fun words(@StringRes id: Int, vararg values: Any): String = application.getString(id, *values)

    protected fun counted(@PluralsRes id: Int, count: Int, vararg values: Any): String =
        application.resources.getQuantityString(id, count, *values.ifEmpty { arrayOf(count) })

    protected fun set(change: () -> Unit) = compose.runOnIdle(change)

    // a list composes only what is in view
    private fun at(matcher: SemanticsMatcher): SemanticsMatcher {
        compose.waitForIdle()
        if (compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty() && compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty()) {
            runCatching { compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(matcher) }
        }
        return matcher
    }

    protected fun node(matcher: SemanticsMatcher): SemanticsNodeInteraction = compose.onNode(at(matcher))

    protected fun says(text: String) {
        compose.onAllNodes(at(kitSaid(text))).onFirst().assertExists()
    }

    protected fun says(@StringRes id: Int, vararg values: Any) = says(words(id, *values))

    protected fun saysNot(text: String) {
        compose.onNode(kitSaid(text)).assertDoesNotExist()
    }

    protected fun saysNot(@StringRes id: Int, vararg values: Any) = saysNot(words(id, *values))

    /** The button or row with exactly [label]: the last one, which is a question's own where one is open. */
    protected fun press(label: String) {
        compose.onAllNodes(at(hasText(label) and hasClickAction())).onLast().performClick()
    }

    protected fun press(@StringRes id: Int, vararg values: Any) = press(words(id, *values))

    // a press right after the buttons changed counts for nothing
    protected fun settle() = compose.mainClock.advanceTimeBy(1_100)

    internal fun shown(body: KitBody = KitBody.Content, errorId: String = "") = PageRead(KitShown(body), errorId = errorId)
}
