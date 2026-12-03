package com.bringyour.network.ui.account

import com.bringyour.network.ui.leaderboard.ProtocolLabel
import com.bringyour.network.ui.leaderboard.ProtocolMe
import com.bringyour.network.ui.leaderboard.ProtocolNotMeasurableReason
import com.bringyour.network.ui.leaderboard.ProtocolRow
import com.bringyour.network.ui.leaderboard.ProtocolSnapshot
import com.bringyour.network.ui.leaderboard.ProtocolTopClient
import com.bringyour.network.ui.leaderboard.ProtocolTopMe
import com.bringyour.network.ui.leaderboard.ProtocolTopPage
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Account's Leaderboard row's projected rank in the five-tab shell (A1) over
 * a fake client: when the row reads the standing, what it shows for each
 * answer, the placeholder only before an account's first answer, failures,
 * account changes and the close.
 *
 * Each read waits until the test answers it, as the sdk answers on its own
 * thread, and each answer is posted, as the view model posts it to the main
 * thread; the tests run the posted work explicitly, with no time or threads.
 */
class AccountLeaderboardRankModelTest {

    private val events = mutableListOf<String>()
    private val posted = ArrayDeque<() -> Unit>()

    /** One account's device api, named for the events; only the standing is read. */
    private inner class FakeClient(
        val name: String,
        override val signedIn: Boolean = true,
    ) : ProtocolTopClient {
        val mes = ArrayDeque<(Result<ProtocolTopMe>) -> Unit>()

        override fun top(limit: Int, cursor: String, snapshotId: String, done: (Result<ProtocolTopPage>) -> Unit) {
            events.add("$name:top")
        }

        override fun me(done: (Result<ProtocolTopMe>) -> Unit) {
            events.add("$name:me")
            mes.addLast(done)
        }

        override fun namePublic(done: (Result<Boolean>) -> Unit) {
            events.add("$name:namePublic")
        }

        override fun setNamePublic(public: Boolean, done: (Result<Unit>) -> Unit) {
            events.add("$name:setNamePublic")
        }

        // the sdk's answers, on an sdk thread, oldest read first
        fun answerPosition(position: Long) =
            mes.removeFirst()(Result.success(ProtocolTopMe(snapshot = snapshot(), me = me(position))))

        fun answerNoRow() = mes.removeFirst()(Result.success(ProtocolTopMe(snapshot = snapshot(), me = null)))

        fun fail() = mes.removeFirst()(Result.failure(IOException("offline")))
    }

    private fun model() = AccountLeaderboardRankModel(post = { posted.addLast(it) })

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    private fun snapshot() = ProtocolSnapshot(
        id = "snap-1",
        tempoIndex = 7,
        computedAtMillis = 1_799_000_000_000L,
        totalRanked = 1_000,
        headSeats = 200,
        claimedFleets = 3,
        openSeats = 197,
        projectedCutoff = 41.2,
        bindingOpen = false,
        stale = false,
    )

    private fun me(position: Long) = ProtocolMe(
        row = ProtocolRow(
            position = position,
            name = "",
            tag = "",
            projectedScore = 12.5,
            margin = 0.32,
            trend = 9,
            label = ProtocolLabel.ESTIMATE,
            measurable = true,
            claimPrompt = false,
            isMe = true,
            fleets = listOf(),
        ),
        soloScore = 21.4,
        distinctPrefixes = 12,
        sharedPrefixes = 2,
        sharedWithUnits = 1,
        notMeasurableReason = ProtocolNotMeasurableReason.NONE,
        history = listOf(),
    )

    @Test
    fun nothingIsReadUntilTheRowShows() {
        val model = model()
        val client = FakeClient("a")
        model.setClient(client)
        assertEquals(listOf<String>(), events)
        assertEquals(LeaderboardRowRank.None, model.rank.value)

        model.setShown(true)
        assertEquals(listOf("a:me"), events)
        // the placeholder while the first read is on its way
        assertEquals(LeaderboardRowRank.Loading, model.rank.value)
        client.answerPosition(173)
        // still the sdk's thread: nothing applies until posted
        assertEquals(LeaderboardRowRank.Loading, model.rank.value)
        runPosted()
        assertEquals(LeaderboardRowRank.Projected(173), model.rank.value)
    }

    @Test
    fun aRowThatShowedBeforeTheDeviceReadsWhenItArrives() {
        val model = model()
        model.setShown(true)
        // no device yet: nothing to read, no placeholder that can never resolve
        assertEquals(LeaderboardRowRank.None, model.rank.value)
        val client = FakeClient("a")
        model.setClient(client)
        assertEquals(listOf("a:me"), events)
        assertEquals(LeaderboardRowRank.Loading, model.rank.value)
        client.answerPosition(41_230)
        runPosted()
        assertEquals(LeaderboardRowRank.Projected(41_230), model.rank.value)
    }

    @Test
    fun aNetworkWithoutARankShowsNoValue() {
        val model = model()
        val client = FakeClient("a")
        model.setClient(client)
        model.setShown(true)
        // the server answers position 0 for a network without a rank
        client.answerPosition(0)
        runPosted()
        assertEquals(LeaderboardRowRank.None, model.rank.value)

        // and no board row at all reads the same
        model.setShown(false)
        model.setShown(true)
        // an answer has landed for this account: no placeholder again
        assertEquals(LeaderboardRowRank.None, model.rank.value)
        client.answerNoRow()
        runPosted()
        assertEquals(LeaderboardRowRank.None, model.rank.value)
    }

