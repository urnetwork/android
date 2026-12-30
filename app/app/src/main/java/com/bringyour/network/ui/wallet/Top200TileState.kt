package com.bringyour.network.ui.wallet

import com.bringyour.network.R
import com.bringyour.network.ui.leaderboard.ProtocolFleet
import com.bringyour.network.ui.leaderboard.ProtocolLabel
import com.bringyour.network.ui.leaderboard.ProtocolSpotStart
import com.bringyour.network.ui.leaderboard.ProtocolText
import com.bringyour.network.ui.leaderboard.ProtocolTopMe
import com.bringyour.sdk.Sdk

/**
 * The Earnings page's Top 200 tile (apple/LEADERTOP.md §8), read from
 * GET /sn/top/me so it shows the same projected position, margin and label as
 * the leaderboard's Protocol tab. Plain data, for the JVM tests.
 */
sealed interface Top200TileState {
    // no tile: no standing yet, or the network is neither claimed nor
    // projected inside the head seats
    data object Hidden : Top200TileState

    /**
     * Asked to claim (the server's claim_prompt: measurable, inside the head
     * seats, not claimed). With
     * binding open the existing claim flow (Claim your spot, Sign fleet
     * binding); while it is closed the "Claiming opens soon" note instead,
     * and Sign fleet binding stays hidden (Q16).
     */
    data class Projected(
        val position: Long,
        val margin: Double,
        val label: ProtocolLabel?,
        val bindingOpen: Boolean,
        // close to the line, the sdk's rule (SnTopTile.closeToLine): the "close to
        // the line" warning
        val borderline: Boolean,
    ) : Top200TileState

    /**
     * The network claimed a spot that hasn't started (SnTopTileKindStarts), and
     * may have no rank yet: when it starts, and Sign fleet binding while binding
     * is open. The claim beside it can have more devices to bind until then.
     */
    data class Starts(
        // 0 without a rank
        val position: Long,
        val margin: Double,
        val label: ProtocolLabel?,
        val start: ProtocolSpotStart,
        val bindingOpen: Boolean,
    ) : Top200TileState

    /**
     * The network holds head spots: its fleets' UIDs, the validator's rank
     * and selection, as in the leaderboard's detail sheet.
     */
    data class Claimed(
        val position: Long,
        val margin: Double,
        val label: ProtocolLabel?,
        // by UID
        val fleets: List<ProtocolFleet>,
        // Sign fleet binding renews and extends the fleet, once binding is open
        val bindingOpen: Boolean,
        // the spot is at risk, the sdk's word (SnTopTile.demotionWarning): close to
        // the line, or 20% or more below it
        val nearLine: Boolean,
    ) : Top200TileState
}

/**
 * The tile for an answer of /sn/top/me; null (not read yet, or failed) shows
 * none. Which tile, what it offers and whether the network is close to the
 * line are the sdk's (SnTopTile; owner, 2026-12-08: "Fix now, through the
 * SDK"): a row the server prompts to claim is the claim flow whatever fleets it
 * lists, one with fleets is claimed, and an unranked one has none, unless its
 * claimed spot hasn't started.
 */
fun top200TileState(answer: ProtocolTopMe?): Top200TileState {
    val me = answer?.me ?: return Top200TileState.Hidden
    val tile = answer.tile ?: return Top200TileState.Hidden
    val row = me.row
    return when (tile.kind) {
        Sdk.SnTopTileKindClaimed -> Top200TileState.Claimed(
            position = row.position,
            margin = row.margin,
            label = row.label,
            fleets = row.fleets.sortedBy { it.uid },
            bindingOpen = tile.action == Sdk.SnTopTileActionSign,
            nearLine = tile.demotionWarning,
        )
        Sdk.SnTopTileKindClaim -> Top200TileState.Projected(
            position = row.position,
            margin = row.margin,
            label = row.label,
            bindingOpen = tile.action == Sdk.SnTopTileActionClaim,
            borderline = tile.closeToLine,
        )
        Sdk.SnTopTileKindStarts -> row.start?.let { start ->
            Top200TileState.Starts(
                position = row.position,
                margin = row.margin,
                label = row.label,
                start = start,
                bindingOpen = tile.action == Sdk.SnTopTileActionSign,
            )
        } ?: Top200TileState.Hidden
        else -> Top200TileState.Hidden
    }
}

/** The tile offers a claim or shows a claimed spot, so the sdk's claim is read beside it. */
fun top200TileShowsSpot(state: Top200TileState): Boolean = when (state) {
    is Top200TileState.Projected -> state.bindingOpen
    is Top200TileState.Starts -> true
    is Top200TileState.Claimed -> true
    Top200TileState.Hidden -> false
}

/** "projected · +12%": the tile's line beside the position, the margin to the Top 200 line with its sign. */
fun top200ProjectedText(margin: Double, text: ProtocolText): String =
    text.string(R.string.earnings_top200_projected, text.signedPercent(margin))
