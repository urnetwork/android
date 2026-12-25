package com.bringyour.network.ui.burner.group

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.AddressForm
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** A new group (B15) is made with the name that stands in its field. */
@Config(qualifiers = WindowSizes.COMPACT)
class NewGroupNameTest : ScreenshotTest() {
    // the controller of before ended while the app was away, and its page was an outline until the next one had read
    @Test
    fun theNextControllerIsToldTheName() {
        val form = NewGroupUi(read = PageRead(KitShown(KitBody.Content)), offered = true, form = AddressForm())
        var ui by mutableStateOf<NewGroupUi?>(form)
        val told = mutableListOf<String>()
        compose.setContent {
            URNetworkTheme {
                NewGroupFrame(ui, SidecarHostState.Online, object : NewGroupActions { override fun editName(text: String) { told += text } }, onBack = {})
            }
        }
        val name = compose.onAllNodes(hasSetTextAction())[1]
        name.performTextInput("Launch")
        compose.runOnIdle { assertEquals(listOf("Launch"), told) }
        compose.runOnIdle { ui = null }
        compose.runOnIdle { ui = form }
        name.assertTextContains("Launch")
        compose.runOnIdle { assertEquals(listOf("Launch", "Launch"), told) }
    }
}
