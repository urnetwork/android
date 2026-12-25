package com.bringyour.network.ui.account.team

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A shared inbox, or a repo, whose keys may go with the devices: what to do first, in the core's words. */
internal data class TeamRemovalInbox(val notice: String, val holds: Boolean)

/** What removing a member does, from the verified log, for the admin to read before they confirm. */
internal data class TeamRemovalPlan(
    val deviceCount: Int,
    val agentCount: Int,
    // the admins who sign it, this one the first
    val signatures: Int,
    val inboxes: List<TeamRemovalInbox>,
) {
    val holds: Boolean get() = inboxes.any { it.holds }
}

/** What the sdk answered to a plan or to the removal itself. */
internal sealed interface TeamRemovalAnswer {
    data class Planned(val plan: TeamRemovalPlan) : TeamRemovalAnswer

    // removed; waits says whether other admins still have to sign it
    data class Removed(val waits: Boolean) : TeamRemovalAnswer

    // nothing was done: keys would be lost, or whether they would could not be read (no plan)
    data class Held(val plan: TeamRemovalPlan?, val message: String) : TeamRemovalAnswer

    // the server denies them already, and this device's signature is missing
    data class Owed(val message: String) : TeamRemovalAnswer

    data class Refused(val message: String) : TeamRemovalAnswer
}

@Serializable
private class TeamRemovalInboxWire(val notice: String = "", val holds: Boolean = false)

@Serializable
private class TeamRemovalPlanWire(
    val signatures: Int = 0,
    @SerialName("device_ids") val deviceIds: List<String>? = null,
    @SerialName("agent_ids") val agentIds: List<String>? = null,
    val inboxes: List<TeamRemovalInboxWire>? = null,
) {
    fun plan() = TeamRemovalPlan(
        deviceCount = deviceIds.orEmpty().size,
        agentCount = agentIds.orEmpty().size,
        signatures = signatures,
        inboxes = inboxes.orEmpty().map { TeamRemovalInbox(it.notice, it.holds) },
    )
}

@Serializable
private class TeamRevocationWire(@SerialName("proposal_id") val proposalId: String = "")

@Serializable
private class TeamRemovalWire(
    val ok: Boolean = false,
    val code: String = "",
    val message: String = "",
    val plan: TeamRemovalPlanWire? = null,
    val revocation: TeamRevocationWire? = null,
)

private fun decodeRemoval(json: String): TeamRemovalWire? =
    runCatching { SidecarJson.decodeFromString<TeamRemovalWire>(json) }.getOrNull()

/** PlanRemoveMember's answer. */
internal fun decodeTeamRemovalPlan(json: String): TeamRemovalAnswer {
    val wire = decodeRemoval(json) ?: return TeamRemovalAnswer.Refused("")
    return if (wire.ok && wire.plan != null) TeamRemovalAnswer.Planned(wire.plan.plan()) else TeamRemovalAnswer.Refused(wire.message)
}

/** RemoveMember's answer. */
internal fun decodeTeamRemoval(json: String): TeamRemovalAnswer {
    val wire = decodeRemoval(json) ?: return TeamRemovalAnswer.Refused("")
    return when {
        wire.ok -> TeamRemovalAnswer.Removed(waits = !wire.revocation?.proposalId.isNullOrEmpty())
        wire.code == "inbox_keys" -> TeamRemovalAnswer.Held(wire.plan?.plan(), wire.message)
        wire.code == "signature_owed" -> TeamRemovalAnswer.Owed(wire.message)
        else -> TeamRemovalAnswer.Refused(wire.message)
    }
}

internal fun teamRemovalRequestJson(memberId: String, loseInboxes: Boolean = false): String {
    require(isTeamMemberId(memberId))
    return buildJsonObject {
        put("member_id", memberId)
        if (loseInboxes) put("lose_inboxes", true)
    }.toString()
}

