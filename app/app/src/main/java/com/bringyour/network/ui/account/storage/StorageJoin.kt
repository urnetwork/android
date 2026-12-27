package com.bringyour.network.ui.account.storage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.account.team.TeamSafetyNumberSettings
import com.bringyour.network.ui.account.team.teamSafetyNumber
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageName
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One store of the network this phone found, as GetStoreJoin reports it. */
@Immutable
internal data class StorageJoinCandidate(
    // the device that holds it, or the one that moved to the hosted storage first
    val holderId: String,
    // the 60 digits the person compares; "" until the store's log verified
    val safetyNumber: String,
    val confirmed: Boolean,
    // the person declined it, or the numbers differed
    val declined: Boolean,
    val admitted: Boolean,
    val hosted: Boolean,
    // why it was refused, as the core wrote it
    val refused: String,
) {
    // the number in its printed groups, null for one that is none
    val number: String? get() = teamSafetyNumber(safetyNumber, TeamSafetyNumberSettings.default())

    val comparable: Boolean get() = holderId.isNotBlank() && !confirmed && !declined && number != null
}

/** This phone's join of another store of its network (ST7's first step; DESIGN 7.9's D-TEAM-37). */
@Immutable
internal data class StorageJoin(
    // this phone, whose id the other device approves
    val sidecarId: String,
    val joined: Boolean,
    val candidates: List<StorageJoinCandidate>,
) {
    // what the screen says something of: a store not read yet, for one, says nothing
    val shown: List<StorageJoinCandidate>
        get() = if (joined) listOf() else candidates.filter { it.comparable || it.confirmed || it.declined || it.refused.isNotEmpty() }
}

@Serializable
private class StorageJoinWire(
    @SerialName("sidecar_id") val sidecarId: String = "",
    val joined: String? = null,
    val candidates: List<StorageJoinCandidateWire>? = null,
)

@Serializable
private class StorageJoinCandidateWire(
    val holder: String = "",
    @SerialName("safety_number") val safetyNumber: String = "",
    val confirmed: Boolean = false,
    val declined: Boolean = false,
    val admitted: Boolean = false,
    val refused: String = "",
    val hosted: Boolean = false,
)

/** GetStoreJoin's value; null for one that does not decode. */
internal fun decodeStorageJoin(json: String): StorageJoin? =
    runCatching { SidecarJson.decodeFromString<StorageJoinWire>(json) }.getOrNull()?.let { wire ->
        StorageJoin(
            sidecarId = wire.sidecarId,
            joined = wire.joined != null,
            candidates = wire.candidates.orEmpty().map {
                StorageJoinCandidate(it.holder, it.safetyNumber, it.confirmed, it.declined, it.admitted, it.hosted, it.refused)
            },
        )
    }

/** A store this phone may join: the number to compare with a device of that store, then the wait for it. */
@Composable
internal fun StorageJoinPart(
    join: StorageJoin,
    candidate: StorageJoinCandidate,
    // the person's word is on its way
    sending: Boolean,
    onJudge: (StorageJoinCandidate, Boolean) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
    KitSectionTitle(stringResource(R.string.storage_join_title))
    KitNote(
        if (candidate.hosted) {
            stringResource(R.string.storage_join_hosted)
        } else {
            // the sdk names a store's holder by its id alone
            stringResource(R.string.storage_join_on, pageName(stringResource(R.string.device) + " " + candidate.holderId.takeLast(6)))
        },
    )
    val approve = stringResource(R.string.storage_join_approve, pageName("ur approve device " + join.sidecarId))
    when {
        candidate.declined -> KitMessage(stringResource(R.string.storage_join_declined), inCard = true)
        candidate.confirmed -> {
            KitMessage(stringResource(R.string.storage_join_waiting), inCard = true)
            if (!candidate.admitted) KitNote(approve)
        }
        candidate.comparable -> {
            KitNote(stringResource(R.string.storage_join_line))
            KitNote(approve)
            KitCode(candidate.number.orEmpty())
            KitButtonPair(
                secondary = {
                    KitButton(
                        KitAction(stringResource(R.string.storage_pair_mismatch), enabled = !sending) { onJudge(candidate, false) },
                        KitWeight.Secondary,
                        fill = true,
                    )
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.storage_pair_match), enabled = !sending) { onJudge(candidate, true) },
                        KitWeight.Primary,
                        fill = true,
                        busy = sending,
                    )
                },
            )
        }
        else -> KitMessage(candidate.refused, inCard = true)
    }
}
