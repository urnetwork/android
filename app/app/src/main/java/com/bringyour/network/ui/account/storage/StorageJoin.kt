package com.bringyour.network.ui.account.storage

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.account.team.TeamSafetyNumberSettings
import com.bringyour.network.ui.account.team.teamSafetyNumber
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.theme.TextMuted
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One store of the network this phone found, as GetStoreJoin reports it. */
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
internal fun StorageJoinCard(
    join: StorageJoin,
    candidate: StorageJoinCandidate,
    enabled: Boolean,
    judge: (StorageJoinCandidate, Boolean) -> Unit,
) {
    StorageCard {
        Text(
            stringResource(R.string.storage_join_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            if (candidate.hosted) {
                stringResource(R.string.storage_join_hosted)
            } else {
                stringResource(R.string.storage_join_on, pairingName("", candidate.holderId))
            },
        )
        val approve = stringResource(R.string.storage_join_approve, storageWrap()("ur approve device " + join.sidecarId))
        when {
            candidate.declined -> StorageJoinState(stringResource(R.string.storage_join_declined))
            candidate.confirmed -> {
                StorageJoinState(stringResource(R.string.storage_join_waiting))
                if (!candidate.admitted) Text(approve, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            candidate.comparable -> {
                Text(stringResource(R.string.storage_join_line), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                Text(approve)
                Text(
                    candidate.number.orEmpty(),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        textDirection = TextDirection.Ltr,
                    ),
                )
                Button(
                    onClick = { judge(candidate, true) },
                    modifier = Modifier.fillMaxWidth().focusRing(shape = CircleShape),
                    enabled = enabled,
                ) { Text(stringResource(R.string.storage_pair_match)) }
                OutlinedButton(
                    onClick = { judge(candidate, false) },
                    modifier = Modifier.fillMaxWidth().focusRing(shape = CircleShape),
                    enabled = enabled,
                ) { Text(stringResource(R.string.storage_pair_mismatch)) }
            }
            else -> StorageJoinState(candidate.refused)
        }
    }
}

@Composable
private fun StorageJoinState(words: String) {
    Text(words, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}
