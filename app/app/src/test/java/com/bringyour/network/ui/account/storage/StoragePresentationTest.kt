package com.bringyour.network.ui.account.storage

import com.bringyour.network.ui.shell.MigrationBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What ST1 to ST4 draw from the storage as read, and what they leave undrawn. */
class StoragePresentationTest {
    private val island = StorageStatus(mode = StorageMode.ISLAND, holder = "fixture-phone", holderThis = true)
    private val network = StorageStatus(mode = StorageMode.NETWORK, holder = "fixture-store")

    private fun repo(name: String, bytes: Long, finished: Boolean = false, skipped: Boolean = false) =
        StorageMigrationRepo(
            repoId = "repo-$name",
            name = name,
            kind = "files",
            byteCount = bytes,
            finished = finished,
            skipped = skipped,
        )

    private fun migration(
        state: StorageMigrationState?,
        repos: List<StorageMigrationRepo>,
        moved: Long = 0,
        sourceName: String = "fixture-phone",
        destinationName: String = "fixture-store",
    ) = StorageMigration(
        migrationId = "migration-1",
        reason = "designated",
        source = "island",
        sourceName = sourceName,
        destination = "network",
        destinationName = destinationName,
        state = state,
        driver = true,
        heldElsewhere = false,
        repos = repos,
        byteCount = repos.sumOf { it.byteCount },
        movedByteCount = moved,
        openClashCount = 0,
        code = "",
        message = "",
    )

    @Test
    fun whereTheDataLivesFollowsTheModeAndTheHolder() {
        assertNull(storageWhere(null))
        assertEquals(StorageWhere.Island, storageWhere(island))
        assertEquals(StorageWhere.Indexer("fixture-store"), storageWhere(network))
        assertEquals(
            StorageWhere.CloudVm("fixture-vm", StorageCloud.GCP, "fixture-project"),
            storageWhere(network.copy(holder = "fixture-vm", holderCloud = "gcp", holderAccount = "fixture-project")),
        )
        assertEquals(
            StorageWhere.ProviderEnclave("fixture-provider", 1_700_000_000_000),
            storageWhere(
                network.copy(holderEnclave = true, holderProvider = "fixture-provider", holderEndMillis = 1_700_000_000_000),
            ),
        )
        assertEquals(
            StorageWhere.CloudEnclave(StorageCloud.AWS, "fixture-account"),
            storageWhere(network.copy(holderEnclave = true, holderCloud = "aws", holderAccount = "fixture-account")),
        )
        assertEquals(StorageWhere.Hosted(null, 0), storageWhere(StorageStatus(mode = StorageMode.HOSTED, graceEndMillis = 5)))
        assertEquals(
            StorageWhere.Hosted(StorageGraceKind.LAPSE, 9),
            storageWhere(StorageStatus(mode = StorageMode.HOSTED, graceKind = StorageGraceKind.LAPSE, graceEndMillis = 9)),
        )
    }

    @Test
    fun whereTheDataLivesNamesNoHolderItWasNotGiven() {
        assertNull(storageWhere(network.copy(holder = "")))
        assertNull(storageWhere(network.copy(holder = " ‮⁦ ")))
        assertNull(storageWhere(network.copy(holderCloud = "azure", holderAccount = "fixture-project")))
        assertNull(storageWhere(network.copy(holderCloud = "gcp", holderAccount = "")))
        assertNull(storageWhere(network.copy(holderEnclave = true, holderProvider = "")))
        assertNull(storageWhere(network.copy(holderEnclave = true, holderCloud = "gcp", holderAccount = "")))
        assertNull(storageWhere(StorageStatus(mode = null, holder = "fixture-store")))
        assertEquals(StorageWhere.Indexer("fixture store"), storageWhere(network.copy(holder = "‮fixture\nstore‬")))
    }

    @Test
    fun thisDevicesPartIsItsStoreOrItsCacheNeverTheHostedStores() {
        assertEquals(
            StorageDevicePart.Holder(storeByteCount = 10, capByteCount = 0, diskByteCount = 100, diskFreeByteCount = 40, full = false),
            storageDevicePart(island.copy(storeByteCount = 10, diskByteCount = 100, diskFreeByteCount = 40)),
        )
        assertEquals(
            StorageDevicePart.Holder(storeByteCount = 10, capByteCount = 10, diskByteCount = 0, diskFreeByteCount = 0, full = true),
            storageDevicePart(network.copy(holderThis = true, storeByteCount = 10, capByteCount = 10, full = true)),
        )
        assertEquals(StorageDevicePart.Cache(5, 2048), storageDevicePart(network.copy(cacheByteCount = 5, cacheCapByteCount = 2048)))
        assertNull(storageDevicePart(StorageStatus(mode = StorageMode.HOSTED, storeByteCount = 10)))
        assertNull(storageDevicePart(island.copy(holderThis = false)))
        assertNull(storageDevicePart(null))
    }

