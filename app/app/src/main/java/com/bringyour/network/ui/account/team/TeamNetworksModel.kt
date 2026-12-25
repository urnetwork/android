package com.bringyour.network.ui.account.team

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * The networks one person signs in to: joining a Team by the invite they were
 * sent, and opening another of their networks on this device (DESIGN.md 7.5's
 * Invitations, DESIGN-UI.md A3's switcher). A person joins with the sign-in
 * they have. The sdk keeps the invite until the Team's own Sidecar enrolls on
 * this device, which joins by it, so nothing here holds one. Opening a network
 * signs this device out of the present one.
 */

/** Why an invite did not join. */
internal enum class TeamJoinProblem {
    /** The text is not a whole invite. */
    Malformed,

    /** This device is in that Team. */
    Here,

    /** The Team took the person in, and this device could not keep the invite its enrollment joins by. */
    NotKept,

    /** The server refused it, or no answer came. */
    Failed,
}

internal sealed interface TeamJoinState {
    /** The person gives an invite. [problem] is why the last one did not join, [message] the refusal's own words. */
    data class Invite(val problem: TeamJoinProblem? = null, val message: String? = null) : TeamJoinState

    data object Joining : TeamJoinState

    /** The person is in the Team. [role] is null where they were before, or for a role this app does not know. */
    data class Joined(val networkId: String, val role: TeamPeopleRole?, val waitingForSeat: Boolean) : TeamJoinState
}

/** One of the person's networks. */
internal data class TeamNetwork(
    val id: String,
    val name: String,
    val role: TeamPeopleRole?,
    val team: Boolean,
    // the one this device is signed in to
    val here: Boolean,
)

/** A network that did not open. */
internal data class TeamOpenFailure(val networkId: String, val problem: TeamOpenProblem, val message: String? = null)

internal enum class TeamOpenProblem {
    /** The present account's recovery phrase was never saved, and the switch signs this device out of it. */
    PhraseUnsaved,
    Failed,
}

internal data class TeamNetworksUi(
    val join: TeamJoinState = TeamJoinState.Invite(),
    // null until they are read
    val networks: List<TeamNetwork>? = null,
    val more: Boolean = false,
    val listFailed: Boolean = false,
    // the network being opened
    val opening: String? = null,
    val openFailure: TeamOpenFailure? = null,
) {
    val busy: Boolean get() = opening != null || join == TeamJoinState.Joining
}

/** The sdk's calls for one sign-in, and the app's own switch. */
internal interface TeamNetworksController {
    /** Still the visible page of the sign-in it was made for. */
    val current: Boolean

    /** The network this device is signed in to. */
    val networkId: String

    /** The switch would sign this device out of an account whose recovery phrase was never saved. */
    val phraseUnsaved: Boolean

    suspend fun acceptInvite(requestJson: String): String
    suspend fun networks(): String
    suspend fun switchNetwork(requestJson: String): String

    /** Signs this device out, and in with [byJwt]. False where nothing changed. */
    fun open(byJwt: String): Boolean
}

@Serializable
private data class TeamAcceptReply(
    val ok: Boolean,
    val code: String = "",
    val message: String = "",
    @SerialName("network_id") val networkId: String? = null,
    @SerialName("invited_role") val invitedRole: String? = null,
    @SerialName("waiting_for_seat") val waitingForSeat: Boolean = false,
    @SerialName("invite_kept") val inviteKept: Boolean = false,
)

@Serializable
private data class TeamNetworksReply(
    val ok: Boolean,
    val networks: List<TeamNetworkReply>? = null,
    val more: Boolean = false,
)

@Serializable
private data class TeamNetworkReply(
    @SerialName("network_id") val networkId: String,
    @SerialName("network_name") val networkName: String,
    val role: String,
    val tier: String,
)

@Serializable
private data class TeamSwitchReply(
    val ok: Boolean,
    val message: String = "",
    @SerialName("by_jwt") val byJwt: String? = null,
    @SerialName("network_id") val networkId: String? = null,
)

@Serializable
private data class TeamDeviceReply(
    val ok: Boolean,
    val waiting: Boolean = false,
    @SerialName("safety_number") val safetyNumber: String = "",
)

/** What the sdk's acceptInvite answered, on a device signed in to [here]. */
internal fun decodeTeamAccept(json: String, here: String): TeamJoinState {
    val reply = decoded { SidecarJson.decodeFromString(TeamAcceptReply.serializer(), json) }
        ?: return TeamJoinState.Invite(TeamJoinProblem.Failed)
    val network = reply.networkId?.takeIf(::isTeamMemberId)
    return when {
        // the sdk refuses a text that is no invite before it asks anyone
        network == null && reply.code == "request" -> TeamJoinState.Invite(TeamJoinProblem.Malformed)
        network == null -> TeamJoinState.Invite(TeamJoinProblem.Failed, reply.message.ifBlank { null })
        network == here -> TeamJoinState.Invite(TeamJoinProblem.Here)
        // without it the device would enroll with nobody told who it is, so the person opens it again first
        !reply.inviteKept -> TeamJoinState.Invite(TeamJoinProblem.NotKept)
        // a refusal that names the Team: the person is in it already, and this device joins by the invite
        else -> TeamJoinState.Joined(network, reply.invitedRole?.let(::teamRoleOf), reply.waitingForSeat)
    }
}

/** The person's networks and whether there are more, or null where the answer is none. */
internal fun decodeTeamNetworks(json: String, here: String): Pair<List<TeamNetwork>, Boolean>? {
    val reply = decoded { SidecarJson.decodeFromString(TeamNetworksReply.serializer(), json) }?.takeIf { it.ok } ?: return null
    val networks = reply.networks ?: return null
    if (networks.any { !isTeamMemberId(it.networkId) } || networks.distinctBy { it.networkId }.size != networks.size) return null
    return networks.map {
        TeamNetwork(it.networkId, it.networkName, teamRoleOf(it.role), team = it.tier == "team", here = it.networkId == here)
    } to reply.more
}

/**
 * Where this device waits to be let in to its Team, the safety number its
 * person reads to whoever approves it: "" where the sdk gives none this app
 * can show, null where the device does not wait.
 */
internal fun decodeTeamDeviceWaiting(json: String, format: TeamSafetyNumberSettings): String? {
    val reply = decoded { SidecarJson.decodeFromString(TeamDeviceReply.serializer(), json) } ?: return null
    if (!reply.ok || !reply.waiting) return null
    return teamSafetyNumber(reply.safetyNumber, format).orEmpty()
}

private fun <T> decoded(read: () -> T): T? = try {
    read()
} catch (_: IllegalArgumentException) {
    // a SerializationException is one
    null
}

/** One sign-in's page. An answer that comes after the page or the sign-in changed is dropped. */
internal class TeamNetworksModel {
    private var controller: TeamNetworksController? = null
    private var state by mutableStateOf(TeamNetworksUi())

    val ui: TeamNetworksUi
        get() {
            val snapshot = state
            return if (controller?.current == true) snapshot else TeamNetworksUi()
        }

    fun bind(source: TeamNetworksController) {
        controller = source
        state = TeamNetworksUi()
    }

    fun clear() {
        controller = null
        state = TeamNetworksUi()
    }

    suspend fun load() {
        val source = controller ?: return
        state = state.copy(listFailed = false)
        val read = answered { source.networks() }?.let { decodeTeamNetworks(it, source.networkId) }
        if (!holds(source)) return
        state = if (read == null) state.copy(listFailed = true)
        else state.copy(networks = read.first, more = read.second, listFailed = false)
    }

    /** Joins the Team of [invite], which stays with the caller: a credential, in no state here. */
    suspend fun join(invite: String) {
        val source = controller ?: return
        if (!source.current || state.busy || invite.isBlank()) return
        state = state.copy(join = TeamJoinState.Joining, openFailure = null)
        val answer = answered { source.acceptInvite(buildJsonObject { put("invite", invite.trim()) }.toString()) }
        if (!holds(source)) return
        val joined = answer?.let { decodeTeamAccept(it, source.networkId) } ?: TeamJoinState.Invite(TeamJoinProblem.Failed)
        state = state.copy(join = joined)
    }

    /** Opens another of the person's networks on this device. */
    suspend fun open(networkId: String) {
        val source = controller ?: return
        if (!source.current || state.busy || networkId == source.networkId) return
        if (source.phraseUnsaved) {
            state = state.copy(openFailure = TeamOpenFailure(networkId, TeamOpenProblem.PhraseUnsaved))
            return
        }
        state = state.copy(opening = networkId, openFailure = null)
        val reply = answered { source.switchNetwork(buildJsonObject { put("network_id", networkId) }.toString()) }
            ?.let { json -> decoded { SidecarJson.decodeFromString(TeamSwitchReply.serializer(), json) } }
        if (!holds(source)) return
        val byJwt = reply?.takeIf { it.ok && it.networkId == networkId }?.byJwt?.takeIf { it.isNotEmpty() }
        if (byJwt != null && source.open(byJwt)) return
        state = state.copy(
            opening = null,
            openFailure = TeamOpenFailure(networkId, TeamOpenProblem.Failed, reply?.takeIf { !it.ok }?.message?.ifBlank { null }),
        )
    }

    private fun holds(source: TeamNetworksController): Boolean = controller === source && source.current

    /** The call's answer, or null where it threw: the sdk throws where it made no answer. */
    private suspend fun answered(call: suspend () -> String): String? = try {
        call()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
