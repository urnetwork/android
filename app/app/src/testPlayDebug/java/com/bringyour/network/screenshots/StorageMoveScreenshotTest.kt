package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.GoOnWithoutQuestion
import com.bringyour.network.ui.account.storage.MOVE_ERROR_NO_ROOM
import com.bringyour.network.ui.account.storage.MOVE_REASON_UPGRADE
import com.bringyour.network.ui.account.storage.Move
import com.bringyour.network.ui.account.storage.MoveDevice
import com.bringyour.network.ui.account.storage.MoveLeft
import com.bringyour.network.ui.account.storage.MoveTurnOn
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

/** A network's storage on its way to URnetwork, for a Team or for Pro (owner decisions 1322, 1339, 1341), from fixed states. */
@Config(qualifiers = WindowSizes.COMPACT)
class StorageMoveScreenshotTest : ScreenshotTest() {

    @Test
    fun offer() = draw("storage-to-hosted-offer-compact", offer)

    // neither the time nor the price is known yet
    @Test
    fun offerWithoutTimeAndPrice() = draw("storage-to-hosted-offer-plain-compact", offer.copy(remainingMillis = 0, includedByteCount = 0, monthNanoUsd = 0))

    // another device's storage follows, two get full access, and another admin signs too
    @Test
    fun offerForMoreDevices() = draw("storage-to-hosted-offer-devices-compact", offer.copy(devices = asked, needsSecond = true))

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun offerForMoreDevicesInArabic() = draw("storage-to-hosted-offer-devices-rtl", offer.copy(devices = asked, needsSecond = true))

    @Test
    fun offerForPro() = draw("storage-to-hosted-offer-pro-compact", offer.copy(planId = Sdk.SidecarStorageMovePlanPro))

