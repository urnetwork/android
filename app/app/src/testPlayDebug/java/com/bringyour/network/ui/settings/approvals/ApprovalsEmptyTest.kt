package com.bringyour.network.ui.settings.approvals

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
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Test
import org.robolectric.annotation.Config

/** "Nothing waits for your approval." stands only where that is known. */
@Config(qualifiers = WindowSizes.COMPACT)
class ApprovalsEmptyTest : ScreenshotTest() {

    private var shown by mutableStateOf(KitShown(KitBody.Empty))
    private var memberAsks by mutableStateOf(false)

    @Test
    fun onlyAnAnswerOfNowSaysThatNothingWaits() {
        compose.setContent {
            URNetworkTheme {
                ApprovalsFrame(
                    ApprovalsUi(PageRead(shown), KitWindow(emptyList(), KitNewest.First)),
                    SidecarHostState.Online,
                    object : ApprovalsActions {},
                    onBack = {},
                    memberAsks = memberAsks,
                )
            }
        }
        requireSaid(nothing = true, offline = false, retries = 0)
        // an older answer that couldn't be read again
        compose.runOnIdle { shown = KitShown(KitBody.Empty, KitStale.Offline, retry = true) }
        requireSaid(nothing = false, offline = true, retries = 1)
        compose.runOnIdle { memberAsks = true }
        requireSaid(nothing = false, offline = true, retries = 1)
        // what a member asks for waits on the same page
        compose.runOnIdle { shown = KitShown(KitBody.Empty) }
        requireSaid(nothing = false, offline = false, retries = 0)
    }

    private fun requireSaid(nothing: Boolean, offline: Boolean, retries: Int) {
        compose.onAllNodesWithText("Nothing waits for your approval.").assertCountEquals(if (nothing) 1 else 0)
        compose.onAllNodesWithText("Offline").assertCountEquals(if (offline) 1 else 0)
        compose.onAllNodesWithText("Retry").assertCountEquals(retries)
    }
}
