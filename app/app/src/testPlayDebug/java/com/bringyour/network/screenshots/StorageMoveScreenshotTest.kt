package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.Move
import com.bringyour.network.ui.account.storage.MoveDevice
import com.bringyour.network.ui.account.storage.MoveRepo
import com.bringyour.network.ui.account.storage.StorageActions
import com.bringyour.network.ui.account.storage.StorageButton
import com.bringyour.network.ui.account.storage.StorageEnclaveUi
import com.bringyour.network.ui.account.storage.StorageFrame
import com.bringyour.network.ui.account.storage.StorageLinks
import com.bringyour.network.ui.account.storage.StorageMoveActions
import com.bringyour.network.ui.account.storage.StorageMoveFrame
import com.bringyour.network.ui.account.storage.StorageMoveLinks
import com.bringyour.network.ui.account.storage.StorageMoveSamples
import com.bringyour.network.ui.account.storage.StorageMoveUi
import com.bringyour.network.ui.account.storage.StoragePlace
import com.bringyour.network.ui.account.storage.StoragePlanEnd
import com.bringyour.network.ui.account.storage.StorageQuestion
import com.bringyour.network.ui.account.storage.StorageUi
import com.bringyour.network.ui.account.storage.shownButtons
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

// the largest font size Android's settings offer (200%, Android 14 on)
private const val LARGEST_FONT_SCALE = 2.0f

/** A network's storage on its way to URnetwork, home or to another device, and after a plan's end, from the sdk's sentences (StorageMoveSamples). */
@Config(qualifiers = WindowSizes.COMPACT)
class StorageMoveScreenshotTest : ScreenshotTest() {

    // to URnetwork (owner decisions 1322, 1339, 1341)
    @Test
    fun offer() = draw("storage-to-hosted-offer-compact", StorageMoveSamples.toUs)

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun offerInArabic() = draw("storage-to-hosted-offer-rtl", StorageMoveSamples.toUs)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun offerInTheLargestText() = draw("storage-to-hosted-offer-large-compact", StorageMoveSamples.toUs)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun offerExpanded() = draw("storage-to-hosted-offer-expanded", StorageMoveSamples.toUs)

    @Test
    fun offerForPro() = draw("storage-to-hosted-offer-pro-compact", StorageMoveSamples.toUsForPro)

    @Test
    fun offerForProOnAnotherDevice() = draw("storage-to-hosted-offer-pro-blocked-compact", StorageMoveSamples.toUsElsewhere)

    @Test
    fun refused() = draw("storage-to-hosted-blocked-refused-compact", StorageMoveSamples.refused)

    @Test
    fun account() = draw("storage-to-hosted-account-compact", StorageMoveSamples.account)

    @Test
    fun unpaid() = draw("storage-to-hosted-unpaid-compact", StorageMoveSamples.unpaid)

    @Test
    fun theSecondDeviceAsks() = draw("storage-to-hosted-second-ask-compact", StorageMoveSamples.ask)

    @Test
    fun moving() = draw("storage-to-hosted-moving-compact", StorageMoveSamples.moving.copy(devices = StorageMoveSamples.devices))

    @Test
    fun waitsForSessions() = draw("storage-to-hosted-waits-session-compact", StorageMoveSamples.waitsForSessions)

    @Test
    fun waitsForCredit() = draw("storage-to-hosted-waits-credit-compact", StorageMoveSamples.waitsForCredit)

    @Test
    fun asksAboutARemovedDevice() = draw("storage-to-hosted-waits-removed-compact", StorageMoveSamples.removedDevice)

    @Test
    fun movedToUs() = draw(
        "storage-to-hosted-done-compact",
        StorageMoveSamples.doneUp.copy(devices = StorageMoveSamples.devices.map { MoveDevice(it.key, it.name, Sdk.SidecarStorageMoveDeviceMoved, isThisDevice = it.isThisDevice) }),
        rows = StorageMoveSamples.repos.rows.map { it.copy(stateId = Sdk.SidecarStorageMoveRepoMoved) },
    )

