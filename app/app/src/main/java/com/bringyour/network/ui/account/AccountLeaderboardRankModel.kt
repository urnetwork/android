package com.bringyour.network.ui.account

import com.bringyour.network.ui.leaderboard.ProtocolTopClient
import com.bringyour.network.ui.leaderboard.ProtocolTopMe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What Account's Leaderboard row shows beside its title in the five-tab
 * shell (DESIGN-UI.md A1, "Leaderboard (the projected rank)"): the network's
 * position on the Protocol board, "#173 projected", as the board's own card
 * shows it. Nothing that looks like a rank ever stands in for one.
 */
sealed interface LeaderboardRowRank {
    // no value: no device, a network the board does not rank, or a read
    // that failed before any answer
    data object None : LeaderboardRowRank

    // the first read on this account is on its way: a placeholder the size
    // of a rank (mmm/DESIGNSTYLE.md "Placeholders, not pop-in")
    data object Loading : LeaderboardRowRank

    // the projected position, from 1
    data class Projected(val position: Long) : LeaderboardRowRank
}

/**
 * The row's rank for an answer of GET /sn/top/me: a position only from 1,
 * since the server answers 0 for a network without one, as the Protocol card
 * reads it (protocolCard).
 */
fun leaderboardRowRankOf(answer: ProtocolTopMe): LeaderboardRowRank {
    val position = answer.me?.row?.position ?: 0L
    return if (0L < position) LeaderboardRowRank.Projected(position) else LeaderboardRowRank.None
}

/**
 * The Leaderboard row's rank, read with the app's existing call for the
 * caller's standing (sdk SnTopMe, GET /sn/top/me, through the Protocol tab's
 * [ProtocolTopClient]). Main-thread confined; AccountLeaderboardRankViewModel
 * binds it to the device and the row.
 *
 * Each appearance of the row reads the standing again, so a person coming
 * back to Account sees the board's newest snapshot; a read already on its
 * way serves the appearance instead of a second one. The placeholder shows
 * only until the first answer for an account: after that a read keeps the
 * rank shown until its answer replaces it, and a failed read keeps it too.
 * Another account (a switch, a sign out) clears the rank, and an answer
 * asked of the former one is dropped, as is anything after the close.
 *
 * Answers arrive on sdk threads. [post] hands each to the main thread.
 */
internal class AccountLeaderboardRankModel(
    private val post: (() -> Unit) -> Unit,
) {
    private val rankState = MutableStateFlow<LeaderboardRowRank>(LeaderboardRowRank.None)

    val rank: StateFlow<LeaderboardRowRank> = rankState.asStateFlow()

    private var client: ProtocolTopClient? = null

    // changes with the client and at the close: an answer asked for before is dropped
    private var generation = 0L

    // a read of this client is on its way
    private var reading = false

    // an answer for this client has landed, the network ranked or not
    private var answered = false

    private var shown = false
    private var closed = false

    /** The account's api the read goes to; null without a device. */
    fun setClient(nextClient: ProtocolTopClient?) {
        if (closed || client === nextClient) {
            return
        }
        client = nextClient
        generation++
        reading = false
        answered = false
        // the former account's rank goes with it
        rankState.value = LeaderboardRowRank.None
        if (shown) {
            read()
        }
    }

    /** Whether the row shows; each appearance reads the standing again. */
    fun setShown(nextShown: Boolean) {
        if (closed) {
            return
        }
        val appeared = nextShown && !shown
        shown = nextShown
        if (appeared) {
            read()
        }
    }

    /** The row's owner is gone: nothing updates after. */
    fun close() {
        if (closed) {
            return
        }
        closed = true
        generation++
        client = null
        shown = false
        reading = false
        rankState.value = LeaderboardRowRank.None
    }

    private fun read() {
        val opened = client ?: return
        // the standing needs the network's auth
        if (!opened.signedIn || reading) {
            return
        }
        val requestGeneration = generation
        reading = true
        if (!answered) {
            rankState.value = LeaderboardRowRank.Loading
        }
        opened.me { result ->
            post {
                if (generation != requestGeneration) {
                    return@post
                }
                reading = false
                val answer = result.getOrNull()
                if (answer != null) {
                    answered = true
                    rankState.value = leaderboardRowRankOf(answer)
                } else if (!answered) {
                    // no answer yet to keep: no value, never a stuck placeholder
                    rankState.value = LeaderboardRowRank.None
                }
            }
        }
    }
}
