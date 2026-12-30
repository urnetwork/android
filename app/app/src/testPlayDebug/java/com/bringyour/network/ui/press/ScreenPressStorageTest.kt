package com.bringyour.network.ui.press

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.storage.OldVersionsActions
import com.bringyour.network.ui.account.storage.OldVersionsChoice
import com.bringyour.network.ui.account.storage.OldVersionsFile
import com.bringyour.network.ui.account.storage.OldVersionsFolder
import com.bringyour.network.ui.account.storage.OldVersionsFrame
import com.bringyour.network.ui.account.storage.OldVersionsPlace
import com.bringyour.network.ui.account.storage.OldVersionsRow
import com.bringyour.network.ui.account.storage.OldVersionsUi
import com.bringyour.network.ui.account.storage.StorageActions
import com.bringyour.network.ui.account.storage.StorageCopiesActions
import com.bringyour.network.ui.account.storage.StorageCopiesFrame
import com.bringyour.network.ui.account.storage.StorageCopiesUi
import com.bringyour.network.ui.account.storage.StorageCopyRow
import com.bringyour.network.ui.account.storage.StorageFrame
import com.bringyour.network.ui.account.storage.StorageLinks
import com.bringyour.network.ui.account.storage.StorageMoveActions
import com.bringyour.network.ui.account.storage.StorageMoveFrame
import com.bringyour.network.ui.account.storage.StorageMoveSamples
import com.bringyour.network.ui.account.storage.StorageMoveUi
import com.bringyour.network.ui.account.storage.StoragePart
import com.bringyour.network.ui.account.storage.StoragePlace
import com.bringyour.network.ui.account.storage.StorageUi
import com.bringyour.network.ui.account.storage.TakeoutActions
import com.bringyour.network.ui.account.storage.TakeoutFrame
import com.bringyour.network.ui.account.storage.TakeoutPress
import com.bringyour.network.ui.account.storage.TakeoutUi
import com.bringyour.network.ui.account.storage.Move
import com.bringyour.network.ui.account.storage.MovePlace
import com.bringyour.network.ui.account.storage.StorageButton
import com.bringyour.network.ui.bot.balance.actionsStandIn
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The main things of storage. */
@Config(qualifiers = "en-rUS-w411dp-h1600dp")
class ScreenPressStorageTest : ScreenPressTest() {

    @Test
    fun aCopyOfEverythingIsBegunAndARefusalIsSaid() {
        val ready = TakeoutUi(shown(), stateId = Sdk.SidecarTakeoutStateReady, byteCount = 3_000_000_000)
        var pressed by mutableStateOf(TakeoutPress())
        val actions = actionsStandIn(TakeoutActions::class.java) { name, _ -> calls += name }
        compose.setContent { URNetworkTheme { TakeoutFrame(ready, SidecarHostState.Online, pressed, actions, onBack = {}) } }
        press(R.string.takeout_begin)
        called("pick")
        set { pressed = TakeoutPress(refused = true) }
        says(R.string.takeout_error_unlock)
    }

    @Test
    fun whatIsStoredAndWhereIsShownAndOldVersionsAreDeleted() {
        val stored = StorageUi(shown(), where = StoragePlace(Sdk.SidecarStorageWhereHosted), part = StoragePart(Sdk.SidecarStoragePartCache, usedByteCount = 2_000_000_000))
        val place = OldVersionsPlace("p1", "Documents")
        val folder = OldVersionsFolder(place, shown(), rows = listOf(OldVersionsRow("report.odt", "report.odt", versionCount = 7, byteCount = 9_000_000)))
        val checked = OldVersionsChoice(
            "report.odt", checkKey = "c1", files = listOf(OldVersionsFile("report.odt", 7)), fileCount = 1, versionCount = 7, freedByteCount = 9_000_000,
            whenId = Sdk.SidecarOldVersionsWhenWeek, confirmName = "report.odt",
        )
        val versions = OldVersionsUi(shown(), listOf(place), folder = folder)
        var opened by mutableStateOf(false)
        var ui by mutableStateOf(versions)
        val actions = object : OldVersionsActions {
            override fun choose(path: String, isFolder: Boolean) { calls += "check $path" }
            override fun canDelete(checkKey: String, typedName: String, typedWord: String) = typedName == "report.odt"
            override fun delete(checkKey: String, typedName: String, typedWord: String) { calls += "delete $checkKey $typedName" }
        }
        compose.setContent {
            URNetworkTheme {
                if (opened) {
                    OldVersionsFrame(ui, SidecarHostState.Online, actions, onBack = {})
                } else {
                    StorageFrame(stored, SidecarHostState.Online, object : StorageActions {}, StorageLinks(oldVersions = { opened = true }), onBack = {})
                }
            }
        }
        says(R.string.storage_hosted)
        says(R.string.storage_part_cache)
        press(R.string.old_versions_title)
        node(hasText("report.odt")).performClick()
        called("check report.odt")
        set { ui = versions.copy(choice = checked) }
        compose.onNode(hasSetTextAction()).performTextInput("report.odt")
        compose.onNode(hasText(words(R.string.old_versions_delete)) and hasClickAction() and !isSelectable()).performClick()
        called("delete c1 report.odt")
        set { ui = versions.copy(choice = OldVersionsChoice("report.odt", errorId = Sdk.SidecarOldVersionsErrorChanged, partly = true)) }
        says(R.string.old_versions_partly)
    }

