package com.bringyour.network.ui.account.storage

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.ui.shell.MigrationBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shell's migration bar (ST1) over a fake Storage(): what it publishes for
 * each read, and that a change of Sidecar never lets an earlier one's answer
 * through. Nothing here loads the sdk.
 */
class StorageBarReaderTest {

    private class FakeStorage : StorageController {
        val calls = mutableListOf<String>()
        var told: StorageListener? = null
        private val reads = ArrayDeque<(StorageRead) -> Unit>()

        override fun read(answer: (StorageRead) -> Unit) {
            calls += "read"
            reads.addLast(answer)
        }

        override fun refresh() {
            calls += "refresh"
        }

        override fun setCap(byteCount: Long, answer: (StorageAnswer) -> Unit) = error("the bar sends no act")

        override fun setCacheCap(byteCount: Long, answer: (StorageAnswer) -> Unit) = error("the bar sends no act")

        override fun setBackup(enabled: Boolean, answer: (StorageAnswer) -> Unit) = error("the bar sends no act")

        override fun setListener(listener: StorageListener?) {
            told = listener
        }

        override fun close() = Unit

        fun answerRead(read: StorageRead) = reads.removeFirst()(read)
    }

    private val posted = ArrayDeque<() -> Unit>()
    private val published = mutableListOf<MigrationBar>()
    private val reader = StorageBarReader(post = { posted += it }, publish = { published += it })

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private val waiting = StorageState(
        status = StorageStatus(mode = StorageMode.NETWORK, holder = "fixture-store", migrationByteCount = 300),
        migrations = listOf(
            StorageMigration(
                migrationId = "migration-1",
                reason = "designated",
                source = "island",
                sourceName = "fixture-phone",
                destination = "network",
                destinationName = "fixture-store",
                state = StorageMigrationState.PENDING,
                driver = true,
                heldElsewhere = false,
                repos = listOf(StorageMigrationRepo("repo-1", "notes", "files", 300, finished = false, skipped = false)),
                byteCount = 300,
                movedByteCount = 0,
                openClashCount = 0,
                code = "",
                message = "",
            ),
        ),
    )

    @Test
    fun aSidecarsStorageDrawsTheBarItReportsAndNothingBefore() {
        val storage = FakeStorage()
        reader.setTarget(storage)
        assertSame(reader.listener, storage.told)
        assertEquals(listOf("refresh", "read"), storage.calls)
        assertEquals(listOf<MigrationBar>(MigrationBar.None), published)
        storage.answerRead(StorageRead.Ready(waiting))
        drain()
        assertEquals(
            MigrationBar.Waiting(repoCount = 1, byteCount = 300, source = "fixture-phone", destination = "fixture-store"),
            published.last(),
        )
    }

    @Test
    fun aChangeReadsAgainAndAnUnreadableStateHidesTheBar() {
        val storage = FakeStorage()
        reader.setTarget(storage)
        storage.answerRead(StorageRead.Ready(waiting))
        drain()
        storage.told!!.onStorageChanged()
        drain()
        storage.answerRead(StorageRead.Unreadable)
        drain()
        assertEquals(MigrationBar.None, published.last())
    }

    @Test
    fun aNewSidecarDropsTheOldOnesAnswerAndItsListener() {
        val first = FakeStorage()
        reader.setTarget(first)
        val second = FakeStorage()
        reader.setTarget(second)
        assertNull(first.told)
        first.answerRead(StorageRead.Ready(waiting))
        drain()
        assertEquals(listOf<MigrationBar>(MigrationBar.None, MigrationBar.None), published)
        // no Sidecar: no bar, and nothing read
        reader.setTarget(null)
        assertNull(second.told)
        second.answerRead(StorageRead.Ready(waiting))
        drain()
        assertEquals(MigrationBar.None, published.last())
        assertTrue(published.none { it is MigrationBar.Waiting })
    }

    @Test
    fun onlyDoneIsDoneAndEveryOtherAnswerIsARefusal() {
        assertEquals(StorageAnswer.Done, storageAnswerOf(SidecarAnswer.Done("")))
        assertEquals(
            StorageAnswer.Refused("STORAGE_CHOICE", "a cap under the store's size"),
            storageAnswerOf(SidecarAnswer.Refused("STORAGE_CHOICE", "a cap under the store's size")),
        )
        assertEquals(StorageAnswer.Refused(STORAGE_UNAVAILABLE, ""), storageAnswerOf(SidecarAnswer.ApprovalPending("a1")))
        assertEquals(StorageAnswer.Refused(STORAGE_UNAVAILABLE, ""), storageAnswerOf(SidecarAnswer.CosignsPending("p1")))
    }
}
