package com.bringyour.network.ui.account.storage

import com.bringyour.network.sidecar.SidecarAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ST7's first step over a fake Storage(): an island finds its network's store, and the person's word joins or declines it. */
class StorageJoinTest {
    private class FakeStorage(var state: String?) : StorageJoinSource {
        val calls = mutableListOf<String>()
        var join: String? = null
        var answerJudged: SidecarAnswer = SidecarAnswer.Done("")

        // a word that waits for [answerWaiting]
        var holds = false
        private val waiting = ArrayDeque<(SidecarAnswer) -> Unit>()

        fun answerWaiting(with: SidecarAnswer) = waiting.removeFirst()(with)

        override fun state(answer: (String?) -> Unit) = answer(state)

        override fun join(refresh: Boolean, answer: (String?) -> Unit) {
            calls += "join:$refresh"
            answer(join)
        }

        override fun judge(shown: StorageJoinCandidate, matches: Boolean, answer: (SidecarAnswer) -> Unit) {
            calls += "judge:${shown.safetyNumber.take(5)}:$matches"
            if (holds) waiting.addLast(answer) else answer(answerJudged)
        }
    }

    private val island = """{"status": {"mode": "island", "holder": "fixture-phone", "holder_this": true}}"""
    private val network = """{"status": {"mode": "network", "holder": "fixture-store"}}"""
    private val store = StorageJoinCandidate(
        "01000000-0000-0000-0000-000000000001", "01234".repeat(12), confirmed = false, declined = false, admitted = false, hosted = false, refused = "",
    )

    /** GetStoreJoin's value for [store], with [more] of its fields and [joined] of the report's. */
    private fun found(more: String = "", joined: String = "") =
        """{"sidecar_id": "02000000-0000-0000-0000-000000000002"$joined, "candidates": [""" +
            """{"holder": "${store.holderId}", "safety_number": "${store.safetyNumber}"$more}]}"""

    private fun showing(storage: FakeStorage) = StorageJoinModel(storage).also { it.start() }

    @Test
    fun anIslandLooksForTheStoreOnceItShowsAndASharedStoreDoesNot() {
        val storage = FakeStorage(island).also { it.join = found() }
        val model = showing(storage)
        assertEquals(listOf("join:true"), storage.calls)
        assertEquals(listOf(store), model.now.join!!.candidates)
        // the storage's own changes look for none again
        model.read()
        assertEquals(1, storage.calls.size)
        model.stop()
        assertNull(model.now.join)
        model.readJoin()
        assertEquals(1, storage.calls.size)

        val shared = FakeStorage(network).also { it.join = found() }
        assertNull(showing(shared).now.join)
        assertTrue(shared.calls.isEmpty())
    }

    @Test
    fun theNumberTheScreenShowsIsTheOneJudged() {
        val storage = FakeStorage(island).also { it.join = found() }
        val model = showing(storage)
        // a number the screen no longer shows for that store takes no word
        model.judge(store.copy(safetyNumber = "99999".repeat(12)), matches = true)
        assertEquals(listOf("join:true"), storage.calls)
        storage.join = found(""", "confirmed": true""")
        model.judge(store, matches = true)
        assertEquals(listOf("join:true", "judge:01234:true", "join:false"), storage.calls)
        assertFalse(model.now.sending)
        assertNull(model.now.refusal)
        // it waits for the store's device, and is asked nothing more
        model.judge(model.now.join!!.candidates.single(), matches = true)
        assertEquals(3, storage.calls.size)

        // the store admitted this phone: the storage is read again, and there is nothing left to join
        storage.join = found(""", "confirmed": true""", joined = """, "joined": "${store.holderId}"""")
        storage.state = network
        model.readJoin()
        assertFalse(model.now.island)
        assertNull(model.now.join)
    }

    @Test
    fun aMismatchDeclinesAndTheScreenReadsWhatFollowed() {
        val storage = FakeStorage(island).also { it.join = found() }
        val model = showing(storage)
        storage.join = found(""", "declined": true""")
        model.judge(store, matches = false)
        assertEquals("judge:01234:false", storage.calls[1])
        assertTrue(model.now.join!!.shown.single().declined)

        // a refusal shows its words, and the join is read again too
        val refused = FakeStorage(island).also {
            it.join = found()
            it.answerJudged = SidecarAnswer.Refused("STORAGE_REFUSED", "the safety numbers differ")
        }
        val other = showing(refused)
        other.judge(store, matches = true)
        assertEquals(StorageJoinRefusal(known = true, text = "the safety numbers differ"), other.now.refusal)
        assertEquals("join:false", refused.calls.last())
        other.dismissRefusal()
        assertNull(other.now.refusal)
    }

    @Test
    fun oneWordAtATimeAndAnAnswerThatComesAfterThePageWasLeftChangesNothing() {
        val storage = FakeStorage(island).also {
            it.join = found()
            it.holds = true
        }
        val model = showing(storage)
        model.judge(store, matches = true)
        assertTrue(model.now.sending)
        model.judge(store, matches = false)
        assertEquals(listOf("join:true", "judge:01234:true"), storage.calls)
        model.stop()
        model.start()
        storage.answerWaiting(SidecarAnswer.Refused("STORAGE_REFUSED", "the safety numbers differ"))
        assertNull(model.now.refusal)
        assertFalse(model.now.sending)
    }

    @Test
    fun aReadThatFailsLeavesTheNumberOnTheScreen() {
        val storage = FakeStorage(island).also { it.join = found() }
        val model = showing(storage)
        storage.join = null
        model.readJoin()
        storage.state = null
        model.read()
        assertEquals(listOf(store), model.now.join!!.candidates)
        assertNull(decodeStorageIsland("nothing"))
        assertNull(decodeStorageIsland("""{"status": null}"""))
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
