package com.bringyour.network.ui.account.storage

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The join of the network's store on Storage. When the person's word may be sent is [StorageJoinModel]'s, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class StorageJoinFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val candidate = StorageJoinCandidate(
        "01000000-0000-0000-0000-000000000001", "01234".repeat(12), confirmed = false, declined = false, admitted = false, hosted = false, refused = "",
    )
    private var ui by mutableStateOf(
        StorageJoinUi(island = true, join = StorageJoin("02000000-0000-0000-0000-000000000002", joined = false, candidates = listOf(candidate))),
    )
    private val judged = mutableListOf<Pair<StorageJoinCandidate, Boolean>>()

    private val actions = object : StorageActions {
        override fun judgeJoin(shown: StorageJoinCandidate, matches: Boolean) {
            judged += shown to matches
        }
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun page() = compose.setContent {
        URNetworkTheme {
            StorageFrame(
                StorageUi(PageRead(KitShown(KitBody.Content)), StoragePlace(Sdk.SidecarStorageWhereIsland)),
                SidecarHostState.Online, actions, StorageLinks(), onBack = {}, join = ui,
            )
        }
    }

    private fun text(part: String): SemanticsNodeInteraction = compose.onNode(hasText(part, substring = true))

    private fun show(next: StorageJoinUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    @Test
    fun theNumberIsComparedAndThenThePhoneWaits() {
        page()
        text("000001").assertIsDisplayed()
        text("ur approve device 02000000-0000-0000-0000-000000000002").assertIsDisplayed()
        text("01234 01234 01234 01234").assertIsDisplayed()
        text("Doesn’t match").performClick()
        text("Numbers match").performClick()
        compose.runOnIdle { assertEquals(listOf(candidate to false, candidate to true), judged) }
        // the word is on its way
        show(ui.copy(sending = true))
        text("Doesn’t match").assertIsNotEnabled()
        show(ui.copy(sending = false, join = ui.join!!.copy(candidates = listOf(candidate.copy(confirmed = true)))))
        text("Waiting for that storage to admit this device").assertIsDisplayed()
        compose.onNodeWithText("Numbers match").assertDoesNotExist()
    }

    @Test
    fun aWordThatWasRefusedSaysWhy() {
        ui = ui.copy(refusal = StorageJoinRefusal(known = true, text = "the safety numbers differ"))
        page()
        text("the safety numbers differ").assertIsDisplayed()
        show(ui.copy(refusal = null, join = ui.join!!.copy(joined = true)))
        compose.onNodeWithText("Join your network’s storage").assertDoesNotExist()
    }
}