    @Test
    fun offerForProOnAnotherDevice() = draw(
        "storage-to-hosted-offer-pro-blocked-compact",
        offer.copy(planId = Sdk.SidecarStorageMovePlanPro, blockedId = Sdk.SidecarStorageMoveBlockedDevice, blockedName = "Mara’s laptop", canStart = false),
    )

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
    fun blockedForGood() = draw(
        "storage-to-hosted-blocked-refused-compact",
        offer.copy(blockedId = Sdk.SidecarStorageMoveBlockedRefused, supportId = Sdk.SidecarStorageMoveBlockedRefused, canStart = false),
    )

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
    fun waitsForOurServers() = draw(
        "storage-to-hosted-waits-server-compact",
        moving.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForServer, supportId = Sdk.SidecarStorageMoveWaitsForServer),
    )

    @Test
    fun waitsForThePayment() = waits("payment", Sdk.SidecarStorageMoveWaitsForPayment)

    @Test
    fun waitsForSessions() = draw(
        "storage-to-hosted-waits-session-compact",
        second.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForSession, waitsForName = "Fix the build", waitsForCount = 3),
    )

    @Test
    fun asksAboutARemovedDevice() = draw(
        "storage-to-hosted-waits-removed-compact",
        second.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForRemovedDevice, waitsForName = "old phone"),
    )

    @Test
    fun theSecondDeviceAsks() = draw(
        "storage-to-hosted-second-ask-compact",
        second.copy(stepId = Sdk.SidecarStorageMoveStepAsk, movedByteCount = 0, remainingMillis = 0, canPause = false, canStart = true),
    )

    @Test
    fun theSecondDeviceAsksAgainForWhoCanRead() = draw(
        "storage-to-hosted-second-ask-readers-compact",
        second.copy(
            stepId = Sdk.SidecarStorageMoveStepAsk, movedByteCount = 0, remainingMillis = 0, canPause = false, canStart = true,
            reconnectNames = listOf("Codex", "backup agent"), depositingNames = listOf("backup agent"), readerNames = listOf("Mara’s laptop"),
        ),
    )

    @Test
    fun changesToOneFolderWait() = draw(
        "storage-to-hosted-waits-closed-compact",
        moving.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForServer, closedName = "notes"),
    )

    @Test
    fun offerWithWhatArrivesWhole() =
        draw("storage-to-hosted-offer-whole-compact", offer, rows = repos.rows.mapIndexed { i, row -> row.copy(wholeArrival = i == 0) })

    // this device's part, which follows the first one's
    @Test
    fun theSecondDeviceWaits() = draw("storage-to-hosted-second-wait-compact", second.copy(phaseId = Sdk.SidecarStorageMovePhaseWait))

    @Test
    fun theSecondDeviceSendsItsFiles() = draw("storage-to-hosted-second-files-compact", second.copy(phaseId = Sdk.SidecarStorageMovePhaseFiles))

    @Test
    fun theSecondDeviceChangesOver() = draw("storage-to-hosted-second-switch-compact", second.copy(phaseId = Sdk.SidecarStorageMovePhaseSwitch))

    @Test
    fun theSecondDeviceBringsItTogether() = draw("storage-to-hosted-second-together-compact", second.copy(phaseId = Sdk.SidecarStorageMovePhaseTogether))

    @Test
    fun theSecondDeviceIsDone() = draw(
        "storage-to-hosted-second-done-compact",
        second.copy(
            stepId = Sdk.SidecarStorageMoveStepDone, movedByteCount = 6 * GIB, remainingMillis = 0, canPause = false, keptByteCount = 3_000_000,
            devices = second.devices.map { it.copy(stateId = Sdk.SidecarStorageMoveDeviceMoved, waitsForId = "") },
        ),
        rows = repos.rows.map { it.copy(stateId = Sdk.SidecarStorageMoveRepoMoved) },
    )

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
    fun notAllOfItCanBeKept() = draw("storage-to-hosted-lost-left-compact", lostLeft)

    @Test
    fun goingOnWithoutItsFoldersToo() = question("storage-to-hosted-lost-left-question-compact", lostLeft)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun othersHaveToBeOnFirst() = draw("storage-to-hosted-lost-turn-on-compact", lostTurnOn)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun othersHaveToBeOnFirstInArabic() = draw("storage-to-hosted-lost-turn-on-rtl", lostTurnOn)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun othersHaveToBeOnFirstExpanded() = draw("storage-to-hosted-lost-turn-on-expanded", lostTurnOn)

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

    private val lostTurnOn: Move
        get() = lost.copy(turnOn = listOf(MoveTurnOn("nas", heardAtMillis = AT), MoveTurnOn("Mara’s phone", phone = true, heardAtMillis = AT), MoveTurnOn()))

    private fun question(name: String, move: Move = lost) = capture(name) {
        DialogOver(page = { Moving(move) }) { GoOnWithoutQuestion(move, onGoOn = {}, onDismiss = {}) }
    }

    private val lostLeft: Move
        get() = lost.copy(left = listOf(MoveLeft("4d5b2c1e-7a90-4a3e-9a55-0d9f1c2b3a40", "photos"), MoveLeft("a1f0c3d2-1b2c-4d3e-8f90-112233445566", keyless = true)))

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
        links = StorageMoveLinks(pay = {}, balance = {}, support = {}, devices = {}),
    )

    private val offer = Move(
        "m", Sdk.SidecarStorageMoveStepOffer, MovePlace("p", Sdk.SidecarStorageStoreIsland, ""),
        MovePlace(Sdk.SidecarStorageMoveToHosted, Sdk.SidecarStorageStoreHosted, ""), planVersion = 1, repoCount = 3, byteCount = 6 * GIB,
        remainingMillis = 720_000, includedByteCount = 10_000_000_000, monthNanoUsd = 120_000_000, keepOpen = true, canStart = true,
        planId = Sdk.SidecarStorageMovePlanTeam, reasonId = MOVE_REASON_UPGRADE,
    )

    private val asked = listOf(
        MoveDevice("this", isThisDevice = true, stateId = Sdk.SidecarStorageMoveDeviceWaiting, byteCount = 6 * GIB),
        MoveDevice("d1", "Mara’s laptop", Sdk.SidecarStorageMoveDeviceWaiting, letsIn = true, pairedAtMillis = AT),
        MoveDevice("d2", "tablet", Sdk.SidecarStorageMoveDeviceNone, letsIn = true),
    )

    private val unpaid = offer.copy(stepId = Sdk.SidecarStorageMoveStepUnpaid, canStart = false)

    private val moving = offer.copy(
        stepId = Sdk.SidecarStorageMoveStepMoving, canStart = false, canPause = true, remainingMillis = 480_000, movedRepoCount = 1, movedByteCount = 2 * GIB,
        nowRepoName = "notes",
    )

    private val second = moving.copy(
        devices = listOf(
            MoveDevice("this", isThisDevice = true, stateId = Sdk.SidecarStorageMoveDeviceMoving, byteCount = 6 * GIB, movedByteCount = 2 * GIB),
            MoveDevice("d1", "sam-phone", Sdk.SidecarStorageMoveDeviceMoved, byteCount = 4 * GIB, movedByteCount = 4 * GIB),
            MoveDevice("d2", "nas", Sdk.SidecarStorageMoveDeviceWaiting, Sdk.SidecarStorageMoveWaitsForDevice),
        ),
        trashNames = listOf("draft.md", "todo.txt"), reconnectNames = listOf("Hermes"),
    )

    private val failed = moving.copy(
        stepId = Sdk.SidecarStorageMoveStepFailed, canPause = false, canResume = true, errorText = "the core's own words",
        supportId = Sdk.SidecarStorageMoveStepFailed,
    )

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