    @Test
    fun theDeviceIsLost() = draw("storage-to-hosted-lost-compact", StorageMoveSamples.lost)

    @Test
    fun goingOnWithoutIt() = question("storage-to-hosted-lost-question-compact", StorageMoveSamples.lost)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun goingOnWithoutItInTheLargestText() = question("storage-to-hosted-lost-question-large-compact", StorageMoveSamples.lost)

    @Test
    fun notAllOfItCanBeKept() = draw("storage-to-hosted-lost-left-compact", StorageMoveSamples.lostLeft)

    @Test
    fun goingOnWithoutItsFoldersToo() = question("storage-to-hosted-lost-left-question-compact", StorageMoveSamples.lostLeft)

    @Test
    fun othersHaveToBeOnFirst() = draw("storage-to-hosted-lost-turn-on-compact", StorageMoveSamples.lostTurnOn)

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun othersHaveToBeOnFirstInArabic() = draw("storage-to-hosted-lost-turn-on-rtl", StorageMoveSamples.lostTurnOn)

    // home, and to another device (decision 1593)
    @Test
    fun home() = draw("storage-home-offer-compact", StorageMoveSamples.home)

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun homeInArabic() = draw("storage-home-offer-rtl", StorageMoveSamples.home)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun homeInTheLargestText() = draw("storage-home-offer-large-compact", StorageMoveSamples.home)

    @Test
    fun homeWhileThePlanRuns() = draw("storage-home-plan-compact", StorageMoveSamples.homeWhileThePlanRuns)

    @Test
    fun chooseTheDevice() = draw("storage-device-choose-compact", StorageMoveSamples.chooseDevice)

    @Test
    fun toAComputer() = draw("storage-device-offer-compact", StorageMoveSamples.toLaptop)

    @Test
    fun copying() = draw("storage-home-copying-compact", StorageMoveSamples.copying)

    @Test
    fun waitsForWifi() = draw("storage-home-waits-wifi-compact", StorageMoveSamples.waitsForWifi)

    @Test
    fun waitsForRoom() = draw("storage-home-waits-room-compact", StorageMoveSamples.waitsForRoom)

    @Test
    fun changingOver() = draw("storage-home-changing-compact", StorageMoveSamples.changingOver)

    @Test
    fun checking() = draw("storage-home-checking-compact", StorageMoveSamples.checking)

    @Test
    fun clearing() = draw("storage-home-clearing-compact", StorageMoveSamples.clearing)

    @Test
    fun stopped() = draw("storage-home-stopped-compact", StorageMoveSamples.stopped)

    @Test
    fun done() = draw("storage-home-done-compact", StorageMoveSamples.done)

    @Test
    fun cancelTheMove() = question("storage-home-cancel-compact", StorageMoveSamples.copying, StorageMoveSamples.cancel)

    // into an enclave, and out of one (1620)
    @Test
    fun chooseWithAnEnclaveAndUs() = draw("storage-enclave-choose-compact", StorageMoveSamples.chooseEnclave)

    @Test
    fun toAnEnclave() = draw("storage-enclave-offer-compact", StorageMoveSamples.toEnclave)

    @Test
    fun toAnEnclaveThatEnds() = question("storage-enclave-offer-question-compact", StorageMoveSamples.toEnclave)

    @Test
    fun waitsForTheUnlock() = capture("storage-enclave-waits-unlock-compact") {
        Moving(StorageMoveSamples.waitsForEnclave, enclave = StorageEnclaveUi(Sdk.SidecarStorageEnclaveReady, Sdk.SidecarCloudAmazon, "k", canUnlock = true))
    }

    @Test
    fun nobodyUnlockedIt() = draw("storage-enclave-not-unlocked-compact", StorageMoveSamples.enclaveNotUnlocked)

