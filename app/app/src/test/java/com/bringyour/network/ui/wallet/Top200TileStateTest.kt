package com.bringyour.network.ui.wallet

import com.bringyour.network.ui.leaderboard.ProtocolFleet
import com.bringyour.network.ui.leaderboard.ProtocolLabel
import com.bringyour.network.ui.leaderboard.ProtocolMe
import com.bringyour.network.ui.leaderboard.ProtocolNotMeasurableReason
import com.bringyour.network.ui.leaderboard.ProtocolRow
import com.bringyour.network.ui.leaderboard.ProtocolSnapshot
import com.bringyour.network.ui.leaderboard.ProtocolSpotStart
import com.bringyour.network.ui.leaderboard.ProtocolTile
import com.bringyour.network.ui.leaderboard.ProtocolTopMe
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The Earnings page's Top 200 tile from GET /sn/top/me (apple/LEADERTOP.md
 * §8): which tile, what it offers and whether the network is close to the
 * line are the sdk's (SnTopTile, with its rules tested in the sdk; owner,
 * 2026-12-08: "Fix now, through the SDK"), and the tile draws them with the
 * row's position, margin, label and fleets. Plain JVM: the sdk's kinds and
 * actions are its constants, which load nothing.
 */
class Top200TileStateTest {

    private val snapshot = ProtocolSnapshot(
        id = "snap-1",
        tempoIndex = 7,
        computedAtMillis = null,
        totalRanked = 41_230,
        headSeats = 200,
        claimedFleets = 3,
        openSeats = 197,
        projectedCutoff = 41.2,
        bindingOpen = false,
        stale = false,
    )

    private fun fleet(uid: Long) = ProtocolFleet(
        uid = uid,
        generation = 2,
        validToEpoch = 16,
        replicaScore = 41.9,
        validatorScore = null,
        validatorRank = null,
        validatorRankOf = null,
        selected = null,
        incentive = null,
        incentiveStale = false,
    )

    private fun tile(kind: String, action: String, closeToLine: Boolean = false, demotionWarning: Boolean = false) =
        ProtocolTile(kind = kind, action = action, closeToLine = closeToLine, demotionWarning = demotionWarning)

    private fun answer(
        position: Long,
        tile: ProtocolTile?,
        label: ProtocolLabel? = ProtocolLabel.ESTIMATE,
        fleets: List<ProtocolFleet> = listOf(),
        claimPrompt: Boolean = false,
        start: ProtocolSpotStart? = null,
    ) = ProtocolTopMe(
        snapshot = snapshot,
        me = ProtocolMe(
            row = ProtocolRow(
                position = position,
                name = "",
                tag = "",
                projectedScore = 52.4,
                margin = (200.0 - position) / 200.0,
                trend = 0,
                label = label,
                measurable = true,
                claimPrompt = claimPrompt,
                isMe = true,
                fleets = fleets,
                start = start,
            ),
            soloScore = 61.0,
            distinctPrefixes = 58,
            sharedPrefixes = 4,
            sharedWithUnits = 3,
            notMeasurableReason = ProtocolNotMeasurableReason.NONE,
            history = listOf(),
        ),
        tile = tile,
    )

    @Test
    fun noStandingOrNoTileShowsNone() {
        // /sn/top/me answering 404 or failing leaves the standing unread
        assertEquals(Top200TileState.Hidden, top200TileState(null))
        assertEquals(Top200TileState.Hidden, top200TileState(ProtocolTopMe(snapshot = null, me = null)))
        assertEquals(Top200TileState.Hidden, top200TileState(answer(143, tile = null)))
        assertEquals(
            Top200TileState.Hidden,
            top200TileState(answer(143, tile = tile(Sdk.SnTopTileKindNone, Sdk.SnTopTileActionNone), claimPrompt = true)),
        )
    }

    @Test
    fun aClaimTileWithBindingClosedIsTheOpensSoonTile() {
        assertEquals(
            Top200TileState.Projected(position = 143, margin = 0.285, label = ProtocolLabel.ESTIMATE, bindingOpen = false, borderline = false),
            top200TileState(answer(143, tile = tile(Sdk.SnTopTileKindClaim, Sdk.SnTopTileActionClaimingSoon), claimPrompt = true)),
        )
    }

