package com.bringyour.network.ui.account.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Account › Storage over a fake Storage(): every call is recorded and answered
 * by the test, and every answer reaches the model through the posted queue,
 * as the main thread would run it. Nothing here loads the sdk.
 */
class StorageScreenModelTest {

    private class FakeStorage : StorageController {
        val calls = mutableListOf<String>()
        var told: StorageListener? = null
        var currentPair: (() -> Boolean)? = null
        val comparisons = mutableListOf<StoragePairAction>()
        private val reads = ArrayDeque<(StorageRead) -> Unit>()
        private val acts = ArrayDeque<(StorageAnswer) -> Unit>()

        override fun read(answer: (StorageRead) -> Unit) {
            calls += "read"
            reads.addLast(answer)
        }

        override fun refresh() {
            calls += "refresh"
        }

        override fun setCap(byteCount: Long, answer: (StorageAnswer) -> Unit) {
            calls += "cap:$byteCount"
            acts.addLast(answer)
        }

        override fun setCacheCap(byteCount: Long, answer: (StorageAnswer) -> Unit) {
            calls += "cache:$byteCount"
            acts.addLast(answer)
        }

        override fun setBackup(enabled: Boolean, answer: (StorageAnswer) -> Unit) {
            calls += "backup:$enabled"
            acts.addLast(answer)
        }

        override fun setFormat(format: StorageFormat, answer: (StorageAnswer) -> Unit) {
            calls += "format:${format.on}:${format.purge}:${format.drop}"
            acts.addLast(answer)
        }

        override fun pair(action: StoragePairAction, current: () -> Boolean, answer: (StorageAnswer) -> Unit) {
            currentPair = current
            comparisons += action
            acts.addLast(answer)
        }

        override fun setListener(listener: StorageListener?) {
            told = listener
        }

        override fun close() {
            calls += "close"
        }

        fun waitingReads(): Int = reads.size

        fun answerRead(read: StorageRead) = reads.removeFirst()(read)

        fun answerAct(answer: StorageAnswer) = acts.removeFirst()(answer)
    }

    private val posted = ArrayDeque<() -> Unit>()
    private val model = StorageScreenModel(post = { posted += it })
    private val storage = FakeStorage()

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private val island = StorageState(
        status = StorageStatus(mode = StorageMode.ISLAND, holder = "fixture-phone", holderThis = true, backup = true),
    )
    private val cached = StorageState(
        status = StorageStatus(mode = StorageMode.NETWORK, holder = "fixture-store", cacheByteCount = 5),
    )

    private fun showing(state: StorageState) {
        model.setTarget(storage)
        model.setVisible(true)
        storage.answerRead(StorageRead.Ready(state))
        drain()
    }

    @Test
    fun theScreenAsksForAFreshReadAndDrawsTheStateAsLastRead() {
        model.setTarget(storage)
        assertTrue(storage.calls.isEmpty())
        assertSame(model.listener, storage.told)
        model.setVisible(true)
        assertEquals(listOf("refresh", "read"), storage.calls)
        assertEquals(StorageView.Loading, model.ui.view)
        storage.answerRead(StorageRead.Ready(island))
        // nothing changes until the main thread runs the answer
        assertEquals(StorageView.Loading, model.ui.view)
        drain()
        assertEquals(StorageView.Ready(island), model.ui.view)
    }

    @Test
    fun noStorageInTheSdkIsTheComingStateWithNoAct() {
        val coming = ComingStorageController()
        model.setTarget(coming)
        model.setVisible(true)
        drain()
        assertEquals(StorageView.Coming, model.ui.view)
        // the coming state offers no act, and one that still arrives sends nothing
        model.setBackup(false)
        model.setCap(1)
        model.setCacheCap(0)
        assertNull(model.ui.step)
        var answered: StorageAnswer? = null
        coming.setBackup(true) { answered = it }
        assertEquals(StorageAnswer.Refused(STORAGE_NOT_BUILT, ""), answered)
        answered = null
        coming.setFormat(StorageFormat(on = true)) { answered = it }
        assertEquals(StorageAnswer.Refused(STORAGE_NOT_BUILT, ""), answered)
    }

    @Test
    fun anUnreadableAnswerOffersRetryAndNothingElse() {
        model.setTarget(storage)
        model.setVisible(true)
        storage.answerRead(StorageRead.Unreadable)
        drain()
        assertEquals(StorageView.Unreadable, model.ui.view)
        storage.calls.clear()
        model.retry()
        assertEquals(listOf("refresh", "read"), storage.calls)
        storage.answerRead(StorageRead.Ready(island))
        drain()
        storage.calls.clear()
        // a retry with a readable state does nothing
        model.retry()
        assertTrue(storage.calls.isEmpty())
    }

