package com.bringyour.network.ui.account.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Storage().State()'s JSON as the app decodes it. The fixture follows the
 * sdk's sidecarStorageState field for field (sidecar_storage.go on
 * storage-sdk, under its json tags), with the parts its own
 * TestSidecarStorageStateReadsEveryPartAndHearsStorageEvents reads: a status,
 * a migration with a clash, a pairing and an unread part.
 */
class StorageJsonTest {
    private val migrationId = "0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e1f"
    private val repoId = "0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e20"
    private val clashId = "0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e21"
    private val peerId = "0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e22"

    // the sdk's State() for a Community network whose store indexer holds the store, read from another device
    private val stateJson = """
        {
          "status": {
            "mode": "network",
            "holder": "fixture-store",
            "holder_id": "0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e23",
            "store_byte_count": 1200000000,
            "disk_byte_count": 4000000000000,
            "disk_free_byte_count": 3000000000000,
            "cache_byte_count": 400000000,
            "cache_cap_byte_count": 2147483648,
            "queued_count": 12,
            "migration_byte_count": 1200000000,
            "migration_count": 1,
            "migration": "clash",
            "future_field": {"ignored": true}
          },
          "migrations": [
            {
              "migration_id": "$migrationId",
              "reason": "designated",
              "source": "island",
              "source_name": "fixture-phone",
              "destination": "network",
              "destination_id": "0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e23",
              "destination_name": "fixture-store",
              "choices": [],
              "state": "clash",
              "driver": true,
              "repos": [
                {"repo_id": "$repoId", "name": "notes", "kind": "files", "object_count": 3, "byte_count": 700000000, "admin": true, "clash_id": "$clashId"},
                {"repo_id": "0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e24", "name": "mail", "kind": "mail", "object_count": 9, "byte_count": 500000000, "admin": true, "step": "skipped", "finished": true}
              ],
              "clashes": [
                {"clash_id": "$clashId", "detected": true, "reason": "name", "repo_id": "$repoId", "choices": ["keep-both", "merge", "skip"], "open": true, "order": 1}
              ],
              "byte_count": 1200000000,
              "moved_byte_count": 0,
              "room_byte_count": -1,
              "readmit": []
            },
            {"reason": "upgrade", "state": "pending", "repos": [], "clashes": [], "byte_count": 1}
          ],
          "pairing_open": true,
          "pairing_open_until_millis": 1700000000000,
          "pairings": [
            {"pairing_id": "0193f1a2-7b3c-7d4e-8f50-6a7b8c9d0e25", "peer_id": "$peerId", "peer": "laptop", "state": "incoming"}
          ],
          "candidates": [{"sidecar_id": "$peerId", "name": "laptop", "state": "live"}],
          "unavailable": [
            {"part": "pairings", "code": "STORAGE_REFUSED", "message": "a hosted network pairs no islands"},
            {"part": "a_part_from_a_newer_sdk", "code": "X"}
          ]
        }
    """.trimIndent()

    @Test
    fun theSdksStateDecodesEveryPartTheScreensRead() {
        val state = decodeStorageState(stateJson)
        assertNotNull(state)
        state!!
        val status = state.status!!
        assertEquals(StorageMode.NETWORK, status.mode)
        assertEquals("fixture-store", status.holder)
        assertFalse(status.holderThis)
        assertFalse(status.holderReachable)
        assertFalse(status.holderUnasked)
        assertEquals(12, status.queuedCount)
        assertEquals(400_000_000L, status.cacheByteCount)
        assertEquals(2_147_483_648L, status.cacheCapByteCount)
        assertEquals(1_200_000_000L, status.migrationByteCount)

        // the migration with no id is left out: nothing could act on it
        assertEquals(1, state.migrations.size)
        val migration = state.migrations.single()
        assertEquals(migrationId, migration.migrationId)
        assertEquals(StorageMigrationState.CLASH, migration.state)
        assertEquals("fixture-phone", migration.sourceName)
        assertEquals("fixture-store", migration.destinationName)
        assertTrue(migration.driver)
        assertEquals(1, migration.openClashCount)
        assertEquals(listOf("notes", "mail"), migration.repos.map { it.name })
        assertFalse(migration.repos[0].finished)
        assertTrue(migration.repos[1].finished)
        assertTrue(migration.repos[1].skipped)

        assertTrue(state.pairingOpen)
        assertEquals(1_700_000_000_000L, state.pairingOpenUntilMillis)
        assertEquals(listOf(peerId), state.pairings.map { it.peerId })

        // a part this app does not know is left out; the known one keeps the sdk's words
        assertEquals(
            listOf(StorageUnavailable(StoragePart.PAIRINGS, "STORAGE_REFUSED", "a hosted network pairs no islands")),
            state.unavailable,
        )
        assertNull(state.export)
    }

