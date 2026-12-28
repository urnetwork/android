package com.bringyour.network.screenshots

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.UnsentActions
import com.bringyour.network.ui.account.storage.UnsentChoice
import com.bringyour.network.ui.account.storage.UnsentDone
import com.bringyour.network.ui.account.storage.UnsentFrame
import com.bringyour.network.ui.account.storage.UnsentRow
import com.bringyour.network.ui.account.storage.UnsentSaved
import com.bringyour.network.ui.account.storage.UnsentUi
import com.bringyour.network.ui.account.storage.UnsentVersion
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Changes that aren't in the storage (T45): a file with two versions, what was refused, and what they say. */
class UnsentScreenshotTest : ScreenshotTest() {

    private val made = 1_797_552_000_000
    private val keep = UnsentChoice(Sdk.SidecarStorageConflictTakeMine, asksId = Sdk.SidecarStorageConflictAsksKeep)
    private val take = UnsentChoice(Sdk.SidecarStorageConflictTakeTheirs, asksId = Sdk.SidecarStorageConflictAsksTake, danger = true)
    private val again = UnsentChoice(Sdk.SidecarStorageConflictTakeAgain)
    private val delete = UnsentChoice(Sdk.SidecarStorageConflictTakeDelete, asksId = Sdk.SidecarStorageConflictAsksDelete, danger = true)
    private val keepDeleted = UnsentChoice(
        Sdk.SidecarStorageConflictTakeMine, Sdk.SidecarStorageConflictLabelKeepDeleted, Sdk.SidecarStorageConflictAsksKeepDeleted, danger = true, keepsNoOldVersions = true,
    )
    private val keepFile = UnsentChoice(Sdk.SidecarStorageConflictTakeTheirs, Sdk.SidecarStorageConflictLabelKeepFile)
    private val changed = UnsentRow(
        "q1", "changed v4", name = "plan for the spring.md", folderPath = "Notes/Garden", reasonId = Sdk.SidecarStorageConflictReasonChanged,
        mine = UnsentVersion(atMillis = made, byteCount = 4_200), theirs = UnsentVersion(deviceName = "nas", atMillis = made + 5_400_000),
        choices = listOf(keep, take, UnsentChoice(Sdk.SidecarStorageConflictTakeBoth)), canSave = true,
    )
    private val mail = UnsentRow(
        "q2", "uncertain", kindId = Sdk.SidecarStorageConflictKindMail, reasonId = Sdk.SidecarStorageConflictReasonUncertain,
        mine = UnsentVersion(atMillis = made - 90_000_000, byteCount = 1_800, byAgent = true),
        choices = listOf(again.copy(mayBeTwice = true), delete), canSave = true,
    )
    private val left = UnsentRow(
        "q3", "no_room", kindId = Sdk.SidecarStorageConflictKindDeposit, reasonId = Sdk.SidecarStorageConflictReasonNoRoom,
        mine = UnsentVersion(atMillis = made - 190_000_000, byteCount = 88_000_000), choices = listOf(again, delete), canSave = true,
        errorId = Sdk.SidecarStorageConflictErrorHolderOffline,
    )
    private val deleted = changed.copy(
        key = "q4", name = "old list.txt", folderPath = "", mine = UnsentVersion(atMillis = made, removed = true),
        theirs = UnsentVersion(atMillis = made + 60_000), choices = listOf(keepDeleted, keepFile),
    )
    private val list = UnsentUi(PageRead(KitShown(KitBody.Content)), listOf(changed, mail, left, deleted))
    private val compared = list.copy(
        rows = listOf(
            changed.copy(
                mine = changed.mine.copy(textStateId = Sdk.SidecarStorageConflictTextShown, text = "Beans in the first bed.\nAsk about the fence."),
                theirs = changed.theirs?.copy(textStateId = Sdk.SidecarStorageConflictTextShown, text = "Beans in the first bed, peas in the second."),
            ),
        ),
        done = UnsentDone("seeds.md", copyName = "seeds (this phone).md", waits = true),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theList() = page("unsent-compact", list, UnsentSaved("q2", folder = "Documents"))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatTheySay() = page("unsent-compared-compact", compared)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = page("unsent-expanded", list)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
    fun largestTextFromTheRight() = page("unsent-large-rtl", list)

    private fun page(name: String, ui: UnsentUi, saved: UnsentSaved? = null) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                UnsentFrame(ui, SidecarHostState.Online, saved, object : UnsentActions {}, onBack = {})
            }
        }
        compose.captureWindow(name)
    }
}