    @Test
    fun aChangeIsReadAgainOnlyWhileTheScreenShows() {
        showing(island)
        storage.calls.clear()
        storage.told!!.onStorageChanged()
        drain()
        assertEquals(listOf("read"), storage.calls)
        storage.answerRead(StorageRead.Ready(cached))
        drain()
        assertEquals(StorageView.Ready(cached), model.ui.view)

        model.setVisible(false)
        storage.calls.clear()
        storage.told!!.onStorageChanged()
        drain()
        assertTrue(storage.calls.isEmpty())
        // the next appearance reads again
        model.setVisible(true)
        assertEquals(listOf("refresh", "read"), storage.calls)
    }

    @Test
    fun anAnswerForAnEarlierTargetIsDropped() {
        model.setTarget(storage)
        model.setVisible(true)
        val other = FakeStorage()
        model.setTarget(other)
        assertNull(storage.told)
        storage.answerRead(StorageRead.Ready(island))
        drain()
        assertEquals(StorageView.Loading, model.ui.view)
        other.answerRead(StorageRead.Ready(cached))
        drain()
        assertEquals(StorageView.Ready(cached), model.ui.view)
    }

    @Test
    fun theBackupSwitchSendsThePersonsChoiceAndReadsWhatFollowed() {
        showing(island)
        storage.calls.clear()
        // the switch already reads on
        model.setBackup(true)
        assertTrue(storage.calls.isEmpty())
        model.setBackup(false)
        assertEquals(listOf("backup:false"), storage.calls)
        assertEquals(StorageStep.Sending(StorageAct.BACKUP), model.ui.step)
        // one act at a time
        model.setBackup(false)
        assertEquals(listOf("backup:false"), storage.calls)
        storage.answerAct(StorageAnswer.Done)
        drain()
        assertNull(model.ui.step)
        assertEquals(listOf("backup:false", "read"), storage.calls)
        // the state that follows is the sdk's, never a guess of what changed
        assertEquals(StorageView.Ready(island), model.ui.view)
        assertEquals(1, storage.waitingReads())
    }

    @Test
    fun aRefusalShowsTheSdksWordsUntilDismissed() {
        showing(island)
        model.setCap(1_000_000_000)
        storage.answerAct(StorageAnswer.Refused("STORAGE_CHOICE", "a cap under the store's size"))
        drain()
        assertEquals(
            StorageStep.Refused(StorageAct.CAP, "STORAGE_CHOICE", "a cap under the store's size"),
            model.ui.step,
        )
        model.dismissRefusal()
        assertNull(model.ui.step)
    }

    @Test
    fun eachCapIsOfferedOnlyWhereThisDeviceHasThatPart() {
        showing(island)
        storage.calls.clear()
        // an island's holder has a store cap and no cache
        model.setCacheCap(0)
        model.setCap(-1)
        assertTrue(storage.calls.isEmpty())
        model.setCap(0)
        assertEquals(listOf("cap:0"), storage.calls)
        storage.answerAct(StorageAnswer.Done)
        drain()

        model.setTarget(storage)
        val fresh = FakeStorage()
        model.setTarget(fresh)
        fresh.answerRead(StorageRead.Ready(cached))
        drain()
        fresh.calls.clear()
        // another device holds this store: a cache cap, its default included, and no store cap
        model.setCap(5)
        model.setCacheCap(-2)
        assertTrue(fresh.calls.isEmpty())
        model.setCacheCap(STORAGE_CACHE_CAP_DEFAULT)
        assertEquals(listOf("cache:-1"), fresh.calls)
        // the backup switch is a phone island's alone
        fresh.answerAct(StorageAnswer.Done)
        drain()
        fresh.calls.clear()
        model.setBackup(false)
        assertTrue(fresh.calls.isEmpty())
    }