    @Test
    fun aTypedCapIsItsBytesInAnyScriptAndNeverNoCapByMistake() {
        assertEquals(96_000_000_000L, storageCapBytes("96"))
        assertEquals(1_500_000_000L, storageCapBytes(" 1.5 "))
        assertEquals(1_500_000_000L, storageCapBytes("1,5"))
        assertEquals(12_500_000_000L, storageCapBytes("\u0661\u0662\u066B\u0665"))
        // an empty field, a word, two fractions, a sign, nothing and more than a count holds
        for (text in listOf("", " ", "0", "0.0000000001", "-5", "1.2.3", "1.000.000", "two", "5 GB", "1e3", ".", "99999999999")) {
            assertNull(text, storageCapBytes(text))
        }
    }

    @Test
    fun aCapSavedAsItWasOpenedStaysWhatItWas() {
        for (byteCount in listOf(1L, 1_000_000_000L, 2_147_483_648L, 50_000_000_000L, Long.MAX_VALUE)) {
            assertEquals(byteCount, storageCapBytes(storageCapText(byteCount)))
        }
        assertEquals("50", storageCapText(50_000_000_000))
        assertEquals("", storageCapText(0))
    }

    @Test
    fun aFormatChangeAsksWhatItDoesAndADeletionTurnedOffAsksNothing() {
        val off = StorageFormat()
        val on = StorageFormat(on = true)
        assertEquals(StorageFormatQuestion.ON, storageFormatQuestion(off, on))
        assertEquals(StorageFormatQuestion.OFF, storageFormatQuestion(on.copy(purge = true, drop = true), off))
        assertEquals(StorageFormatQuestion.PURGE, storageFormatQuestion(on.copy(drop = true), on.copy(purge = true, drop = true)))
        assertEquals(StorageFormatQuestion.DROP, storageFormatQuestion(on, on.copy(drop = true)))
        assertNull(storageFormatQuestion(on.copy(purge = true), on))
        assertNull(storageFormatQuestion(on.copy(drop = true), on))
        assertNull(storageFormatQuestion(on, on))
    }

    @Test
    fun theSyncStatusReadsOnlyAnotherHoldersQueue() {
        assertEquals(
            StorageSyncStatusInput("fixture-store", StorageHolderReachability.Offline, 12),
            storageSyncStatusInput(network.copy(queuedCount = 12)),
        )
        assertEquals(
            StorageSyncStatusInput("fixture-store", StorageHolderReachability.Reachable, 0),
            storageSyncStatusInput(network.copy(holderReachable = true)),
        )
        // while the app starts nobody asked the holder yet: what waits is shown, and no holder as offline
        val starting = network.copy(holderUnasked = true)
        assertNull(presentStorageSyncStatus(storageSyncStatusInput(starting)))
        assertEquals(
            StorageSyncStatusPresentation.Waiting("fixture-store", 12),
            presentStorageSyncStatus(storageSyncStatusInput(starting.copy(queuedCount = 12))),
        )
        // the footer draws nothing for a reachable holder with nothing waiting
        assertNull(presentStorageSyncStatus(storageSyncStatusInput(network.copy(holderReachable = true))))
        assertNull(storageSyncStatusInput(network.copy(holderThis = true, queuedCount = 3)))
        assertNull(storageSyncStatusInput(island.copy(queuedCount = 3)))
        assertNull(storageSyncStatusInput(StorageStatus(mode = StorageMode.HOSTED, queuedCount = 3)))
        assertNull(storageSyncStatusInput(null))
    }

    @Test
    fun storageFullNamesTheHolderOnlyWhileItIsFull() {
        assertEquals("fixture-store", storageFullHolder(network.copy(full = true)))
        assertNull(storageFullHolder(network))
        assertNull(storageFullHolder(network.copy(full = true, holder = "")))
        assertNull(storageFullHolder(StorageStatus(mode = StorageMode.HOSTED, full = true, holder = "x")))
    }

