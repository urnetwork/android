package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSignInAct
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.cloud.CloudChoice
import com.bringyour.network.ui.account.cloud.CloudLeft
import com.bringyour.network.ui.account.cloud.CloudLinks
import com.bringyour.network.ui.account.cloud.CloudMachine
import com.bringyour.network.ui.account.cloud.CloudMachineLinks
import com.bringyour.network.ui.account.cloud.CloudMachinesActions
import com.bringyour.network.ui.account.cloud.CloudMachinesFrame
import com.bringyour.network.ui.account.cloud.CloudMachinesUi
import com.bringyour.network.ui.account.cloud.CloudNotice
import com.bringyour.network.ui.account.cloud.CloudOffer
import com.bringyour.network.ui.account.cloud.CloudPart
import com.bringyour.network.ui.account.cloud.CloudPrice
import com.bringyour.network.ui.account.cloud.CloudProject
import com.bringyour.network.ui.account.cloud.CloudRegion
import com.bringyour.network.ui.account.cloud.CloudSetupActions
import com.bringyour.network.ui.account.cloud.CloudSetupFrame
import com.bringyour.network.ui.account.cloud.CloudSetupUi
import com.bringyour.network.ui.account.cloud.CloudStep
import com.bringyour.network.ui.account.storage.GoCompilerUi
import com.bringyour.network.ui.account.storage.LeftStorage
import com.bringyour.network.ui.account.storage.Move
import com.bringyour.network.ui.account.storage.MoveClash
import com.bringyour.network.ui.account.storage.MovePlace
import com.bringyour.network.ui.account.storage.MoveRepo
import com.bringyour.network.ui.account.storage.PairNumber
import com.bringyour.network.ui.account.storage.PairedDevice
import com.bringyour.network.ui.account.storage.RepositoriesUi
import com.bringyour.network.ui.account.storage.Repository
import com.bringyour.network.ui.account.storage.RepositoryAnswer
import com.bringyour.network.ui.account.storage.RepositoryForm
import com.bringyour.network.ui.account.storage.RepositoryFormContent
import com.bringyour.network.ui.account.storage.RepositoryFormFoot
import com.bringyour.network.ui.account.storage.StorageActions
import com.bringyour.network.ui.account.storage.StorageButton
import com.bringyour.network.ui.account.storage.StorageFrame
import com.bringyour.network.ui.account.storage.StorageLine
import com.bringyour.network.ui.account.storage.StorageLinks
import com.bringyour.network.ui.account.storage.StorageMoveActions
import com.bringyour.network.ui.account.storage.StorageMoveFrame
import com.bringyour.network.ui.account.storage.StorageMoveUi
import com.bringyour.network.ui.account.storage.StoragePairActions
import com.bringyour.network.ui.account.storage.StoragePairFrame
import com.bringyour.network.ui.account.storage.StoragePairUi
import com.bringyour.network.ui.account.storage.StoragePart
import com.bringyour.network.ui.account.storage.StoragePlace
import com.bringyour.network.ui.account.storage.StorageSync
import com.bringyour.network.ui.account.storage.StorageUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.LocalAddSignIn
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

private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

private const val GIB = 1L shl 30

// the largest font size Android's settings offer (200%, Android 14 on)
private const val LARGEST_FONT_SCALE = 2.0f

/**
 * Account's storage and cloud pages, drawn from fixed states: Storage (ST2 to
 * ST5), pairing (ST18), a move (ST7 to ST16), the cloud setup (CL1 to CL9) and
 * the machines (CL10). What the states mean is their sdk controllers' tests' to
 * cover.
 */
class SidecarStorageScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun storage() = draw("storage-compact") { Storage(island) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun storageOnAnIndexer() = draw("storage-indexer-compact") { Storage(storage) }

