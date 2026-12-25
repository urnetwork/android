package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.GoOnWithoutQuestion
import com.bringyour.network.ui.account.storage.MOVE_ERROR_NO_ROOM
import com.bringyour.network.ui.account.storage.MOVE_REASON_UPGRADE
import com.bringyour.network.ui.account.storage.Move
import com.bringyour.network.ui.account.storage.MovePlace
import com.bringyour.network.ui.account.storage.MoveRepo
import com.bringyour.network.ui.account.storage.StorageMoveActions
import com.bringyour.network.ui.account.storage.StorageMoveFrame
import com.bringyour.network.ui.account.storage.StorageMoveLinks
import com.bringyour.network.ui.account.storage.StorageMoveUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

// in an earlier year, so that a time is drawn as its whole date
private const val AT = 1_735_819_200_000L

private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

private const val GIB = 1L shl 30

// the largest font size Android's settings offer (200%, Android 14 on)
private const val LARGEST_FONT_SCALE = 2.0f

/** A network's storage on its way to URnetwork, before a Team can be bought (owner decision 1322), from fixed states. */
@Config(qualifiers = WindowSizes.COMPACT)
class StorageMoveScreenshotTest : ScreenshotTest() {

    @Test
    fun offer() = draw("storage-to-hosted-offer-compact", offer)

    // neither the time nor the price is known yet
    @Test
    fun offerWithoutTimeAndPrice() = draw("storage-to-hosted-offer-plain-compact", offer.copy(remainingMillis = 0, monthNanoUsd = 0))

    // another device has a storage of its own, and another admin signs too
    @Test
    fun offerThatIsNotAll() = draw("storage-to-hosted-offer-stays-compact", offer.copy(stayNames = listOf("Mara’s laptop", "nas"), needsSecond = true))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun offerInTheLargestText() = draw("storage-to-hosted-offer-large-compact", offer)

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun offerInArabic() = draw("storage-to-hosted-offer-rtl", offer)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun offerExpanded() = draw("storage-to-hosted-offer-expanded", offer)

    @Test
    fun blockedOnAnotherDevice() = blocked("device", Sdk.SidecarStorageMoveBlockedDevice, "Mara’s laptop")

    @Test
    fun blockedForWhoIsNoOwner() = blocked("owner", Sdk.SidecarStorageMoveBlockedOwner)

    @Test
    fun blockedByAnOldApp() = blocked("update", Sdk.SidecarStorageMoveBlockedUpdate, "Mara’s laptop")

    @Test
    fun blockedByADeviceThatWaits() = blocked("let-in", Sdk.SidecarStorageMoveBlockedLetIn, "Mara’s laptop")

    @Test
    fun blockedByFilesOfAnotherDevice() = blocked("repo-admin", Sdk.SidecarStorageMoveBlockedRepoAdmin, "Mara’s laptop")

    @Test
    fun blockedForRoom() = blocked("room", Sdk.SidecarStorageMoveBlockedRoom)

    @Test
    fun blockedByAnotherMove() = blocked("busy", Sdk.SidecarStorageMoveBlockedBusy)

    @Test
    fun blockedOffline() = blocked("connection", Sdk.SidecarStorageMoveBlockedConnection)

    @Test
    fun blockedByOurServers() = blocked("server", Sdk.SidecarStorageMoveBlockedServer)

    @Test
    fun blockedForGood() = blocked("refused", Sdk.SidecarStorageMoveBlockedRefused)

    @Test
    fun account() = draw("storage-to-hosted-account-compact", offer.copy(stepId = Sdk.SidecarStorageMoveStepAccount, canStart = false))

    @Test
    fun accountWaitsForAnotherAdmin() = draw(
        "storage-to-hosted-account-approval-compact",
        offer.copy(stepId = Sdk.SidecarStorageMoveStepAccount, canStart = false, waitsForId = Sdk.SidecarStorageMoveWaitsForApproval),
    )

    @Test
    fun unpaid() = draw("storage-to-hosted-unpaid-compact", unpaid)

    @Test
    fun unpaidOnAnotherDevice() = draw("storage-to-hosted-unpaid-there-compact", there(unpaid, "sam-phone", phone = true))

    @Test
    fun moving() = draw("storage-to-hosted-moving-compact", moving)

    @Test
    fun waitsForAConnection() = waits("connection", Sdk.SidecarStorageMoveWaitsForConnection)