    @Test
    fun howMuchThisDeviceKeepsIsSetAndARefusalIsSaid() {
        val part = StoragePart(Sdk.SidecarStoragePartStore, usedByteCount = 2_000_000_000, capByteCount = 10_000_000_000, capChoices = listOf(0, 10_000_000_000))
        val stored = StorageUi(shown(), where = StoragePlace(Sdk.SidecarStorageWhereIsland), part = part)
        var ui by mutableStateOf(stored)
        val actions = object : StorageActions {
            override fun saveCap(part: StoragePart, byteCount: Long) { calls += "cap ${part.id} $byteCount" }
            override fun dismissNotice() { calls += "dismiss" }
        }
        compose.setContent { URNetworkTheme { StorageFrame(ui, SidecarHostState.Online, actions, StorageLinks(), onBack = {}) } }
        press(R.string.storage_part_store)
        press(R.string.storage_cap_none)
        press(R.string.save)
        called("cap ${Sdk.SidecarStoragePartStore} 0")
        set { ui = stored.copy(noticeId = Sdk.SidecarStorageNoticeRefused) }
        says(R.string.storage_act_refused)
    }

    @Test
    fun aFullCopyIsKeptAndARefusalIsSaid() {
        val copies = StorageCopiesUi(
            shown(), offered = true, holderName = "nas",
            rows = listOf(StorageCopyRow("c", Sdk.SidecarStorageCopyGroupOther, "desk", actionId = Sdk.SidecarStorageCopyActionAdd)),
        )
        var ui by mutableStateOf(copies)
        val actions = actionsStandIn(StorageCopiesActions::class.java) { name, values -> calls += "$name ${values.joinToString()}".trim() }
        compose.setContent { URNetworkTheme { StorageCopiesFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        press(R.string.storage_copy_add)
        called("add c")
        set { ui = copies.copy(noticeId = Sdk.SidecarStorageNoticeRefused) }
        says(R.string.storage_act_refused)
    }

    private val moves = object : StorageMoveActions {
        override fun press(move: Move, button: StorageButton) { calls += "press ${button.actionId}" }
        override fun choosePlace(place: MovePlace) { calls += "place ${place.key}" }
    }

    @Test
    fun theStorageIsMovedAndARefusalIsSaid() {
        var move by mutableStateOf(StorageMoveSamples.toUs)
        compose.setContent { URNetworkTheme { StorageMoveFrame(StorageMoveUi(shown(), move = move, repos = StorageMoveSamples.repos), SidecarHostState.Online, moves, onBack = {}) } }
        settle()
        press("Move and continue")
        called("press ${Sdk.SidecarStorageActionStart}")
        set { move = StorageMoveSamples.refused }
        says(R.string.storage_move_blocked_refused)
    }

    @Test
    fun theStorageIsBroughtHomeToAChosenDeviceAndAStopIsSaid() {
        var move by mutableStateOf(StorageMoveSamples.chooseDevice)
        compose.setContent { URNetworkTheme { StorageMoveFrame(StorageMoveUi(shown(), move = move, repos = StorageMoveSamples.repos), SidecarHostState.Online, moves, onBack = {}) } }
        node(hasText("Mara’s laptop") and hasClickAction()).performClick()
        called("place l")
        set { move = StorageMoveSamples.toLaptop }
        settle()
        press("Move storage")
        called("press ${Sdk.SidecarStorageActionStart}")
        set { move = StorageMoveSamples.stopped }
        says(R.string.storage_move_stopped)
    }
}
