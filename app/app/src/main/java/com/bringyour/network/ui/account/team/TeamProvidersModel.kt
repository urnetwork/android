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
 * The team's identity providers and an Owner's removal of one (DESIGN-UI.md
 * TM8). A provider ends its people's access by a deadline they renew there, so
 * taking it away leaves some with none: the plan names them first, and what
 * came of the removal keeps naming them, since only the Owner can now remove
 * whoever the provider had ended.
 */

internal data class TeamProvider(val id: String, val issuer: String)

internal sealed interface TeamProvidersRead {
    data object Loading : TeamProvidersRead

    /** Nothing of the team's settings was read. [message] is the sdk's reason, empty where it gave none. */
    data class Unavailable(val message: String) : TeamProvidersRead

    data class Listed(val providers: List<TeamProvider>, val more: Boolean, val signInRequired: Boolean) : TeamProvidersRead
}

/** What becomes of a member's access without the provider. */
internal enum class TeamProviderAccess(val wireName: String) {
    /** No deadline ends it any more. */
    Open("open"),

    /** It ends at their deadline unless they sign in through the team's next provider. */
    Bounded("bounded"),

    /** Past their deadline: they stay out. */
    Over("over"),
}

internal data class TeamProviderMember(val id: String, val email: String?, val access: TeamProviderAccess)

/** What the removal of a provider does, or did. The counts are of everybody, [members] the first of them by name. */
internal data class TeamProviderEffect(
    val openCount: Int,
    val boundedCount: Int,
    val overCount: Int,
    val members: List<TeamProviderMember>,
    val moreMembers: Boolean,
    // the directory's sync goes with the provider
    val syncEnds: Boolean,
) {
    val open: List<TeamProviderMember> get() = members.filter { it.access == TeamProviderAccess.Open }

    /** More people keep an open access than [members] names. */
    val moreOpen: Boolean get() = open.size < openCount
}

internal sealed interface TeamProviderAnswer {
    data class Done(val effect: TeamProviderEffect) : TeamProviderAnswer

    data class Refused(val message: String) : TeamProviderAnswer

    /** No answer came to a removal that was sent: the provider may be gone. */
    data object Unknown : TeamProviderAnswer

    /** Only an Owner's sign-in removes one, and this is no longer one. */
    data object NotOwner : TeamProviderAnswer
}

/** One reading of one provider's removal, which its own yes alone confirms. */
internal class TeamProviderPrompt(val provider: TeamProvider, val effect: TeamProviderEffect)

/** What came of the last removal, until the next one opens. */
internal data class TeamProviderOutcome(val provider: TeamProvider, val answer: TeamProviderAnswer)

internal data class TeamProvidersUi(
    val read: TeamProvidersRead = TeamProvidersRead.Loading,
    // an Owner's sign-in, by the signed role
    val owner: Boolean = false,
    val prompt: TeamProviderPrompt? = null,
    val busy: Boolean = false,
    val outcome: TeamProviderOutcome? = null,
)

/** The sdk's calls for one sign-in. */
internal interface TeamProvidersController {
    /** Still the visible page of the sign-in it was made for. */
    val current: Boolean

    /** Whether the signed role is an Owner's now. */
    suspend fun owner(): Boolean
    suspend fun state(): String
    suspend fun plan(requestJson: String): String
    suspend fun remove(requestJson: String): String

    /** Asks for the state anew, which a later [state] answers. */
    fun refresh()
}

@Serializable
private class TeamProviderWire(@SerialName("idp_id") val id: String, val issuer: String)

@Serializable
private class TeamProviderPartWire(
    val providers: List<TeamProviderWire>? = null,
    val more: Boolean = false,
    @SerialName("sso_required") val signInRequired: Boolean = false,
)

@Serializable
private class TeamUnavailableWire(val part: String = "", val message: String = "")

@Serializable
private class TeamProvidersWire(
    val idp: TeamProviderPartWire? = null,
    val unavailable: List<TeamUnavailableWire>? = null,
    @SerialName("read_millis") val readMillis: Long = 0,
)

@Serializable
private class TeamProviderMemberWire(
    @SerialName("member_id") val id: String,
    val email: String = "",
    val access: String,
)

@Serializable
private class TeamProviderRemovalWire(
    val ok: Boolean,
    val code: String = "",
    val message: String = "",
    val removed: Boolean = false,
    @SerialName("open_count") val openCount: Int = 0,
    @SerialName("bounded_count") val boundedCount: Int = 0,
    @SerialName("over_count") val overCount: Int = 0,
    val members: List<TeamProviderMemberWire>? = null,
    @SerialName("more_members") val moreMembers: Boolean = false,
    @SerialName("scim_removed") val syncEnds: Boolean = false,
)