/** One reading of one person's removal: a later reading is another prompt, which this one's yes does not confirm. */
internal class TeamRemovalPrompt(
    val person: TeamPerson,
    // null for a person the signed log does not hold yet, or where the inboxes could not be read
    val plan: TeamRemovalPlan?,
    // why the removal is held, where no plan says it
    val held: String? = null,
) {
    // the admin has to say that they read what is lost
    val holds: Boolean get() = held != null || plan?.holds == true
}

/** What came of the last removal, until the next one opens. */
internal class TeamRemovalOutcome(val person: TeamPerson, val answer: TeamRemovalAnswer)

/**
 * Removing a person from the team (DESIGN-UI TM1): the plan first, then the
 * admin's yes. The signed role is checked again at both taps, and a screen
 * that lost it, or that another account now owns, confirms nothing.
 */
internal class TeamMemberRemoval(
    private val current: () -> Boolean,
    private val recheck: (() -> Unit) -> Unit,
    private val plan: (TeamPerson, (TeamRemovalAnswer) -> Unit) -> Unit,
    private val send: (TeamPerson, Boolean, (TeamRemovalAnswer) -> Unit) -> Unit,
    private val changed: () -> Unit,
) {
    private var opening by mutableStateOf<TeamRemovalPrompt?>(null)
    private var pending by mutableStateOf<Any?>(null)
    // the step in pending waits for the role's check, and nothing of it is asked or sent
    private var checking = false
    private var last by mutableStateOf<TeamRemovalOutcome?>(null)

    val prompt: TeamRemovalPrompt? get() = opening?.takeIf { current() }
    val busy: Boolean get() = pending != null
    val outcome: TeamRemovalOutcome? get() = last?.takeIf { current() }

    fun offers(person: TeamPerson): Boolean = !person.me && current()

    fun open(person: TeamPerson) {
        if (!offers(person) || busy || opening != null) return
        last = null
        step { finish ->
            plan(person) { answer ->
                finish {
                    when {
                        answer is TeamRemovalAnswer.Planned -> opening = TeamRemovalPrompt(person, answer.plan)
                        // the log has no plan for somebody it does not hold yet, whose removal is the server's alone
                        !person.roleSigned -> opening = TeamRemovalPrompt(person, null)
                        else -> last = TeamRemovalOutcome(person, answer)
                    }
                }
            }
        }
    }

    /** The admin's yes to [request]; [loseInboxes] that they read which keys go with it, which a held removal needs. */
    fun confirm(request: TeamRemovalPrompt, loseInboxes: Boolean) {
        if (request !== prompt || busy || request.holds && !loseInboxes) return
        step { finish ->
            if (request !== prompt) {
                finish {}
                return@step
            }
            opening = null
            send(request.person, request.holds && loseInboxes) { answer ->
                finish {
                    if (answer is TeamRemovalAnswer.Held) {
                        opening = TeamRemovalPrompt(request.person, answer.plan, answer.message.takeIf { answer.plan?.holds != true })
                    } else {
                        last = TeamRemovalOutcome(request.person, answer)
                        // the server's part is done in both, so the page has one person fewer
                        if (answer is TeamRemovalAnswer.Removed || answer is TeamRemovalAnswer.Owed) changed()
                    }
                }
            }
        }
    }

    /** Puts the plan away. A removal that was sent goes on, and its answer still shows. */
    fun cancel() {
        opening = null
        if (checking) pending = null
    }

    /** The account or its role changed: nothing of the last one stays, and an answer still to come is dropped. */
    fun clear() {
        opening = null
        pending = null
        last = null
    }

    private fun step(act: (finish: (() -> Unit) -> Unit) -> Unit) {
        val mark = Any()
        pending = mark
        checking = true
        recheck {
            if (pending !== mark) return@recheck
            checking = false
            if (!current()) {
                pending = null
                return@recheck
            }
            act { finished ->
                if (pending === mark) {
                    pending = null
                    finished()
                }
            }
        }
    }
}