    @Test
    fun aFailedFirstReadShowsNoValueAndTheNextAppearanceReadsAgain() {
        val model = model()
        val client = FakeClient("a")
        model.setClient(client)
        model.setShown(true)
        client.fail()
        runPosted()
        // never a placeholder left shimmering, never a made-up rank
        assertEquals(LeaderboardRowRank.None, model.rank.value)

        model.setShown(false)
        model.setShown(true)
        assertEquals(listOf("a:me", "a:me"), events)
        // no answer yet for this account: the placeholder again
        assertEquals(LeaderboardRowRank.Loading, model.rank.value)
        client.answerPosition(9)
        runPosted()
        assertEquals(LeaderboardRowRank.Projected(9), model.rank.value)
    }

    @Test
    fun eachAppearanceReadsAgainAndKeepsTheRankShownUntilTheAnswer() {
        val model = model()
        val client = FakeClient("a")
        model.setClient(client)
        model.setShown(true)
        client.answerPosition(173)
        runPosted()

        // the row leaves (another tab, the background) and comes back
        model.setShown(false)
        assertEquals(listOf("a:me"), events)
        model.setShown(true)
        assertEquals(listOf("a:me", "a:me"), events)
        assertEquals(LeaderboardRowRank.Projected(173), model.rank.value)
        client.answerPosition(164)
        runPosted()
        assertEquals(LeaderboardRowRank.Projected(164), model.rank.value)

        // a failed read keeps the rank it would have replaced
        model.setShown(false)
        model.setShown(true)
        client.fail()
        runPosted()
        assertEquals(LeaderboardRowRank.Projected(164), model.rank.value)

        // a network that lost its rank shows none
        model.setShown(false)
        model.setShown(true)
        client.answerPosition(0)
        runPosted()
        assertEquals(LeaderboardRowRank.None, model.rank.value)
    }

    @Test
    fun aReadOnItsWayServesTheNextAppearance() {
        val model = model()
        val client = FakeClient("a")
        model.setClient(client)
        model.setShown(true)
        model.setShown(false)
        model.setShown(true)
        // one read, not two
        assertEquals(listOf("a:me"), events)
        client.answerPosition(173)
        runPosted()
        assertEquals(LeaderboardRowRank.Projected(173), model.rank.value)
        assertTrue(client.mes.isEmpty())
        // shown again once it landed: another read
        model.setShown(false)
        model.setShown(true)
        assertEquals(listOf("a:me", "a:me"), events)
    }

    @Test
    fun anotherAccountClearsTheRankAndDropsTheFormerAnswer() {
        val model = model()
        val first = FakeClient("a")
        model.setClient(first)
        model.setShown(true)
        first.answerPosition(173)
        runPosted()
        model.setShown(false)
        model.setShown(true)

        // an account switch while the former account's read is on its way
        val second = FakeClient("b")
        model.setClient(second)
        assertEquals(listOf("a:me", "a:me", "b:me"), events)
        // the former account's rank is gone at once, and the new account's
        // first read shows the placeholder
        assertEquals(LeaderboardRowRank.Loading, model.rank.value)
        first.answerPosition(1)
        runPosted()
        assertEquals(LeaderboardRowRank.Loading, model.rank.value)
        second.answerPosition(642)
        runPosted()
        assertEquals(LeaderboardRowRank.Projected(642), model.rank.value)

        // a sign out: no device, no rank, nothing read
        model.setClient(null)
        assertEquals(LeaderboardRowRank.None, model.rank.value)
        model.setShown(false)
        model.setShown(true)
        assertEquals(listOf("a:me", "a:me", "b:me"), events)
        assertEquals(LeaderboardRowRank.None, model.rank.value)
    }

    @Test
    fun aClientWithoutTheNetworksAuthReadsNothing() {
        val model = model()
        model.setClient(FakeClient("guest", signedIn = false))
        model.setShown(true)
        assertEquals(listOf<String>(), events)
        assertEquals(LeaderboardRowRank.None, model.rank.value)
    }

    @Test
    fun theSameClientAgainChangesNothing() {
        val model = model()
        val client = FakeClient("a")
        model.setClient(client)
        model.setShown(true)
        client.answerPosition(173)
        runPosted()
        // the device listener delivers the same device again
        model.setClient(client)
        assertEquals(listOf("a:me"), events)
        assertEquals(LeaderboardRowRank.Projected(173), model.rank.value)
    }

    @Test
    fun nothingUpdatesAfterTheClose() {
        val model = model()
        val client = FakeClient("a")
        model.setClient(client)
        model.setShown(true)
        model.close()
        assertEquals(LeaderboardRowRank.None, model.rank.value)
        client.answerPosition(173)
        runPosted()
        assertEquals(LeaderboardRowRank.None, model.rank.value)
        model.setShown(false)
        model.setShown(true)
        model.setClient(FakeClient("b"))
        assertEquals(listOf("a:me"), events)
        assertEquals(LeaderboardRowRank.None, model.rank.value)
    }

    @Test
    fun theRowsRankIsAPositionFromOne() {
        assertEquals(
            LeaderboardRowRank.Projected(1),
            leaderboardRowRankOf(ProtocolTopMe(snapshot = snapshot(), me = me(1))),
        )
        assertEquals(LeaderboardRowRank.None, leaderboardRowRankOf(ProtocolTopMe(snapshot = snapshot(), me = me(0))))
        assertEquals(LeaderboardRowRank.None, leaderboardRowRankOf(ProtocolTopMe(snapshot = snapshot(), me = me(-1))))
        assertEquals(LeaderboardRowRank.None, leaderboardRowRankOf(ProtocolTopMe(snapshot = null, me = null)))
    }
}