    /** An app from F-Droid that got the Go compiler for its first build. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun storageWithTheCompiler() = draw("storage-go-compiler-compact") {
        Storage(island, compiler = GoCompilerUi(PageRead(KitShown(KitBody.Content)), byteCount = 48_000_000, canRemove = true))
    }

    /** What the storage has no room for yet, and what it didn't take, which has a page of its own. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun storageWithoutRoom() = draw("storage-unsent-compact") {
        Storage(storage.copy(unsentCount = 2, sync = StorageSync(Sdk.SidecarStorageSyncWaiting, "nas", 12, Sdk.SidecarStorageWaitsFull)))
    }

    /** The session was ended elsewhere, and a guest needs a way to sign in before a new one. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun aGuestWhoseSessionEnded() = draw("storage-guest-large-font-compact") {
        CompositionLocalProvider(LocalAddSignIn provides {}) {
            Storage(null, SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_SESSION_ENDED, SidecarSignInAct.ADD_SIGN_IN))
        }
    }

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun storageRightToLeft() = draw("storage-rtl") { Storage(storage) }

    /** The network's plan isn't known yet: nothing failed, and there is nothing to press. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun storageBeforeThePlanIsKnown() = draw("storage-not-known-compact") {
        Storage(StorageUi(PageRead(KitShown(KitBody.Content)), whereNotKnown = true))
    }

    /** This phone goes on with a storage of its own, and another program has it open. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun storageOfItsOwnThatIsNotOpen() = draw("storage-apart-not-open-compact") {
        Storage(island.copy(joinStateId = Sdk.SidecarStorageJoinDeclined, notOpenId = Sdk.SidecarStorageNotOpenHeld))
    }

    /** Offline, the page says so at its top, and the line stands alone under it. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun storageBeforeThePlanIsKnownOffline() = draw("storage-not-known-offline-compact") {
        Storage(StorageUi(PageRead(KitShown(KitBody.Content, KitStale.Offline), AT), whereNotKnown = true))
    }

    /** Pro has room with URnetwork, and this phone's own store can move there. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun storageThatCanMoveToUrnetwork() = draw("storage-to-hosted-row-compact") {
        Storage(island.copy(canMoveToHosted = true, includedByteCount = 10_000_000_000))
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun storageInTheCloudOffline() = draw("storage-cloud-expanded") {
        Storage(
            storage.copy(
                read = PageRead(KitShown(KitBody.Content, KitStale.Offline), AT),
                where = StoragePlace(Sdk.SidecarStorageWhereCloudVm, "indexer-1", cloudId = "gcp", accountName = "sam-home"),
                sync = StorageSync(Sdk.SidecarStorageSyncOffline, "indexer-1", 3),
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun pairing() = draw("storage-pairing-compact") { Pairing(pairing) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun pairingNumber() = draw("storage-pairing-number-compact") {
        Pairing(pairing.copy(number = PairNumber(1, "a", "Mara’s laptop", "123 456")))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun moveReview() = draw("storage-move-review-compact") { Moving(move.copy(move = review, repos = waiting)) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun moveUnderWay() = draw("storage-move-expanded") { Moving(move) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun moveClash() = draw("storage-move-clash-compact") {
        Moving(
            move.copy(
                move = review.copy(stepId = Sdk.SidecarStorageMoveStepClash, lines = emptyList(), buttons = emptyList()),
                repos = waiting,
                clash = MoveClash(1, 1, 2, "notes", byteCount = 4 * GIB, choiceIds = listOf(Sdk.SidecarMigrationKeepBoth, Sdk.SidecarMigrationSkip), keepBothName = "notes-2"),
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun clouds() = draw("cloud-clouds-compact") { Setup(setup) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun signingIn() = draw("cloud-account-compact") {
        Setup(setup.copy(stepId = Sdk.SidecarCloudSetupAccount, canGoBack = true, choice = CloudChoice(Sdk.SidecarCloudGoogle), canSignIn = true))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun projects() = draw("cloud-projects-compact") {
        Setup(
            setup.copy(
                stepId = Sdk.SidecarCloudSetupAccount, canGoBack = true, choice = CloudChoice(Sdk.SidecarCloudGoogle), canSignIn = true,
                projects = listOf(CloudProject("sam-home", "Home"), CloudProject("sam-work", "Work", billingOff = true)), projectCount = 2,
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun kinds() = draw("cloud-kinds-compact") {
        Setup(setup.copy(stepId = Sdk.SidecarCloudSetupKind, canGoBack = true, choice = chosen, canHoldStore = true))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun price() = draw("cloud-place-compact") { Setup(placed) }

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun priceRightToLeft() = draw("cloud-place-rtl") { Setup(placed) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun making() = draw("cloud-making-expanded") {
        Setup(
            setup.copy(
                stepId = Sdk.SidecarCloudSetupMaking, choice = chosen, actId = Sdk.SidecarCloudSetupActCreate, waitsForApproval = true,
                machine = machine.copy(stateId = Sdk.SidecarCloudMachineCreating),
                steps = listOf(
                    CloudStep(Sdk.SidecarCloudMakeInvite, Sdk.SidecarCloudMakeDone),
                    CloudStep(Sdk.SidecarCloudMakeCreate, Sdk.SidecarCloudMakeDone),
                    CloudStep(Sdk.SidecarCloudMakeBoot, Sdk.SidecarCloudMakeDone),
                    CloudStep(Sdk.SidecarCloudMakeEnroll, Sdk.SidecarCloudMakeDone),
                    CloudStep(Sdk.SidecarCloudMakeAdmit, Sdk.SidecarCloudMakeCurrent),
                    CloudStep(Sdk.SidecarCloudMakeDesignate, Sdk.SidecarCloudMakeWaiting),
                ),
            ),
        )
    }

    /** Google ended the sign-in while the machine was made: it stays, and goes on once the person signed in again. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun makingWhoseSignInEnded() = draw("cloud-making-sign-in-ended-compact") {
        Setup(
            setup.copy(
                stepId = Sdk.SidecarCloudSetupMaking, choice = chosen, canTryAgain = true, signsInFirst = true,
                machine = machine.copy(stateId = Sdk.SidecarCloudMachineFailed, errorId = Sdk.SidecarCloudErrorSignInEnded),
                steps = listOf(
                    CloudStep(Sdk.SidecarCloudMakeInvite, Sdk.SidecarCloudMakeDone),
                    CloudStep(Sdk.SidecarCloudMakeCreate, Sdk.SidecarCloudMakeFailed),
                ),
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun made() = draw("cloud-done-compact") {
        Setup(setup.copy(stepId = Sdk.SidecarCloudSetupDone, choice = chosen, machine = machine))
    }

    /** Decision 1260: what the system cut off while it was made, first and with Delete; and its page where the cloud wants a sign-in for that. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unfinishedEnclave() = draw("cloud-unfinished-compact") { Machines(machines.copy(machines = listOf(unfinished) + machines.machines)) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unfinishedEnclaveSignIn() = draw("cloud-unfinished-sign-in-compact") {
        Machines(
            machines.copy(
                machines = listOf(unfinished), openKey = unfinished.key, machine = unfinished, needsSignIn = true, canSignIn = true,
                notice = CloudNotice(Sdk.SidecarCloudMachineNoticeRefused, Sdk.SidecarCloudErrorSignIn),
            ),
        )
    }

    // the cloud lets this device in no more: the person may have deleted it there themselves
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unfinishedEnclaveShutOut() = draw("cloud-unfinished-shut-out-compact") {
        Machines(
            machines.copy(
                machines = listOf(unfinished), openKey = unfinished.key, machine = unfinished, needsSignIn = true, canSignIn = true, canDeleteRemoved = true,
                notice = CloudNotice(Sdk.SidecarCloudMachineNoticeRefused, Sdk.SidecarCloudErrorAccessRemoved),
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun unfinishedEnclaveGoing() = draw("cloud-unfinished-deleting-expanded") {
        Machines(
            machines.copy(
                machines = listOf(unfinished) + machines.machines, openKey = unfinished.key, machine = unfinished,
                actId = Sdk.SidecarCloudMachineActDelete,
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun machines() = draw("cloud-machines-compact") { Machines(machines) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun machine() = draw("cloud-machine-expanded") {
        Machines(
            machines.copy(
                openKey = machine.key, machine = machine, machineRead = content, sizeIds = listOf("cpu-2", "cpu-4"), sizeId = "cpu-4",
                diskGib = machine.diskGib, price = CloudPrice(1, 52_000_000), priceRead = content, canResize = true,
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun machineWithoutItsKey() = draw("cloud-machine-sign-in-compact") {
        Machines(machines.copy(openKey = machine.key, machine = machine, machineRead = content, needsSignIn = true, canSignIn = true))
    }

    /** A machine whose costly parts are gone, and what is left of one once it was deleted. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun emptiedMachine() = draw("cloud-machine-emptied-compact") {
        val emptied = machine.copy(stateId = Sdk.SidecarCloudMachineEmptied, holdsStore = false, parts = machine.parts.drop(2))
        Machines(machines.copy(openKey = machine.key, machine = emptied, machineRead = content, canFinishDelete = true, finishSignsIn = true))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun machineLeftParts() = draw("cloud-machines-left-compact") {
        val parts = listOf(
            CloudPart(Sdk.SidecarCloudPartDisk, "vol-0a1b", Sdk.SidecarCloudPartMaybe, costs = true, consoleUrl = "https://console.example/vol-0a1b"),
            CloudPart(Sdk.SidecarCloudPartStack, "ur-9f2c", Sdk.SidecarCloudPartMaybe),
        )
        val left = CloudLeft(Sdk.SidecarCloudAmazon, parts, indexerStands = true)
        Machines(machines.copy(machines = listOf(machine), notice = CloudNotice(Sdk.SidecarCloudMachineNoticeDeleted), left = left, leftCloudId = left.cloudId))
    }

    /** Only a removed device wrote it down. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun uncheckedMachine() = draw("cloud-machine-unchecked-compact") {
        val unchecked = unfinished.copy(isUnfinished = false, isUnchecked = true, byDeviceName = "Old phone", consoleUrl = "https://console.example/vm")
        Machines(machines.copy(openKey = unchecked.key, machine = unchecked, machineRead = content))
    }

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    private fun draw(name: String, light: Boolean = false, page: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { page() } }
        compose.captureWindow(name)
    }

    /** Storage an earlier sign-out left (D-UI-151): one that couldn't be deleted, and one that is being deleted. */
    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun leftStorage() = draw("storage-left-expanded") {
        Storage(
            storage,
            left = listOf(
                LeftStorage("a", leftAtMillis = AT, byteCount = 3_400_000_000, errorId = Sdk.SidecarSignOutFailed),
                LeftStorage("b", leftAtMillis = AT, deleting = true),
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun oldStorageAndAnotherPersons() = draw("storage-old-compact-large-font") {
        Storage(
            storage.copy(joinedAfterStartOver = true),
            left = listOf(
                LeftStorage("a", AT, Sdk.SidecarKeptStorageStartOver, canUse = true, oldSidecarId = "old", byteCount = 3_400_000_000),
                LeftStorage(
                    "c", AT, Sdk.SidecarKeptStorageStartOver, canUse = true, oldSidecarId = "aside", setAside = true, byteCount = 120_000_000,
                    errorId = Sdk.SidecarKeptStorageShared,
                ),
                LeftStorage("b", reasonId = Sdk.SidecarKeptStorageLeftSignedIn, lastUsedAtMillis = AT, canDelete = false, byteCount = 120_000_000),
            ),
        )
    }

    /** The git repositories (decision 1176): the person's own, one this device began, one another is at, and one it can't open. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun repositories() = draw("storage-repositories-compact") { Storage(hosted) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun repositoriesLight() = draw("storage-repositories-light-compact", light = true) { Storage(hosted) }

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun repositoriesRightToLeft() = draw("storage-repositories-rtl") { Storage(hosted) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun repositoryMadeExpanded() = draw("storage-repository-made-expanded") {
        Storage(hosted.copy(repositories = repositories.copy(answer = RepositoryAnswer("notes", repository = repositories.rows.first()))))
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun noRepositoryLightExpanded() = draw("storage-repositories-none-light-expanded", light = true) {
        Storage(hosted.copy(repositories = RepositoriesUi(PageRead(KitShown(KitBody.Empty), AT), canMake = true)))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun newRepository() = draw("storage-repository-new-compact") { NewRepository(repositories) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun newRepositoryLightExpanded() = draw("storage-repository-new-light-expanded", light = true) { NewRepository(repositories) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun aNameThatIsTaken() = draw("storage-repository-taken-large-font-compact") {
        NewRepository(repositories.copy(answer = RepositoryAnswer("notes", Sdk.SidecarRepositoryRefusedTaken, repositories.rows.first())), sent = "notes")
    }

    @Composable
    private fun NewRepository(ui: RepositoriesUi, sent: String = "") = SheetOver(page = { Storage(hosted.copy(repositories = ui.copy(answer = null))) }) {
        val form = remember { RepositoryForm("", name = "notes", sent = sent) }
        val actions = object : StorageActions {}
        KitSheetContent(stringResource(R.string.storage_repository_new), foot = { RepositoryFormFoot(ui, form, actions, onClose = {}) }) {
            RepositoryFormContent(ui, form, actions)
        }
    }

    @Composable
    private fun Storage(ui: StorageUi?, host: SidecarHostState = SidecarHostState.Online, left: List<LeftStorage> = emptyList(), compiler: GoCompilerUi? = null) =
        StorageFrame(ui, host, object : StorageActions {}, StorageLinks(chooseIndexer = {}), onBack = {}, left = left, compiler = compiler)

    @Composable
    private fun Pairing(ui: StoragePairUi) = StoragePairFrame(ui, SidecarHostState.Online, object : StoragePairActions {}, onBack = {})

    @Composable
    private fun Moving(ui: StorageMoveUi) = StorageMoveFrame(ui, SidecarHostState.Online, object : StorageMoveActions {}, onBack = {})

    @Composable
    private fun Setup(ui: CloudSetupUi) =
        CloudSetupFrame(ui, SidecarHostState.Online, object : CloudSetupActions {}, CloudLinks(approvals = {}, machines = {}), onBack = {})

    @Composable
    private fun Machines(ui: CloudMachinesUi) =
        CloudMachinesFrame(ui, SidecarHostState.Online, object : CloudMachinesActions {}, CloudMachineLinks(), onBack = {})

    private fun <R : KitRowValue> window(rows: List<R>) = KitWindow(rows, KitNewest.First)

    private val content = PageRead(KitShown(KitBody.Content), AT)

    private val caps = listOf(0, 1, 2, 5, 10, 20, 50, 100).map { it * 1_000_000_000L }

    private val storage = StorageUi(
        read = content,
        where = StoragePlace(Sdk.SidecarStorageWhereIndexer, "nas"),
        part = StoragePart(Sdk.SidecarStoragePartCache, 3 * GIB, 10_000_000_000, 128 * GIB, 41 * GIB, caps),
        sync = StorageSync(Sdk.SidecarStorageSyncWaiting, "nas", 12),
        canChooseIndexer = true, canExport = true, canKeepCopies = true, copyCount = 1, canBringBack = true,
    )

    // this phone's own store, which pairs and has no indexer
    private val island = StorageUi(
        read = content,
        where = StoragePlace(Sdk.SidecarStorageWhereIsland),
        part = StoragePart(Sdk.SidecarStoragePartStore, GIB, 0, 128 * GIB, 41 * GIB, caps),
        canPair = true, pairedCount = 2, canChooseIndexer = true, canExport = true,
    )

    private val repositories = RepositoriesUi(
        read = content, canMake = true, hasTeam = true,
        rows = listOf(
            Repository("r1", "notes", "ur://sam-home/id:019b2f4e-6c1a-7d30-8a51-3f0c9e27b614", forTeam = true),
            Repository("r2", "recipes", unfinished = true),
            Repository("r3", "site", unfinished = true, deviceName = "Mara’s laptop"),
            Repository("019b2f4e-6c1a-7d30-8a51-3f0c9e27b615", "", accessId = Sdk.SidecarStorageRepositoryClosed),
        ),
    )

    private val hosted = StorageUi(read = content, where = StoragePlace(Sdk.SidecarStorageWhereHosted), canExport = true, repositories = repositories)

    private val pairing = StoragePairUi(
        read = content, open = true,
        rows = window(
            listOf(
                PairedDevice("a", Sdk.SidecarPairingGroupWaiting, "Mara’s laptop", actionId = Sdk.SidecarPairingActionCompare),
                PairedDevice("b", Sdk.SidecarPairingGroupPaired, "Studio desktop", actionId = Sdk.SidecarPairingActionUnpair,
                    sinceMillis = AT, confirmed = true, receivesMail = true),
                PairedDevice("c", Sdk.SidecarPairingGroupCandidate, "Kitchen tablet", actionId = Sdk.SidecarPairingActionOffer),
            ),
        ),
    )

    private val phone = MovePlace("p", "s1", "sam-phone")
    private val nas = MovePlace("n", "s2", "nas")

    private val review = Move(
        "m", Sdk.SidecarStorageMoveStepReview, phone, nas, listOf(nas), planVersion = 1, byteCount = 6 * GIB, roomByteCount = 90 * GIB,
        lines = listOf(
            StorageLine("storage_move_title", Sdk.SidecarStorageLineToneTitle),
            StorageLine("storage_move_whole_arrival", Sdk.SidecarStorageLineToneCard, names = listOf("notes")),
            StorageLine("storage_move_kept_until", Sdk.SidecarStorageLineToneQuiet),
        ),
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionStart, "storage_move_title", primary = true)),
    )

    private val move = StorageMoveUi(
        read = content,
        move = Move(
            "m", Sdk.SidecarStorageMoveStepMoving, phone, nas, byteCount = 6 * GIB, remainingMillis = 240_000,
            lines = listOf(
                StorageLine("storage_move_now", Sdk.SidecarStorageLineToneTitle, name = "notes"),
                StorageLine("storage_move_device_progress", Sdk.SidecarStorageLineToneProgress, byteCount = 2 * GIB, totalByteCount = 6 * GIB),
                StorageLine("storage_move_time_left", Sdk.SidecarStorageLineToneQuiet, millis = 240_000),
                StorageLine("storage_move_kept_until", Sdk.SidecarStorageLineToneQuiet),
            ),
            buttons = listOf(StorageButton(Sdk.SidecarStorageActionPause, "storage_move_pause")),
        ),
        repos = window(
            listOf(
                MoveRepo("r1", "notes", stateId = Sdk.SidecarStorageMoveRepoMoving, byteCount = 2 * GIB),
                MoveRepo("r2", "mail", stateId = Sdk.SidecarStorageMoveRepoMoved, byteCount = GIB),
                MoveRepo("r3", "photos", stateId = Sdk.SidecarStorageMoveRepoWaiting, byteCount = 3 * GIB),
            ),
        ),
    )

    // nothing moves before the person says yes
    private val waiting = window(move.repos.rows.map { it.copy(stateId = Sdk.SidecarStorageMoveRepoWaiting) })

    private val kinds = listOf(Sdk.SidecarCloudKindIndexer, Sdk.SidecarCloudKindIndexerEnclave, Sdk.SidecarCloudKindAgentsEnclave)

    private val setup = CloudSetupUi(
        read = content, stepId = Sdk.SidecarCloudSetupCloud, regionsRead = content, priceRead = content,
        clouds = listOf(
            CloudOffer(Sdk.SidecarCloudGoogle, kinds, listOf("cpu-2", "cpu-4")),
            CloudOffer(Sdk.SidecarCloudAmazon, kinds, listOf("cpu-2", "cpu-4")),
        ),
    )

    private val chosen = CloudChoice(Sdk.SidecarCloudGoogle, Sdk.SidecarCloudKindIndexerEnclave, true, "us-central1", "cpu-2", 50)

    private val placed = setup.copy(
        stepId = Sdk.SidecarCloudSetupPlace, canGoBack = true, choice = chosen, accountName = "sam-home",
        regions = listOf(CloudRegion("us-central1", 68_000_000, 23_000)), price = CloudPrice(1, 31_000_000, 22_000_000, 5_000_000, "tdx", 400_000, 3_600_000, "2026-12-24"),
    )

    private val machine = CloudMachine(
        "k", Sdk.SidecarCloudGoogle, "sam-home", "us-central1", Sdk.SidecarCloudKindIndexerEnclave, "cpu-2", 50, "tdx",
        Sdk.SidecarCloudMachineRunning, holdsStore = true, monthlyMicros = 31_000_000,
        parts = listOf(
            CloudPart(Sdk.SidecarCloudPartVm, "ur-9f2c", Sdk.SidecarCloudPartThere, costs = true),
            CloudPart(Sdk.SidecarCloudPartDisk, "ur-9f2c-data", Sdk.SidecarCloudPartThere, costs = true),
            CloudPart(Sdk.SidecarCloudPartNetwork, "ur-9f2c-net", Sdk.SidecarCloudPartThere),
        ),
    )

    private val unfinished = CloudMachine(
        "u", Sdk.SidecarCloudAmazon, "123456789012", "us-east-2", Sdk.SidecarCloudKindAgentsEnclave,
        stateId = Sdk.SidecarCloudMachineFailed, isUnfinished = true,
    )

    private val machines = CloudMachinesUi(
        read = content, machineRead = content, priceRead = content,
        machines = listOf(
            machine,
            machine.copy(
                key = "l", cloudId = Sdk.SidecarCloudAmazon, accountName = "123456789012", regionId = "us-east-2",
                kindId = Sdk.SidecarCloudKindIndexer, stateId = Sdk.SidecarCloudMachineStopped, holdsStore = false,
            ),
        ),
    )
}
