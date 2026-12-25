package com.bringyour.network.ui.account.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ST7's first step over a fake Storage(): an island finds its network's store, and the person's word joins or declines it. */
class StorageJoinTest {
    private class FakeStorage(var state: StorageState) : StorageController {
        val calls = mutableListOf<String>()
        var join: StorageJoin? = null
        var answerJudged: StorageAnswer = StorageAnswer.Done

        override fun read(answer: (StorageRead) -> Unit) = answer(StorageRead.Ready(state))
        override fun refresh() = Unit
        override fun setCap(byteCount: Long, answer: (StorageAnswer) -> Unit) = Unit
        override fun setCacheCap(byteCount: Long, answer: (StorageAnswer) -> Unit) = Unit
        override fun setBackup(enabled: Boolean, answer: (StorageAnswer) -> Unit) = Unit
        override fun setListener(listener: StorageListener?) = Unit
        override fun close() = Unit

        override fun join(refresh: Boolean, answer: (StorageJoin?) -> Unit) {
            calls += "join:$refresh"
            answer(join)
        }

        override fun judgeJoin(shown: StorageJoinCandidate, matches: Boolean, answer: (StorageAnswer) -> Unit) {
            calls += "judge:${shown.safetyNumber.take(5)}:$matches"
            answer(answerJudged)
        }
    }

    private val island = StorageState(StorageStatus(mode = StorageMode.ISLAND, holder = "fixture-phone", holderThis = true))
    private val network = StorageState(StorageStatus(mode = StorageMode.NETWORK, holder = "fixture-store"))
    private val store = StorageJoinCandidate(
        "01000000-0000-0000-0000-000000000001", "01234".repeat(12), confirmed = false, declined = false, admitted = false, hosted = false, refused = "",
    )
    private val found = StorageJoin("02000000-0000-0000-0000-000000000002", joined = false, candidates = listOf(store))

    private fun showing(storage: FakeStorage) = StorageScreenModel(post = { it() }).also {
        it.setTarget(storage)
        it.setVisible(true)
    }

    @Test
    fun anIslandLooksForTheStoreOnceItShowsAndASharedStoreDoesNot() {
        val storage = FakeStorage(island).also { it.join = found }
        val model = showing(storage)
        assertEquals(listOf("join:true"), storage.calls)
        assertEquals(found, model.ui.join)
        model.setVisible(false)
        assertNull(model.ui.join)
        model.readJoin()
        assertEquals(1, storage.calls.size)

        val shared = FakeStorage(network).also { it.join = found }
        assertNull(showing(shared).ui.join)
        assertTrue(shared.calls.isEmpty())
    }

    @Test
    fun theNumberTheScreenShowsIsTheOneJudged() {
        val storage = FakeStorage(island).also { it.join = found }
        val model = showing(storage)
        // a number the screen no longer shows for that store takes no word
        model.judgeJoin(store.copy(safetyNumber = "99999".repeat(12)), matches = true)
        assertEquals(listOf("join:true"), storage.calls)
        storage.join = found.copy(candidates = listOf(store.copy(confirmed = true)))
        model.judgeJoin(store, matches = true)
        assertEquals(listOf("join:true", "judge:01234:true", "join:false"), storage.calls)
        assertNull(model.ui.step)
        // it waits for the store's device, and is asked nothing more
        model.judgeJoin(model.ui.join!!.candidates.single(), matches = true)
        assertEquals(3, storage.calls.size)

        // the store admitted this phone: the storage is read again, and there is nothing left to join
        storage.join = storage.join!!.copy(joined = true)
        storage.state = network
        model.readJoin()
        assertEquals(StorageView.Ready(network), model.ui.view)
        assertNull(model.ui.join)
    }

    @Test
    fun aMismatchDeclinesAndTheScreenReadsWhatFollowed() {
        val storage = FakeStorage(island).also { it.join = found }
        val model = showing(storage)
        storage.join = found.copy(candidates = listOf(store.copy(declined = true)))
        model.judgeJoin(store, matches = false)
        assertEquals("judge:01234:false", storage.calls[1])
        assertTrue(model.ui.join!!.shown.single().declined)

        // a refusal shows its words, and the join is read again too
        val refused = FakeStorage(island).also {
            it.join = found
            it.answerJudged = StorageAnswer.Refused("STORAGE_REFUSED", "the safety numbers differ")
        }
        val other = showing(refused)
        other.judgeJoin(store, matches = true)
        assertEquals(StorageStep.Refused(StorageAct.JOIN, "STORAGE_REFUSED", "the safety numbers differ"), other.ui.step)
        assertEquals("join:false", refused.calls.last())
    }

    @Test
    fun theSdksReportReachesTheCard() {
        val number = "01234".repeat(12)
        val join = decodeStorageJoin(
            """{"sidecar_id":"02000000-0000-0000-0000-000000000002","stage":"compare","lists":2,"candidates":[""" +
                """{"holder":"01000000-0000-0000-0000-000000000001","safety_number":"$number"},""" +
                """{"holder":"03000000-0000-0000-0000-000000000003","hosted":true,"refused":"its log did not verify"},""" +
                """{"holder":"04000000-0000-0000-0000-000000000004"}]}""",
        )!!
        assertFalse(join.joined)
        assertEquals("02000000-0000-0000-0000-000000000002", join.sidecarId)
        // a store that has not been read says nothing yet
        assertEquals(listOf(true, false), join.shown.map { it.comparable })
        assertEquals(listOf("01234 01234 01234 01234"), join.shown[0].number!!.lines().distinct())
        assertTrue(decodeStorageJoin("""{"joined":"01000000-0000-0000-0000-000000000001","candidates":[]}""")!!.joined)
        assertNull(decodeStorageJoin("nothing"))
    }
}