    // the enclave that has the storage, on top of Storage
    @Test
    fun theEnclaveIsLocked() = locked("storage-enclave-locked-compact")

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun theEnclaveIsLockedInArabic() = locked("storage-enclave-locked-rtl")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun theEnclaveIsLockedInTheLargestText() = locked("storage-enclave-locked-large-compact")

    private fun locked(name: String) = capture(name) {
        StorageFrame(
            StorageUi(PageRead(KitShown(KitBody.Content)), where = StoragePlace(Sdk.SidecarStorageWhereCloudEnclave), canMoveToDevice = true),
            SidecarHostState.Online, object : StorageActions {}, StorageLinks(), onBack = {},
            enclave = StorageEnclaveUi(
                Sdk.SidecarStorageEnclaveLocked, Sdk.SidecarCloudAmazon, "k", canUnlock = true, alsoMoveOut = true, endsAtMillis = StorageMoveSamples.AT,
                errorId = Sdk.SidecarStorageEnclaveErrorLate,
            ),
        )
    }

    // what becomes of the files after a plan's end, on top of Storage
    @Test
    fun planEndIn60Days() = end("storage-plan-end-60-compact", StorageMoveSamples.keptFor(60))

    @Test
    fun planEndIn3Days() = end("storage-plan-end-3-compact", StorageMoveSamples.keptFor(3))

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun planEndIn3DaysInArabic() = end("storage-plan-end-3-rtl", StorageMoveSamples.keptFor(3))

    @Test
    fun planEndToday() = end("storage-plan-end-today-compact", StorageMoveSamples.lastDay)

    @Test
    fun planEndHeld() = end("storage-plan-end-held-compact", StorageMoveSamples.held)

    @Test
    fun planEndMoving() = end("storage-plan-end-moving-compact", StorageMoveSamples.movingHome)

    @Test
    fun planEndDeleted() = end("storage-plan-end-deleted-compact", StorageMoveSamples.deleted)

    private fun draw(name: String, move: Move, rows: List<MoveRepo> = StorageMoveSamples.repos.rows) = capture(name) { Moving(move, rows) }

    private fun question(name: String, move: Move, button: StorageButton = move.buttons.first { it.confirmLines.isNotEmpty() }) = capture(name) {
        DialogOver(page = { Moving(move) }) { StorageQuestion(shownButtons(listOf(button), links) {}.single(), onYes = {}, onDismiss = {}) }
    }

    private fun end(name: String, end: StoragePlanEnd) = capture(name) {
        StorageFrame(
            StorageUi(
                PageRead(KitShown(KitBody.Content)), where = StoragePlace(Sdk.SidecarStorageWhereHosted), canExport = true, planEnd = end,
                canMoveHome = end.buttons.isNotEmpty(), canMoveToDevice = end.buttons.isNotEmpty(),
            ),
            SidecarHostState.Online, object : StorageActions {}, StorageLinks(planEnd = links), onBack = {},
        )
    }

    private fun capture(name: String, page: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { page() } }
        compose.captureWindow(name)
    }

    private val links = StorageMoveLinks(plan = {}, pay = {}, balance = {}, home = {}, takeout = {}, export = {}, support = {}, devices = {}, copies = {}, cloudMachine = {})

    @Composable
    private fun Moving(move: Move, rows: List<MoveRepo> = StorageMoveSamples.repos.rows, enclave: StorageEnclaveUi? = null) = StorageMoveFrame(
        StorageMoveUi(
            read = PageRead(KitShown(KitBody.Content), StorageMoveSamples.AT),
            move = move,
            // another device sees sizes, and no names
            repos = KitWindow(if (move.doneByName.isEmpty()) rows else emptyList(), KitNewest.First),
        ),
        SidecarHostState.Online,
        object : StorageMoveActions {},
        onBack = {},
        links = links,
        enclave = enclave,
    )
}