    @Test
    fun aClaimTileWithBindingOpenIsTheClaimFlowWithTheSdksCloseToTheLine() {
        assertEquals(
            Top200TileState.Projected(position = 196, margin = 0.02, label = ProtocolLabel.ESTIMATE, bindingOpen = true, borderline = true),
            top200TileState(answer(196, tile = tile(Sdk.SnTopTileKindClaim, Sdk.SnTopTileActionClaim, closeToLine = true), claimPrompt = true)),
        )
    }

    @Test
    fun aClaimedTileShowsItsFleetsByUid() {
        assertEquals(
            Top200TileState.Claimed(
                position = 230,
                margin = -0.15,
                label = ProtocolLabel.UNLIKELY,
                fleets = listOf(fleet(81), fleet(212)),
                bindingOpen = false,
                nearLine = false,
            ),
            top200TileState(
                answer(230, tile = tile(Sdk.SnTopTileKindClaimed, Sdk.SnTopTileActionNone), label = ProtocolLabel.UNLIKELY, fleets = listOf(fleet(212), fleet(81))),
            ),
        )
        // the spot at risk, as the sdk says: the warning; binding open: Sign fleet binding
        val near = top200TileState(
            answer(205, tile = tile(Sdk.SnTopTileKindClaimed, Sdk.SnTopTileActionSign, closeToLine = true, demotionWarning = true), fleets = listOf(fleet(81))),
        )
        assertEquals(true, (near as Top200TileState.Claimed).nearLine)
        assertEquals(true, near.bindingOpen)
        // far below the line, not close to it: the sdk warns (owner, 2026-12-08:
        // "Show the warning"), and the tile draws its word, not closeness
        val below = top200TileState(
            answer(320, tile = tile(Sdk.SnTopTileKindClaimed, Sdk.SnTopTileActionNone, demotionWarning = true), label = ProtocolLabel.UNLIKELY, fleets = listOf(fleet(81))),
        )
        assertEquals(true, (below as Top200TileState.Claimed).nearLine)
        // close to the line without the sdk's warning: none
        val unwarned = top200TileState(
            answer(205, tile = tile(Sdk.SnTopTileKindClaimed, Sdk.SnTopTileActionNone, closeToLine = true), fleets = listOf(fleet(81))),
        )
        assertEquals(false, (unwarned as Top200TileState.Claimed).nearLine)
    }

    @Test
    fun aSpotThatHasNotStartedSaysWhenRankedOrNot() {
        // the server ends the claim prompt once a binding is on record, so the tile was gone,
        // and with it the claim it shows, from then until the spot's first epoch
        val start = ProtocolSpotStart(textId = Sdk.SnTopStartsTextDated, epoch = 13, startMillis = 1_798_828_800_000)
        val ranked = top200TileState(
            answer(143, tile = tile(Sdk.SnTopTileKindStarts, Sdk.SnTopTileActionSign), start = start),
        )
        assertEquals(
            Top200TileState.Starts(position = 143, margin = 0.285, label = ProtocolLabel.ESTIMATE, start = start, bindingOpen = true),
            ranked,
        )
        val unranked = top200TileState(
            answer(0, tile = tile(Sdk.SnTopTileKindStarts, Sdk.SnTopTileActionNone), label = ProtocolLabel.NOT_MEASURABLE, start = start),
        )
        assertEquals(0L, (unranked as Top200TileState.Starts).position)
        assertEquals(false, unranked.bindingOpen)
        // the network's own claim is read beside it: it can have more devices to bind
        assertEquals(true, top200TileShowsSpot(ranked))
        assertEquals(true, top200TileShowsSpot(unranked))
    }

    @Test
    fun theTileIsTheSdksWhateverTheRowSays() {
        // the sdk puts a row with both the claim prompt and fleets on the claim flow; the app
        // draws the sdk's kind and never decides one from the row
        val prompted = top200TileState(
            answer(150, tile = tile(Sdk.SnTopTileKindClaim, Sdk.SnTopTileActionClaim), fleets = listOf(fleet(81)), claimPrompt = true),
        )
        assertEquals(150L, (prompted as Top200TileState.Projected).position)
        val claimed = top200TileState(answer(150, tile = tile(Sdk.SnTopTileKindClaimed, Sdk.SnTopTileActionNone), claimPrompt = true))
        assertEquals(150L, (claimed as Top200TileState.Claimed).position)
    }
}
