package com.bringyour.network.ui.account.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StorageSyncStatusPresentationTest {
    private val holder = "fixture-store"

    @Test
    fun aReachableHolderWithAnEmptyQueueDrawsNoLine() {
        assertNull(presentStorageSyncStatus(StorageSyncStatusInput(holder, StorageHolderReachability.Reachable, 0)))
    }

    @Test
    fun aReachableHolderReportsTheExactNumberOfChangesWaitingForIt() {
        for (count in listOf(1, 12, Int.MAX_VALUE)) {
            assertEquals(
                StorageSyncStatusPresentation.Waiting(holder, count),
                presentStorageSyncStatus(StorageSyncStatusInput(holder, StorageHolderReachability.Reachable, count)),
            )
        }
    }

    @Test
    fun offlineHoldersAreStillNamedWhenNothingIsQueued() {
        for (count in listOf(0, 1, 12)) {
            assertEquals(
                StorageSyncStatusPresentation.Offline(holder, count),
                presentStorageSyncStatus(StorageSyncStatusInput(holder, StorageHolderReachability.Offline, count)),
            )
        }
    }

    @Test
    fun missingInvalidAndReplacedSnapshotsLeaveNoStaleHolderStatus() {
        val former = StorageSyncStatusInput(holder, StorageHolderReachability.Offline, 12)
        assertEquals(StorageSyncStatusPresentation.Offline(holder, 12), presentStorageSyncStatus(former))
        assertNull(presentStorageSyncStatus(null))
        assertNull(presentStorageSyncStatus(former.copy(holderName = " \t ")))
        assertNull(presentStorageSyncStatus(former.copy(queuedCount = -1)))

        val replacement = StorageSyncStatusInput("fixture-replacement", StorageHolderReachability.Reachable, 1)
        assertEquals(
            StorageSyncStatusPresentation.Waiting("fixture-replacement", 1),
            presentStorageSyncStatus(replacement),
        )
    }

    @Test
    fun holderNamesStayPlainWithinTheFooter() {
        val named = StorageSyncStatusInput(" \u202efixture\u202c\nholder\u2069 ", StorageHolderReachability.Offline, 12)
        assertEquals(StorageSyncStatusPresentation.Offline("fixture holder", 12), presentStorageSyncStatus(named))
    }
}
