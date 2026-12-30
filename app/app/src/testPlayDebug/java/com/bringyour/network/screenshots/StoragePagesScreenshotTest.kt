package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.account.storage.JoinContent
import com.bringyour.network.ui.account.storage.JoinSheetFoot
import com.bringyour.network.ui.account.storage.StorageBackRow
import com.bringyour.network.ui.account.storage.StorageBringBackActions
import com.bringyour.network.ui.account.storage.StorageBringBackFrame
import com.bringyour.network.ui.account.storage.StorageBringBackUi
import com.bringyour.network.ui.account.storage.StorageBringing
import com.bringyour.network.ui.account.storage.StorageBroughtName
import com.bringyour.network.ui.account.storage.StorageBroughtPart
import com.bringyour.network.ui.account.storage.StorageCopiesActions
import com.bringyour.network.ui.account.storage.StorageCopiesFrame
import com.bringyour.network.ui.account.storage.StorageCopiesUi
import com.bringyour.network.ui.account.storage.StorageTakeOverQuestion
import com.bringyour.network.ui.account.storage.TakeOverContent
import com.bringyour.network.ui.account.storage.TakeOverFoot
import com.bringyour.network.ui.account.storage.StorageCopyRow
import com.bringyour.network.ui.account.storage.StorageJoinActions
import com.bringyour.network.ui.account.storage.StorageJoinFrame
import com.bringyour.network.ui.account.storage.StorageJoinUi
import com.bringyour.network.ui.account.storage.StorageReaders
import com.bringyour.network.ui.account.storage.StorageStayed
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

// in an earlier year, so that a time is drawn as its whole date
private const val AT = 1_735_819_200_000L

private const val GB = 1_000_000_000L
private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