    @Test
    fun waitsForWifi() = draw(
        "storage-to-hosted-waits-unmetered-compact",
        moving.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForUnmetered, canUseMobileData = true),
    )

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT, fontScale = 1.5f)
    fun waitsForWifiInArabic() = draw(
        "storage-to-hosted-waits-unmetered-rtl",
        moving.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForUnmetered, canUseMobileData = true),
    )

    @Test
    fun waitsForRoom() = waits("room", Sdk.SidecarStorageMoveWaitsForRoom)

    @Test
    fun waitsForOurServers() = waits("server", Sdk.SidecarStorageMoveWaitsForServer)

    @Test
    fun waitsForCredit() = draw(
        "storage-to-hosted-waits-credit-compact",
        moving.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForCredit, needNanoUsd = 1_204_000_000),
    )

    @Test
    fun movedByAComputer() = draw("storage-to-hosted-there-computer-compact", there(moving, "Mara’s laptop", phone = false))

    @Test
    fun movedByAPhone() = draw("storage-to-hosted-there-phone-compact", there(moving, "sam-phone", phone = true))

    @Test
    fun theComputerIsAway() = draw(
        "storage-to-hosted-away-computer-compact",
        there(moving, "Mara’s laptop", phone = false).copy(waitsForId = Sdk.SidecarStorageMoveWaitsForDevice),
    )

    @Test
    fun thePhoneIsAway() = draw(
        "storage-to-hosted-away-phone-compact",
        there(moving, "sam-phone", phone = true).copy(waitsForId = Sdk.SidecarStorageMoveWaitsForDevice),
    )

    @Test
    fun thePhoneIsFull() = draw(
        "storage-to-hosted-there-room-compact",
        there(moving, "sam-phone", phone = true).copy(waitsForId = Sdk.SidecarStorageMoveWaitsForRoom),
    )

    @Test
    fun pausedOnThePhone() = draw("storage-to-hosted-there-paused-compact", there(moving, "sam-phone", phone = true).copy(stepId = Sdk.SidecarStorageMoveStepPaused))

    @Test
    fun failedOnThePhone() = draw("storage-to-hosted-there-failed-compact", there(failed, "sam-phone", phone = true))

    @Test
    fun theDeviceIsLost() = draw("storage-to-hosted-lost-compact", lost)

    @Test
    fun theDeviceIsLostAndSomebodyElseDecides() = draw("storage-to-hosted-lost-owner-compact", lost.copy(blockedId = Sdk.SidecarStorageMoveBlockedOwner))

    @Test
    fun goingOnWithoutIt() = question("storage-to-hosted-lost-question-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun goingOnWithoutItInTheLargestText() = question("storage-to-hosted-lost-question-large-compact")

    @Test
    fun failed() = draw("storage-to-hosted-failed-compact", failed)

    @Test
    fun failedForRoom() = draw("storage-to-hosted-failed-room-compact", failed.copy(errorId = MOVE_ERROR_NO_ROOM, noRoom = true))

    @Test
    fun done() = draw(
        "storage-to-hosted-done-compact",
        moving.copy(stepId = Sdk.SidecarStorageMoveStepDone, movedByteCount = 6 * GIB, movedRepoCount = 3, remainingMillis = 0, canPause = false),
        rows = repos.rows.map { it.copy(stateId = Sdk.SidecarStorageMoveRepoMoved) },
    )

    private fun blocked(name: String, id: String, device: String = "") =
        draw("storage-to-hosted-blocked-$name-compact", offer.copy(blockedId = id, blockedName = device, needByteCount = GIB, canStart = false))

    private fun waits(name: String, id: String) = draw("storage-to-hosted-waits-$name-compact", moving.copy(waitsForId = id))

    private fun draw(name: String, move: Move, rows: List<MoveRepo> = repos.rows) = capture(name) { Moving(move, rows) }

    private fun question(name: String) = capture(name) {
        DialogOver(page = { Moving(lost) }) { GoOnWithoutQuestion(lost, onGoOn = {}, onDismiss = {}) }
    }

    private fun capture(name: String, page: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { page() } }
        compose.captureWindow(name)
    }

    @Composable
    private fun Moving(move: Move, rows: List<MoveRepo> = repos.rows) = StorageMoveFrame(
        StorageMoveUi(
            read = PageRead(KitShown(KitBody.Content), AT),
            move = move,
            // another device sees sizes, and no names
            repos = if (move.notHereId.isEmpty()) KitWindow(rows, KitNewest.First) else KitWindow(emptyList(), KitNewest.First),
        ),
        SidecarHostState.Online,
        object : StorageMoveActions {},
        onBack = {},
        links = StorageMoveLinks(buyTeam = {}, balance = {}),
    )

    private val offer = Move(
        "m", Sdk.SidecarStorageMoveStepOffer, MovePlace("p", Sdk.SidecarStorageStoreIsland, ""),
        MovePlace(Sdk.SidecarStorageMoveToHosted, Sdk.SidecarStorageStoreHosted, ""), planVersion = 1, repoCount = 3, byteCount = 6 * GIB,
        remainingMillis = 720_000, monthNanoUsd = 120_000_000, keepOpen = true, canStart = true, reasonId = MOVE_REASON_UPGRADE,
    )

    private val unpaid = offer.copy(stepId = Sdk.SidecarStorageMoveStepUnpaid, canStart = false)

    private val moving = offer.copy(
        stepId = Sdk.SidecarStorageMoveStepMoving, canStart = false, canPause = true, remainingMillis = 480_000, movedRepoCount = 1, movedByteCount = 2 * GIB,
        nowRepoName = "notes",
    )

    private val failed = moving.copy(stepId = Sdk.SidecarStorageMoveStepFailed, canPause = false, canResume = true, errorText = "the core's own words")

    private val lost = there(moving, "sam-phone", phone = true).copy(stepId = Sdk.SidecarStorageMoveStepLost, lostChanges = true)

    private fun there(move: Move, device: String, phone: Boolean) = move.copy(
        doneByName = device, doneByPhone = phone, heardAtMillis = AT, notHereId = Sdk.SidecarStorageMoveNotHereDevice, keepOpen = false,
        nowRepoName = "", canStart = false, canPause = false, canResume = false,
    )

    private val repos = KitWindow(
        listOf(
            MoveRepo("r1", "notes", stateId = Sdk.SidecarStorageMoveRepoMoving, byteCount = 2 * GIB),
            MoveRepo("r2", "mail", stateId = Sdk.SidecarStorageMoveRepoMoved, byteCount = 2 * GIB),
            MoveRepo("r3", "photos", stateId = Sdk.SidecarStorageMoveRepoWaiting, byteCount = 2 * GIB),
        ),
        KitNewest.First,
    )
}
