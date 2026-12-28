package com.bringyour.network.ui.settings.disclosures

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** A disclosure that has no name goes by its own sentence, once, and never by its id. */
@Config(qualifiers = WindowSizes.COMPACT)
class UnnamedDisclosureTest : ScreenshotTest() {

    private val read = PageRead(KitShown(KitBody.Content))
    private val row = DisclosureRow(KEY, Sdk.SidecarDisclosureGroupPerson, ID, "", SENTENCE, Sdk.SidecarDisclosureNeeded)
    private val text = DisclosureUi(1, ID, 3, 1, "en", "", SENTENCE, emptyList(), emptyList(), "", acknowledged = false)

    private var detail by mutableStateOf<DisclosureDetail?>(null)

    @Test
    fun itsSentenceIsItsName() {
        compose.setContent {
            URNetworkTheme {
                DisclosuresFrame(
                    DisclosuresUi(read, read, KitWindow(listOf(row), KitNewest.First), detail),
                    SidecarHostState.Online, object : DisclosuresActions {}, onBack = {},
                )
            }
        }
        compose.onAllNodesWithText(SENTENCE).assertCountEquals(1)
        compose.onAllNodesWithText(ID).assertCountEquals(0)
        compose.runOnIdle {
            detail = DisclosureDetail(1, KEY, Sdk.SidecarDisclosureGroupPerson, Sdk.SidecarDisclosureNeeded, text, canAcknowledge = true)
        }
        compose.onAllNodesWithText(SENTENCE).assertCountEquals(1)
        compose.onAllNodesWithText(ID).assertCountEquals(0)
    }

    private companion object {
        const val KEY = "person:search:web"
        const val ID = "search:web"
        const val SENTENCE = "What you search for goes to this service, with nothing that says who asked."
    }
}
