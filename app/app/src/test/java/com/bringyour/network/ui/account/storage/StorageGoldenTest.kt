package com.bringyour.network.ui.account.storage

import com.bringyour.network.ui.shell.MigrationBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The first path's contract: State()'s JSON as the sdk's own types marshal it,
 * through the decoder to what the bar (ST1), the sync line (ST2) and Account ›
 * Storage (ST3) draw. The fixture is the output, byte for byte, of a program
 * that marshals the exported Storage() types of sdk sidecar a8ba7318 (the
 * landed storage-sdk) by their own json tags, State()'s unexported wrapper
 * keys written as sidecar_storage.go names them
 * (tmp/android-ui-storage.pUDqvKut/src/sdk/cmd/storagegolden, output sha256
 * bb1375de). Regenerate it when Storage()'s types change.
 */
class StorageGoldenTest {
    private val sdkStateJson =
        "{\"candidates\":[{\"sidecar_id\":\"0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e22\",\"name\":\"laptop\",\"state\":\"live\"}],\"migratio" +
        "ns\":[{\"migration_id\":\"0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e1f\",\"reason\":\"designated\",\"source\":\"island\",\"source_na" +
        "me\":\"fixture-phone\",\"destination\":\"network\",\"destination_id\":\"0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e23\",\"destinati" +
        "on_name\":\"fixture-store\",\"choices\":[],\"state\":\"clash\",\"driver\":true,\"repos\":[{\"repo_id\":\"0193f1a2-7b3c-7d4e-8f" +
        "50-6a7b8c9d0e20\",\"name\":\"notes\",\"kind\":\"files\",\"object_count\":3,\"byte_count\":700000000,\"admin\":true,\"clash_id\"" +
        ":\"0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e21\"},{\"repo_id\":\"0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e24\",\"name\":\"mail\",\"kind" +
        "\":\"mail\",\"object_count\":9,\"byte_count\":500000000,\"admin\":true,\"step\":\"skipped\",\"finished\":true}],\"clashes\":[{\"" +
        "clash_id\":\"0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e21\",\"detected\":true,\"reason\":\"name\",\"repo_id\":\"0193f1a2-7b3c-7d4e" +
        "-8f50-6a7b8c9d0e20\",\"name\":\"notes\",\"kind\":\"files\",\"choices\":[\"keep-both\",\"merge\",\"skip\"],\"keep_both_name\":\"not" +
        "es (fixture-phone)\",\"order\":1,\"open\":true}],\"byte_count\":1200000000,\"moved_byte_count\":0,\"room_byte_count\":-1," +
        "\"readmit\":[]}],\"pairing_open\":true,\"pairing_open_until_millis\":1700000000000,\"pairings\":[{\"pairing_id\":\"0193f1" +
        "a2-7b3c-7d4e-8f50-6a7b8c9d0e25\",\"peer_id\":\"0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e22\",\"peer\":\"laptop\",\"state\":\"inco" +
        "ming\"}],\"status\":{\"mode\":\"network\",\"holder\":\"fixture-store\",\"holder_id\":\"0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e23\"" +
        ",\"store_byte_count\":1200000000,\"disk_byte_count\":4000000000000,\"disk_free_byte_count\":3000000000000,\"cache_byt" +
        "e_count\":400000000,\"cache_cap_byte_count\":2147483648,\"queued_count\":12,\"migration_pending\":true,\"migration_byt" +
        "e_count\":1200000000,\"migration_count\":1,\"migration\":\"clash\"},\"unavailable\":[{\"code\":\"STORAGE_REFUSED\",\"message" +
        "\":\"a hosted network pairs no islands\",\"part\":\"pairings\"}]}"

    @Test
    fun theSdksStateReachesTheBarTheSyncLineAndTheScreen() {
        val state = decodeStorageState(sdkStateJson)
        assertNotNull(state)
        state!!
        assertEquals(StorageWhere.Indexer("fixture-store"), storageWhere(state.status))
        assertEquals(StorageDevicePart.Cache(400_000_000, 2_147_483_648), storageDevicePart(state.status))
        assertEquals(
            StorageSyncStatusPresentation.Offline("fixture-store", 12),
            presentStorageSyncStatus(storageSyncStatusInput(state.status)),
        )
        // the clash waits: the repo not yet moved, on the device it is on, for the store's holder
        assertEquals(
            MigrationBar.Waiting(repoCount = 1, byteCount = 700_000_000, source = "fixture-phone", destination = "fixture-store"),
            migrationBarOf(state),
        )
        assertEquals(1, state.migrations.single().openClashCount)
        assertEquals(listOf(false, true), state.migrations.single().repos.map { it.skipped })
        assertEquals(listOf("laptop"), state.pairings.map { it.peer })
        assertEquals(listOf(StoragePart.PAIRINGS), state.unavailable.map { it.part })
    }
}