    @Test
    fun theBackupSwitchIsOnlyAPhoneIslandsOwn() {
        assertTrue(storageOffersBackup(island))
        assertFalse(storageOffersBackup(island.copy(holderThis = false)))
        assertFalse(storageOffersBackup(island.copy(clearable = true)))
        // the island this phone gives to the store indexer it named
        assertTrue(storageOffersBackup(network.copy(holderThis = true)))
        assertFalse(storageOffersBackup(network))
        assertFalse(storageOffersBackup(network.copy(holderThis = true, clearable = true)))
        assertFalse(storageOffersBackup(StorageStatus(mode = StorageMode.HOSTED)))
        assertFalse(storageOffersBackup(StorageStatus(mode = StorageMode.HOSTED, holderThis = true)))
        assertFalse(storageOffersBackup(null))
    }

    @Test
    fun theBarShowsOnlyWhileTheStatusCountsContentOutsideTheStore() {
        assertEquals(MigrationBar.None, migrationBarOf(null))
        assertEquals(MigrationBar.None, migrationBarOf(StorageState(status = null)))
        val pending = migration(StorageMigrationState.PENDING, listOf(repo("notes", 700)))
        // a listed migration with no bytes in the status draws no bar
        assertEquals(MigrationBar.None, migrationBarOf(StorageState(status = network, migrations = listOf(pending))))
    }

    @Test
    fun theBarCountsWhatIsStillInTheSourceAndWhereItGoes() {
        val status = network.copy(migrationByteCount = 1200)
        val waiting = migration(
            StorageMigrationState.CLASH,
            listOf(repo("notes", 700), repo("photos", 300), repo("mail", 200), repo("done", 999, finished = true)),
        )
        assertEquals(
            MigrationBar.Waiting(repoCount = 3, byteCount = 1200, source = "fixture-phone", destination = "fixture-store"),
            migrationBarOf(StorageState(status = status, migrations = listOf(waiting))),
        )
        // a migration that names no destination yet goes to the network store's holder
        assertEquals(
            MigrationBar.Waiting(repoCount = 3, byteCount = 1200, source = "fixture-phone", destination = "fixture-store"),
            migrationBarOf(StorageState(status = status, migrations = listOf(waiting.copy(destinationName = "")))),
        )
    }

    @Test
    fun theBarShowsAMovesProgressNeverPastItsSize() {
        val status = network.copy(migrationByteCount = 800)
        val moving = migration(StorageMigrationState.RUNNING, listOf(repo("notes", 1200)), moved = 400)
        assertEquals(
            MigrationBar.Moving(destination = "fixture-store", movedByteCount = 400, byteCount = 1200, paused = false),
            migrationBarOf(StorageState(status = status, migrations = listOf(moving))),
        )
        val paused = moving.copy(state = StorageMigrationState.PAUSED, movedByteCount = 5000)
        assertEquals(
            MigrationBar.Moving(destination = "fixture-store", movedByteCount = 1200, byteCount = 1200, paused = true),
            migrationBarOf(StorageState(status = status, migrations = listOf(paused))),
        )
    }

    @Test
    fun aSkippedRepoKeepsTheBarInQuieterWords() {
        val status = network.copy(migrationByteCount = 300)
        val done = migration(
            StorageMigrationState.DONE,
            listOf(repo("photos", 900, finished = true), repo("notes", 300, finished = true, skipped = true)),
        )
        assertEquals(
            MigrationBar.Skipped(repo = "notes", source = "fixture-phone"),
            migrationBarOf(StorageState(status = status, migrations = listOf(done))),
        )
    }

    @Test
    fun contentNoMigrationDescribesStillShowsTheBarWithItsSizeAlone() {
        val status = network.copy(migrationByteCount = 4096)
        assertEquals(MigrationBar.Outside(4096), migrationBarOf(StorageState(status = status)))
        // an unnamed source or destination, or a state this app does not know, never makes up a name
        val unnamed = migration(StorageMigrationState.PENDING, listOf(repo("notes", 1)), sourceName = "")
        assertEquals(MigrationBar.Outside(4096), migrationBarOf(StorageState(status = status, migrations = listOf(unnamed))))
        val unknown = migration(null, listOf(repo("notes", 1)))
        assertEquals(MigrationBar.Outside(4096), migrationBarOf(StorageState(status = status, migrations = listOf(unknown))))
        val failed = migration(StorageMigrationState.FAILED, listOf(repo("notes", 1)))
        assertEquals(MigrationBar.Outside(4096), migrationBarOf(StorageState(status = status, migrations = listOf(failed))))
        val islandOutside = island.copy(migrationByteCount = 10)
        val toNowhere = migration(StorageMigrationState.PENDING, listOf(repo("notes", 1)), destinationName = "")
        assertEquals(
            MigrationBar.Outside(10),
            migrationBarOf(StorageState(status = islandOutside, migrations = listOf(toNowhere.copy(destination = "")))),
        )
    }
}