    @Test
    fun theFormatIsTheHoldersAndSaysTheWholeChoiceFromTheOneThePersonRead() {
        val off = StorageFormat()
        val on = StorageFormat(on = true)
        val purging = StorageFormat(on = true, purge = true)
        showing(cached)
        storage.calls.clear()
        // another device holds this store
        model.setFormat(off, on)
        assertTrue(storage.calls.isEmpty())

        val holder = FakeStorage()
        model.setTarget(holder)
        holder.answerRead(StorageRead.Ready(island))
        drain()
        holder.calls.clear()
        // no change, a deletion without the format, and a choice made over a format that no longer stands
        model.setFormat(off, off)
        model.setFormat(off, StorageFormat(purge = true))
        model.setFormat(purging, on)
        assertTrue(holder.calls.isEmpty())
        model.setFormat(off, on)
        assertEquals(listOf("format:true:false:false"), holder.calls)
        assertEquals(StorageStep.Sending(StorageAct.FORMAT), model.ui.step)
        holder.answerAct(StorageAnswer.Done)
        drain()
        holder.answerRead(StorageRead.Ready(island.copy(status = island.status!!.copy(format = purging))))
        drain()
        holder.calls.clear()

        model.setFormat(purging, purging.copy(drop = true))
        assertEquals(listOf("format:true:true:true"), holder.calls)
        holder.answerAct(StorageAnswer.Refused("STORAGE_NOT_DRIVER", "another device holds the store"))
        drain()
        assertEquals(
            StorageStep.Refused(StorageAct.FORMAT, "STORAGE_NOT_DRIVER", "another device holds the store"),
            model.ui.step,
        )
    }

    @Test
    fun anActsAnswerAfterTheTargetChangedIsDropped() {
        showing(island)
        model.setBackup(false)
        val other = FakeStorage()
        model.setTarget(other)
        storage.answerAct(StorageAnswer.Refused("STORAGE_REFUSED", "late"))
        drain()
        assertNull(model.ui.step)
    }

    @Test
    fun closingStopsListeningAndDropsEveryAnswer() {
        showing(island)
        model.setBackup(false)
        storage.calls.clear()
        model.close()
        assertNull(storage.told)
        storage.answerAct(StorageAnswer.Done)
        drain()
        assertEquals(StorageStep.Sending(StorageAct.BACKUP), model.ui.step)
        assertTrue(storage.calls.isEmpty())
    }

    @Test
    fun visitingFromSignupNeverPairsAndAPausedComparisonCannotReachTheSdk() {
        val number = List(3) { "12345 67890 12345 67890" }.joinToString("\n")
        val row = StoragePairing("pair", "peer", "Laptop", "confirming", number, 10L)
        showing(island.copy(pairings = listOf(row), pairingOpen = true, pairingOpenUntilMillis = 100L))
        assertTrue(storage.comparisons.isEmpty())
        model.pair(StoragePairAction.Compare(row, true), 100L)
        assertTrue(storage.comparisons.isEmpty())
        val mismatch = StoragePairAction.Compare(row, false)
        model.pair(mismatch, 99L)
        model.pair(StoragePairAction.Compare(row, true), 99L)
        assertEquals(listOf(mismatch), storage.comparisons)
        assertTrue(requireNotNull(storage.currentPair).invoke())
        model.setVisible(false)
        assertTrue(!requireNotNull(storage.currentPair).invoke())
        storage.answerAct(StorageAnswer.Done)
        drain()
        assertNull(model.ui.step)
        assertEquals(StorageView.Loading, model.ui.view)
    }

    @Test
    fun anUnpairNoticeWaitsForHandOffAndRequiresTheLatestPairingId() {
        val ended = StoragePairing("pair", "peer", "Laptop", "ended", "", 10L, unpairedByPeer = true)
        val pending = ended.copy(handOffPending = true)
        showing(island.copy(pairings = listOf(pending)))
        model.pair(StoragePairAction.Unpair(pending), 11L)
        model.pair(StoragePairAction.Unpair(ended), 11L)
        assertTrue(storage.comparisons.isEmpty())
        assertNull(model.ui.step)

        fun update(row: StoragePairing) {
            storage.told!!.onStorageChanged()
            drain()
            storage.answerRead(StorageRead.Ready(island.copy(pairings = listOf(row))))
            drain()
        }
        val missing = ended.copy(pairingId = "")
        update(missing)
        model.pair(StoragePairAction.Unpair(missing), 12L)
        assertTrue(storage.comparisons.isEmpty())
        update(ended)
        model.pair(StoragePairAction.Unpair(pending), 13L)
        model.pair(StoragePairAction.Unpair(ended.copy(pairingId = "old")), 13L)
        assertTrue(storage.comparisons.isEmpty())
        val current = StoragePairAction.Unpair(ended)
        model.pair(current, 13L)
        assertEquals(listOf(current), storage.comparisons)
    }

    @Test
    fun replacingTheStorageTargetInvalidatesQueuedPairingWork() {
        showing(island)
        model.pair(StoragePairAction.Open)
        assertEquals(listOf(StoragePairAction.Open), storage.comparisons)
        model.setTarget(FakeStorage())
        assertTrue(!requireNotNull(storage.currentPair).invoke())
        storage.answerAct(StorageAnswer.Refused("stale", "older session"))
        drain()
        assertNull(model.ui.step)
        assertEquals(StorageView.Loading, model.ui.view)
    }
}
