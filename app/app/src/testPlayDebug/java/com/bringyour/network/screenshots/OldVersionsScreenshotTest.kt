package com.bringyour.network.screenshots

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.OldVersionsActions
import com.bringyour.network.ui.account.storage.OldVersionsChoice
import com.bringyour.network.ui.account.storage.OldVersionsDeletion
import com.bringyour.network.ui.account.storage.OldVersionsFile
import com.bringyour.network.ui.account.storage.OldVersionsFolder
import com.bringyour.network.ui.account.storage.OldVersionsFrame
import com.bringyour.network.ui.account.storage.OldVersionsPlace
import com.bringyour.network.ui.account.storage.OldVersionsRow
import com.bringyour.network.ui.account.storage.OldVersionsUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Old versions of files (ST19): the places, a folder, the check of one file or folder, and the deletions. */
class OldVersionsScreenshotTest : ScreenshotTest() {

    private val content = PageRead(KitShown(KitBody.Content))
    private val documents = OldVersionsPlace("p1", "Documents")
    private val runs = 1_798_156_800_000
    private val folder = OldVersionsFolder(
        documents, content, byteCount = 14_200_000_000, hasMore = true,
        rows = listOf(
            OldVersionsRow("Films", "Films", isFolder = true, fileCount = 6, versionCount = 41, byteCount = 13_100_000_000, dropping = true),
            OldVersionsRow("Reports", "Reports", isFolder = true, fileCount = 128, versionCount = 1904, byteCount = 960_000_000),
            OldVersionsRow("scan of the contract, signed by both.pdf", "scan of the contract, signed by both.pdf", versionCount = 3, byteCount = 88_000_000, removed = true),
            OldVersionsRow("budget.ods", "budget.ods", versionCount = 57, byteCount = 21_000_000),
        ),
    )
    private val check = OldVersionsChoice(
        "Films", isFolder = true, checkKey = "c1",
        files = listOf(OldVersionsFile("Films/Holiday/coast.mkv", 9), OldVersionsFile("Films/birthday.mkv", 32, removed = true)),
        fileCount = 2, versionCount = 41, oldestAtMillis = 1_767_225_600_000, newestAtMillis = 1_797_552_000_000,
        freedByteCount = 12_400_000_000, sharedByteCount = 510_000_000, keptByteCount = 90_000,
        stayIds = listOf(
            Sdk.SidecarOldVersionsStaySmallFiles, Sdk.SidecarOldVersionsStayFullCopies, Sdk.SidecarOldVersionsStayOffline,
            Sdk.SidecarOldVersionsStayUndoCopies,
        ),
        confirmName = "Films",
    )
    private val now = check.copy(whenId = Sdk.SidecarOldVersionsWhenNow, confirmWord = "now")
    private val deletions = listOf(
        OldVersionsDeletion("d1", Sdk.SidecarOldVersionsStatePending, runs, canStop = true, paths = listOf("Films/a.mkv", "Films/b.mkv", "Films/c.mkv"), morePathCount = 4),
        OldVersionsDeletion("d2", Sdk.SidecarOldVersionsStateDone, runs - 900_000_000, freedByteCount = 760_000_000, paths = listOf("budget.ods")),
    )
    private val places = OldVersionsUi(
        content, listOf(documents, OldVersionsPlace("p2", "Design team", locked = true), OldVersionsPlace("p3", "", "3f9a21")), hasGit = true,
    )
    private val open = places.copy(folder = folder, deletions = deletions)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun thePlaces() = page("old-versions-places-compact", places)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aFolder() = page("old-versions-folder-compact", open)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theCheck() = page("old-versions-check-compact", open.copy(choice = check))

    /** Some of what goes was changed on this phone alone. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theCheckOfChangesMadeHere() = page("old-versions-check-unsent-compact", open.copy(choice = check.copy(unsentCount = 3)))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = page("old-versions-check-expanded", open.copy(choice = now))

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
    fun largestTextFromTheRight() = page("old-versions-check-large-rtl", open.copy(choice = now))

    private fun page(name: String, ui: OldVersionsUi) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                OldVersionsFrame(ui, SidecarHostState.Online, object : OldVersionsActions {}, onBack = {})
            }
        }
        compose.captureWindow(name)
    }
}
