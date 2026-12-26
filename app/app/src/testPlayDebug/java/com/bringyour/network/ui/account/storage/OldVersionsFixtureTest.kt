package com.bringyour.network.ui.account.storage

import android.app.Application
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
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

/** Deleting old versions of files (ST19): only after a check, with what stays in view, and with nothing chosen for the person. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class OldVersionsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val place = OldVersionsPlace("p1", "Documents")
    private val folder = OldVersionsFolder(
        place, content,
        rows = listOf(
            OldVersionsRow("Films", "Films", isFolder = true, fileCount = 3, versionCount = 12, byteCount = 4_000_000_000),
            OldVersionsRow("report.odt", "report.odt", versionCount = 7, byteCount = 9_000_000),
        ),
    )
    private val check = OldVersionsChoice(
        "report.odt", checkKey = "c1", files = listOf(OldVersionsFile("report.odt", 7)), fileCount = 1, versionCount = 7,
        freedByteCount = 9_000_000, stayIds = listOf(Sdk.SidecarOldVersionsStaySmallFiles, Sdk.SidecarOldVersionsStayOffline),
        confirmName = "report.odt",
    )
    private var ui by mutableStateOf(OldVersionsUi(content, listOf(place), folder = folder))
    private val asked = mutableListOf<String>()

    private val actions = object : OldVersionsActions {
        override fun openPlace(key: String) {
            asked += "place $key"
        }

        override fun closePlace() {
            asked += "places"
        }

        override fun openFolder(path: String) {
            asked += "folder $path"
        }

        override fun choose(path: String, isFolder: Boolean) {
            asked += "choose $path $isFolder"
        }

        override fun setWhen(whenId: String) {
            asked += "when $whenId"
        }

        // as the sdk has it: the time was said, and each text is exactly the one shown
        override fun canDelete(checkKey: String, typedName: String, typedWord: String): Boolean {
            val choice = ui.choice ?: return false
            return checkKey == choice.checkKey && choice.whenId.isNotEmpty() && typedName == choice.confirmName && typedWord == choice.confirmWord
        }

        override fun delete(checkKey: String, typedName: String, typedWord: String) {
            asked += "delete $checkKey [$typedName] [$typedWord]"
        }

        override fun stopDeletion(key: String) {
            asked += "stop $key"
        }
    }

    @Before
    fun setUp() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(@StringRes id: Int, vararg of: Any) = application.getString(id, *of)

    private fun page() = compose.setContent { URNetworkTheme { OldVersionsFrame(ui, SidecarHostState.Online, actions, onBack = { asked += "back" }) } }

    private fun button(@StringRes name: Int) = compose.onNode(hasText(words(name)) and hasClickAction() and !isSelectable())

    @Test
    fun aRowOnlyChecks() {
        page()
        compose.onNodeWithText("report.odt").performClick()
        compose.onNodeWithText("Films").performClick()
        compose.runOnIdle { assertEquals(listOf("choose report.odt false", "folder Films"), asked) }
    }

    @Test
    fun whatStaysStandsBeforeTheButtonAndNothingIsChosen() {
        ui = ui.copy(choice = check)
        page()
        compose.onNodeWithText(words(R.string.old_versions_stays_small_files)).assertExists()
        compose.onNodeWithText(words(R.string.old_versions_stays_offline_devices)).assertExists()
        for (choice in listOf(R.string.old_versions_when_week, R.string.old_versions_when_now)) {
            compose.onNode(hasText(words(choice)) and isSelectable()).assertIsNotSelected()
        }
        button(R.string.old_versions_delete).assertIsNotEnabled()

        // the name alone is not enough: nobody said when
        compose.onNode(hasSetTextAction()).performTextInput("report.odt")
        button(R.string.old_versions_delete).assertIsNotEnabled()
        compose.onNode(hasText(words(R.string.old_versions_when_week)) and isSelectable()).performClick()
        compose.runOnIdle { ui = ui.copy(choice = check.copy(whenId = Sdk.SidecarOldVersionsWhenWeek)) }
        button(R.string.old_versions_delete).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("when week", "delete c1 [report.odt] []"), asked) }
    }

    @Test
    fun changesThatNoOtherDeviceHasAreSaidBeforeTheYes() {
        fun line(count: Int) = application.resources.getQuantityString(R.plurals.old_versions_unsent, count, count)
        ui = ui.copy(choice = check)
        page()
        compose.onNodeWithText(line(0), substring = true).assertDoesNotExist()
        for (count in listOf(1, 3)) {
            compose.runOnIdle { ui = ui.copy(choice = check.copy(unsentCount = count.toLong())) }
            // it stands there without anything being opened first
            compose.onNodeWithText(line(count), substring = true).assertExists()
        }
    }

    @Test
    fun whatWasTypedIsSentAsItWasTyped() {
        ui = ui.copy(choice = check.copy(whenId = Sdk.SidecarOldVersionsWhenWeek))
        page()
        compose.onNode(hasSetTextAction()).performTextInput("report.odt ")
        button(R.string.old_versions_delete).assertIsNotEnabled()
        // a check made again asks for the name again
        compose.runOnIdle { ui = ui.copy(choice = check.copy(checkKey = "c2", whenId = Sdk.SidecarOldVersionsWhenWeek)) }
        compose.onNode(hasSetTextAction()).assertTextContains("")
        button(R.string.old_versions_delete).assertIsNotEnabled()
    }

    @Test
    fun whatThisAppCannotSayCannotBeDeleted() {
        ui = ui.copy(choice = check.copy(whenId = Sdk.SidecarOldVersionsWhenWeek, stayIds = check.stayIds + "later"))
        page()
        compose.onNode(hasSetTextAction()).performTextInput("report.odt")
        compose.onNodeWithText(words(R.string.old_versions_stays_unknown)).assertExists()
        button(R.string.old_versions_delete).assertIsNotEnabled()
    }

    @Test
    fun aCheckThatNoLongerHoldsIsMadeAgain() {
        ui = ui.copy(choice = OldVersionsChoice("Films", isFolder = true, errorId = Sdk.SidecarOldVersionsErrorChanged, partly = true))
        page()
        compose.onAllNodesWithText(words(R.string.old_versions_delete)).assertCountEquals(0)
        compose.onNodeWithText(words(R.string.old_versions_partly), substring = true).assertExists()
        button(R.string.compute_pay_check).performClick()
        compose.runOnIdle { assertEquals(listOf("choose Films true"), asked) }
    }

    @Test
    fun anAdminsPlaceOffersNoDeletion() {
        ui = ui.copy(folder = folder.copy(place = place.copy(locked = true)))
        page()
        compose.onNodeWithText(words(R.string.old_versions_locked)).assertExists()
        compose.onNodeWithText("report.odt").performClick()
        compose.onNodeWithContentDescription("report.odt").assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList<String>(), asked) }
    }

    @Test
    fun aDeletionIsStoppedAfterTheQuestion() {
        val waits = OldVersionsDeletion("d1", Sdk.SidecarOldVersionsStatePending, runsAtMillis = 1_798_156_800_000, canStop = true, paths = listOf("Films/a.mkv"))
        ui = ui.copy(deletions = listOf(waits, OldVersionsDeletion("d2", Sdk.SidecarOldVersionsStateDone, freedByteCount = 5_000_000)))
        page()
        button(R.string.old_versions_stop).performClick()
        compose.runOnIdle { assertEquals(emptyList<String>(), asked) }
        button(R.string.old_versions_stop_yes).performClick()
        compose.runOnIdle { assertEquals(listOf("stop d1"), asked) }
        compose.onAllNodesWithText(words(R.string.old_versions_stop_title)).assertCountEquals(0)
    }
}
