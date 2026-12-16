package com.bringyour.network.ui.settings.approvals

import com.bringyour.network.ui.account.team.TeamSafetyNumberSettings
import com.bringyour.network.ui.account.team.isTeamMemberId
import com.bringyour.network.ui.account.team.teamSafetyNumber
import java.util.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A null authority list is unavailable. Record is unavailable in this native review. */
internal data class PendingApprovalInventory(
    val authority: List<PendingApproval>?,
    val directory: DirectoryCoverage,
)

internal enum class DirectoryCoverage { Unavailable, NotApplicable }

@Serializable
private data class PendingReviewWire(val authority: PendingGroup, val record: PendingGroup, val directory: PendingGroup)

@Serializable
private data class PendingGroup(val status: String, val items: List<AuthorityCard>)

@Serializable
private data class AuthorityCard(
    @SerialName("approval_id") val id: String,
    val kind: String,
    @SerialName("sidecar_id") val device: String? = null,
    @SerialName("member_id") val member: String? = null,
    @SerialName("proposal_id") val proposal: String? = null,
    val position: ULong = 0u,
    @SerialName("raised_millis") val raisedMillis: Long = 0,
    @SerialName("safety_number") val safetyNumber: String = "",
    val decisions: List<String>,
    @SerialName("details_status") val detailsStatus: String? = null,
) {
    fun snapshot(): PendingApproval {
        require(isTeamMemberId(id) && kind.isNotBlank())
        require(device == null || isTeamMemberId(device))
        require(member == null || isTeamMemberId(member))
        require(detailsStatus == null || detailsStatus == "unavailable")
        val proposalHex = proposal?.let { value ->
            val bytes = Base64.getDecoder().decode(value)
            require(bytes.size == 32)
            bytes.joinToString("") { "%02x".format(it) }
        }
        return PendingApproval(
            id = id, kind = kind, device = device, member = member, position = position, raisedMillis = raisedMillis,
            proposal = proposalHex, number = teamSafetyNumber(safetyNumber, TeamSafetyNumberSettings.default()),
            offered = decisions, detailsUnavailable = detailsStatus == "unavailable",
            action = "", template = false, uses = 0, channel = "", text = "", refusal = "", calendar = null,
        )
    }
}

internal fun pendingApprovalInventory(json: String): PendingApprovalInventory {
    val wire = Json.decodeFromString<PendingReviewWire>(json)
    require(wire.record.status == "unavailable" && wire.record.items.isEmpty())
    require(wire.directory.items.isEmpty())
    val directory = when (wire.directory.status) {
        "unavailable" -> DirectoryCoverage.Unavailable
        "not_applicable" -> DirectoryCoverage.NotApplicable
        else -> error("Unknown directory coverage")
    }
    val authority = when (wire.authority.status) {
        "complete" -> wire.authority.items.map { it.snapshot() }.also { rows ->
            require(rows.distinctBy { it.id }.size == rows.size)
        }
        "unavailable" -> {
            require(wire.authority.items.isEmpty())
            null
        }
        else -> error("Unknown authority coverage")
    }
    return PendingApprovalInventory(authority, directory)
}