/** Account > Storage: this device's files come in, an export comes back, and who keeps a full copy. Drawn from invented devices. */
class StoragePagesScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content))

    private val compare = StorageJoinUi(
        content, Sdk.SidecarStorageJoinCompare, Sdk.SidecarStorageHolderDevice, "nas",
        numberText = "48210 97361 05528\n61947 30285 77140\n29063 84417 51396", numberVersion = 1, canAnswer = true,
        parts = listOf(
            StorageBroughtPart(Sdk.SidecarStorageBroughtRepositories, 3, 4 * GB), StorageBroughtPart(Sdk.SidecarStorageBroughtMail, 0, GB),
            StorageBroughtPart(Sdk.SidecarStorageBroughtVault, 0, 0), StorageBroughtPart(Sdk.SidecarStorageBroughtSettings, 0, 0),
        ),
        names = listOf(StorageBroughtName("notes", "notes (Pixel 9)")),
    )

    private val choose = StorageBringBackUi(
        content, Sdk.SidecarStorageBringBackChoose, AT, "nas", unknownCount = 2,
        rows = listOf(
            StorageBackRow("a", Sdk.SidecarStorageBroughtRepositories, "photos", Sdk.SidecarStorageBringBackMissing, 812, chosen = true, canChoose = true),
            StorageBackRow("b", Sdk.SidecarStorageBroughtRepositories, "notes", Sdk.SidecarStorageBringBackDiffers, 3, "notes (export 2 Jan)", chosen = true, canChoose = true),
            StorageBackRow("c", Sdk.SidecarStorageBroughtRepositories, "old plans", Sdk.SidecarStorageBringBackErased, 9, canChoose = true),
            StorageBackRow("d", Sdk.SidecarStorageBroughtVault, "", Sdk.SidecarStorageBringBackSame),
            StorageBackRow("e", Sdk.SidecarStorageBroughtRepositories, "payroll", Sdk.SidecarStorageBringBackClosed),
        ),
        chosenByteCount = 2 * GB, freeByteCount = 40 * GB, canBring = true, canGiveUp = true,
    )

    private val copies = StorageCopiesUi(
        content, offered = true, holderName = "nas",
        rows = listOf(
            StorageCopyRow("a", Sdk.SidecarStorageCopyGroupCopies, "desk", stateId = Sdk.SidecarStorageCopyCurrent, currentAtMillis = AT, unreadCount = 1, actionId = Sdk.SidecarStorageCopyActionRemove),
            StorageCopyRow("b", Sdk.SidecarStorageCopyGroupCopies, "laptop", stateId = Sdk.SidecarStorageCopyCopying, doneByteCount = GB, totalByteCount = 3 * GB, actionId = Sdk.SidecarStorageCopyActionRemove),
            StorageCopyRow("c", Sdk.SidecarStorageCopyGroupOther, "Pixel 9", thisDevice = true, actionId = Sdk.SidecarStorageCopyActionAdd),
        ),
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun joinCompares() = draw("storage-join-compact") { Join(compare) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun joinComparesLight() = draw("storage-join-light-expanded", light = true) { Join(compare) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun joinComparesRightToLeft() = draw("storage-join-rtl") { Join(compare) }

    /** The files wait for the person's word on who could read them. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun joinBrings() = draw("storage-join-bringing-compact") {
        Join(
            compare.copy(
                stateId = Sdk.SidecarStorageJoinBringing, bringing = StorageBringing(GB, 5 * GB, Sdk.SidecarStorageBringWaitsReaders),
                readers = listOf(StorageReaders("r", "notes", listOf("Mara", "Tom"), 3)),
                stays = listOf(StorageStayed("payroll", Sdk.SidecarStorageStaysOtherMember)),
            ),
        )
    }

    /** It opens by itself after the set-up. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun joinFirst() = draw("storage-join-first-compact") {
        SheetOver(page = { Copies(copies) }) {
            KitSheetContent(stringResource(R.string.storage_join_title), foot = { JoinSheetFoot(compare, joinActions, read = true) {} }) { JoinContent(compare, joinActions) }
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun backPicks() = draw("storage-back-pick-compact") {
        Back(StorageBringBackUi(content, Sdk.SidecarStorageBringBackPick, canPick = true, errorId = Sdk.SidecarStorageBringBackErrorNetwork))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun backWords() = draw("storage-back-words-compact") { Back(choose.copy(stateId = Sdk.SidecarStorageBringBackWords, canOpen = true)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun backChooses() = draw("storage-back-choose-compact") { Back(choose) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun backChoosesLight() = draw("storage-back-choose-light-expanded", light = true) { Back(choose) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun backHasNoRoom() = draw("storage-back-room-compact") { Back(choose.copy(hasRoom = false, canBring = false, freeByteCount = GB / 2)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun backBrings() = draw("storage-back-bringing-compact") {
        Back(choose.copy(stateId = Sdk.SidecarStorageBringBackBringing, canCancel = true, canGiveUp = false, bringing = StorageBringing(GB, 2 * GB)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun copies() = draw("storage-copies-compact") { Copies(copies) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun copiesRightToLeft() = draw("storage-copies-rtl") { Copies(copies) }

    /** The holder is gone, and one copy can take its place. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun aCopyCanTakeOver() = draw("storage-copies-lost-compact") {
        Copies(copies.copy(holderRemoved = true, rows = copies.rows.map { if (it.key == "a") it.copy(actionId = Sdk.SidecarStorageCopyActionTakeOver, canRemove = true) else it }))
    }

    /** The enclave that has the storage may only be locked: no copy takes its place. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun aHolderThatMayBeLocked() = draw("storage-copies-locked-compact") {
        Copies(copies.copy(holderName = "build server", awaySinceMillis = AT, holderLocked = true, rows = copies.rows.map { it.copy(actionId = "") }))
    }

    /** A move lost its new place: where the storage was before can go on with it. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun whereItWasBefore() = draw("storage-copies-left-compact") {
        val left = StorageCopyRow("l", Sdk.SidecarStorageCopyGroupCopies, "desk", stateId = Sdk.SidecarStorageCopyLeft, actionId = Sdk.SidecarStorageCopyActionTakeOver)
        Copies(copies.copy(holderName = "build server", holderRemoved = true, rows = listOf(left) + copies.rows.drop(1)))
    }

    /** What it lacks stands over the yes. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun aCopyLacksSomething() = draw("storage-copies-question-compact") {
        val question = StorageTakeOverQuestion(5, "desk", "nas", AT, missingKnown = true, missingCount = 3, missingNames = listOf("ledger", "notes"), moreCount = 1, canConfirm = true)
        SheetOver(page = { Copies(copies.copy(holderRemoved = true)) }) {
            KitSheetContent(
                stringResource(R.string.storage_copy_take_over_title, "desk"),
                foot = { TakeOverFoot(question, read = true, busy = false, object : StorageCopiesActions {}) },
            ) { TakeOverContent(question) }
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun aCopyTakesOver() = draw("storage-copies-taking-over-compact") {
        Copies(copies.copy(holderRemoved = true, takeOverId = Sdk.SidecarStorageTakeOverRunning, takeOverName = "desk", takingOver = StorageBringing(GB, 3 * GB)))
    }

    /** The storage is at the copy, and the lost device still has access to the network. */
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun aLostDeviceStays() = draw("storage-copies-lost-stays-compact") {
        Copies(copies.copy(holderRemoved = false, takeOverId = Sdk.SidecarStorageTakeOverWaits, takeOverName = "desk", takeOverOldName = "nas"))
    }

    private val joinActions = object : StorageJoinActions {}

    @Composable
    private fun Join(ui: StorageJoinUi) = StorageJoinFrame(ui, SidecarHostState.Online, joinActions, onBack = {})

    @Composable
    private fun Back(ui: StorageBringBackUi) =
        StorageBringBackFrame(ui, SidecarHostState.Online, TypedCode(), wordsWrong = false, object : StorageBringBackActions {}, onBack = {})

    @Composable
    private fun Copies(ui: StorageCopiesUi) = StorageCopiesFrame(ui, SidecarHostState.Online, object : StorageCopiesActions {}, onBack = {})

    private fun draw(name: String, light: Boolean = false, page: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { page() } }
        compose.captureWindow(name)
    }
}
