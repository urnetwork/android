package com.bringyour.network.screenshots

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.setup.RestoreActions
import com.bringyour.network.ui.account.setup.RestoreDevice
import com.bringyour.network.ui.account.setup.RestoreExport
import com.bringyour.network.ui.account.setup.RestoreFrame
import com.bringyour.network.ui.account.setup.RestoreUi
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The free plan's storage from an export and the 12 words (DESIGN.md 7.9), drawn from fixed states. */
class RestoreScreenshotTest : ScreenshotTest() {

    private val ready = RestoreUi(PageRead(KitShown(KitBody.Content)), Sdk.SidecarStorageRestoreReady, offered = true)
    private val export = RestoreExport(
        timeMillis = 1_797_768_000_000, byteCount = 2_000_000_000, needByteCount = 2_100_000_000, freeByteCount = 40_000_000_000, hasRoom = true,
        hasCode = true, memberCount = 1,
        devices = listOf(RestoreDevice("0198c1d2-3e4f-7a5b-8c6d-7e8f90a1b2c3", 0), RestoreDevice("0198c1d2-91ab-7c0d-9e1f-20a1b2c3d4e5", 1_795_000_000_000)),
        admitsAtMillis = 1_798_372_800_000, lapsesAtMillis = 1_798_718_400_000,
    )
    private val stopped = ready.copy(
        stateId = Sdk.SidecarStorageRestoreStopped, offered = false, begun = true, stoppedExportMillis = 1_797_768_000_000, stoppedByteCount = 700_000_000, canGiveUp = true,
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theStart() = draw("restore-export-start-compact", ready)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theExport() = draw("restore-export-offer-compact", ready.copy(export = export))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun theExportInTheLargestText() = draw("restore-export-offer-large-font", ready.copy(export = export))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun theExportOnAWideWindow() = draw("restore-export-offer-expanded", ready.copy(export = export))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noRoom() = draw("restore-export-no-room-compact", ready.copy(export = export.copy(freeByteCount = 900_000_000, hasRoom = false)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun itRuns() = draw(
        "restore-export-running-compact",
        ready.copy(actId = Sdk.SidecarStorageRestoreActRestore, begun = true, canCancel = true, doneByteCount = 840_000_000, totalByteCount = 2_000_000_000),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun itStopped() = draw("restore-export-stopped-compact", stopped.copy(errorId = Sdk.SidecarStorageRestoreErrorNoRoom))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun itWaits() = draw(
        "restore-export-waiting-compact",
        ready.copy(stateId = Sdk.SidecarStorageRestoreWaiting, offered = false, begun = true, admitsAtMillis = 1_798_372_800_000, lapsesAtMillis = 1_798_718_400_000),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun itIsLetIn() = draw(
        "restore-export-let-in-compact",
        ready.copy(stateId = Sdk.SidecarStorageRestoreAdmitted, offered = false, begun = true, errorId = Sdk.SidecarStorageRestoreErrorWordsOther),
    )

    /** At its end: the words' field is still there for the same again. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun lostDevicesMayBeSignedIn() = draw(
        "restore-export-signed-in-compact",
        ready.copy(stateId = Sdk.SidecarStorageRestoreAdmitted, offered = false, begun = true, errorId = Sdk.SidecarStorageRestoreErrorSignedIn),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theStorageIsElsewhere() = draw("restore-export-elsewhere-compact", stopped.copy(errorId = Sdk.SidecarStorageRestoreErrorElsewhere))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aNewCodeIsLeft() = draw("restore-export-new-code-compact", lastStep)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun aNewCodeIsLeftInTheLargestText() = draw("restore-export-new-code-large-font", lastStep)

    private val lastStep get() = ready.copy(stateId = Sdk.SidecarStorageRestoreNewCode, offered = false, begun = true)

    private fun draw(name: String, ui: RestoreUi) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                RestoreFrame(ui, SidecarHostState.SetUp(asked = false), TypedCode(), wordsWrong = false, object : RestoreActions {}, onBack = {})
            }
        }
        compose.captureWindow(name)
    }
}
