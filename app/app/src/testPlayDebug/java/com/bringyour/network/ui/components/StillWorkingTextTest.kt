package com.bringyour.network.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertTrue
import org.junit.Test

class StillWorkingTextTest : ScreenshotTest() {

    /** It stands right under the button of its call, and touched it. */
    @Test
    fun theWordsKeepAGapToTheButtonAboveThem() {
        compose.setContent {
            URNetworkTheme {
                Column {
                    Box(Modifier.size(KitSpace.target).testTag("button"))
                    StillWorkingText(active = true, afterMillis = 0)
                }
            }
        }
        compose.waitForIdle()
        val button = compose.onNodeWithTag("button").getUnclippedBoundsInRoot()
        val words = compose.onNodeWithText("Still working…").getUnclippedBoundsInRoot()
        assertTrue("the words begin at ${words.top}, the button ends at ${button.bottom}", button.bottom + KitSpace.s <= words.top)
    }
}