/** The providers in the sdk's Team state. */
internal fun decodeTeamProviders(stateJson: String): TeamProvidersRead {
    val wire = runCatching { SidecarJson.decodeFromString<TeamProvidersWire>(stateJson) }.getOrNull()
        ?: return TeamProvidersRead.Unavailable("")
    val refused = wire.unavailable.orEmpty().firstOrNull { it.part == "team_settings" }
    val providers = wire.idp?.providers
    return when {
        refused != null -> TeamProvidersRead.Unavailable(refused.message)
        providers != null && providers.all { isTeamMemberId(it.id) } -> TeamProvidersRead.Listed(
            providers.map { TeamProvider(it.id, it.issuer) }, wire.idp.more, wire.idp.signInRequired,
        )
        wire.readMillis == 0L -> TeamProvidersRead.Loading
        else -> TeamProvidersRead.Unavailable("")
    }
}

/** What the sdk answered to a plan, or with [removal] to the removal itself. */
internal fun decodeTeamProviderAnswer(json: String, removal: Boolean): TeamProviderAnswer {
    // a removal's answer that cannot be read says nothing of whether it was made
    val unread = if (removal) TeamProviderAnswer.Unknown else TeamProviderAnswer.Refused("")
    val wire = runCatching { SidecarJson.decodeFromString<TeamProviderRemovalWire>(json) }.getOrNull() ?: return unread
    if (!wire.ok) {
        return if (removal && wire.code == "ambiguous") TeamProviderAnswer.Unknown else TeamProviderAnswer.Refused(wire.message)
    }
    val members = wire.members.orEmpty().map { member ->
        val access = TeamProviderAccess.entries.firstOrNull { it.wireName == member.access }
        if (access == null || !isTeamMemberId(member.id)) return unread
        TeamProviderMember(member.id, member.email.ifBlank { null }, access)
    }
    if (wire.removed != removal) return unread
    return TeamProviderAnswer.Done(
        TeamProviderEffect(wire.openCount, wire.boundedCount, wire.overCount, members, wire.moreMembers, wire.syncEnds),
    )
}

internal fun teamProviderRequestJson(id: String): String {
    require(isTeamMemberId(id))
    return buildJsonObject { put("idp_id", id) }.toString()
}

/** One sign-in's page. An answer that comes after the page or the sign-in changed is dropped. */
internal class TeamProvidersModel {
    private var controller: TeamProvidersController? = null
    private var state by mutableStateOf(TeamProvidersUi())

    val ui: TeamProvidersUi
        get() {
            val snapshot = state
            return if (controller?.current == true) snapshot else TeamProvidersUi()
        }

    fun bind(source: TeamProvidersController) {
        controller = source
        state = TeamProvidersUi()
    }

    fun clear() {
        controller = null
        state = TeamProvidersUi()
    }

    /** Reads the state the sdk holds now, as it opens and at each change. */
    suspend fun load() {
        val source = controller ?: return
        val read = answered { source.state() }?.let(::decodeTeamProviders) ?: TeamProvidersRead.Unavailable("")
        val owner = source.owner()
        if (holds(source)) state = state.copy(read = read, owner = owner)
    }

    /** Reads what removing [provider] would do, for the Owner to confirm. */
    suspend fun open(provider: TeamProvider) {
        val source = controller ?: return
        if (!source.current || state.busy || state.prompt != null) return
        state = state.copy(busy = true, outcome = null)
        val answer = asked(source, removal = false) { source.plan(teamProviderRequestJson(provider.id)) }
        if (!holds(source)) return
        state = if (answer is TeamProviderAnswer.Done) state.copy(busy = false, prompt = TeamProviderPrompt(provider, answer.effect))
        else state.copy(busy = false, outcome = TeamProviderOutcome(provider, answer))
    }

    /** The Owner's yes to [prompt]. */
    suspend fun confirm(prompt: TeamProviderPrompt) {
        val source = controller ?: return
        if (!source.current || state.busy || state.prompt !== prompt) return
        state = state.copy(busy = true, prompt = null)
        val answer = asked(source, removal = true) { source.remove(teamProviderRequestJson(prompt.provider.id)) }
        if (!holds(source)) return
        state = state.copy(busy = false, outcome = TeamProviderOutcome(prompt.provider, answer))
        source.refresh()
    }

    /** Puts the plan away. */
    fun cancel() {
        state = state.copy(prompt = null)
    }

    /** The role is read again where the work runs, since it may have changed on the way to the tap. */
    private suspend fun asked(source: TeamProvidersController, removal: Boolean, call: suspend () -> String): TeamProviderAnswer {
        if (!source.owner()) return TeamProviderAnswer.NotOwner
        if (!holds(source)) return TeamProviderAnswer.NotOwner
        return decodeTeamProviderAnswer(answered(call).orEmpty(), removal)
    }

    private fun holds(source: TeamProvidersController): Boolean = controller === source && source.current

    /** The call's answer, or null where it threw: the sdk throws where it made no answer. */
    private suspend fun answered(call: suspend () -> String): String? = try {
        call()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