    @Test
    fun aStateWithNoStatusYetIsReadNotEmpty() {
        val state = decodeStorageState("""{"status": null, "migrations": [], "pairings": [], "candidates": []}""")
        assertNotNull(state)
        assertNull(state!!.status)
        assertTrue(state.migrations.isEmpty())
    }

    @Test
    fun theHeldStoresFormatReachesItsHoldersPartAndIsOffWhereTheSdkLeavesItOut() {
        val on = decodeStorageState(
            """{"status": {"mode": "island", "holder_this": true, "format2": true, "format2_purge": true, "format2_drop": false}}""",
        )
        assertEquals(StorageFormat(on = true, purge = true, drop = false), on!!.status!!.format)
        assertEquals(on.status!!.format, (storageDevicePart(on.status) as StorageDevicePart.Holder).format)
        val dropping = decodeStorageState(
            """{"status": {"mode": "network", "holder_this": true, "format2": true, "format2_drop": true}}""",
        )
        assertEquals(StorageFormat(on = true, purge = false, drop = true), dropping!!.status!!.format)
        assertEquals(StorageFormat(), decodeStorageState(stateJson)!!.status!!.format)
    }

    @Test
    fun aModeThisAppDoesNotKnowKeepsTheStatusButNamesNoMode() {
        val state = decodeStorageState("""{"status": {"mode": "orbital", "holder": "fixture-store"}}""")
        assertNull(state!!.status!!.mode)
        assertNull(storageWhere(state.status))
    }

    @Test
    fun anUndecodableOrNegativeAnswerIsUnreadNeverAGuess() {
        assertNull(decodeStorageState(""))
        assertNull(decodeStorageState("not json"))
        assertNull(decodeStorageState("""{"status": {"mode": "island", "queued_count": "twelve"}}"""))
        assertNull(decodeStorageState("""{"status": {"mode": "island", "store_byte_count": -1}}"""))
        assertNull(decodeStorageState("""{"status": {"mode": "network", "queued_count": -3}}"""))
        assertNull(
            decodeStorageState(
                """{"migrations": [{"migration_id": "$migrationId", "byte_count": 1, "moved_byte_count": -1}]}""",
            ),
        )
        assertNull(
            decodeStorageState(
                """{"migrations": [{"migration_id": "$migrationId", "repos": [{"repo_id": "$repoId", "byte_count": -5}]}]}""",
            ),
        )
        assertNull(decodeStorageState("""{"export": {"state": "running", "written_byte_count": -1}}"""))
    }

    @Test
    fun anExportCarriesNoFolder() {
        val state = decodeStorageState(
            """{"export": {"state": "failed", "object_count": 4, "byte_count": 10, "written_byte_count": 6, "code": "STORAGE_FOLDER", "message": "the folder is gone", "dir": "/sdcard/x"}}""",
        )
        assertEquals(StorageExport("failed", 10, 6, 0, "STORAGE_FOLDER", "the folder is gone"), state!!.export)
    }
}
