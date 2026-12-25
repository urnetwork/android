package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk

// The ids of the sdk's rules and group controllers (plan/MISSING-PAGES.md, last
// section) that the sdk names from its next binding on.

/** What the draft does with a rule or a person (MarkId), "" for one as it is in force. */
internal const val MARK_ADDED = "added"
internal const val MARK_CHANGED = "changed"
internal const val MARK_REMOVED = "removed"
internal const val MARK_MOVED = "moved"
internal const val MARK_CONFLICT = "conflict"

/** Why nothing can be reviewed: a conflict stands. */
internal const val REVIEW_CONFLICT = "conflict"

/** The same: a role of the Team's own in the draft has no name that the policy takes. */
internal const val REVIEW_ROLE_NAME = "role_name"

/** A rule's fields (FieldId). */
internal const val FIELD_FROM = "src"
internal const val FIELD_TO = "dst"
internal const val FIELD_ALLOW = "allow"
internal const val FIELD_PORTS = "ports"
internal const val FIELD_VIA = "via"
internal const val FIELD_APPROVERS = "approver"

private const val PART_PERSON = "person"
private const val PART_EVERYONE = "autogroup"
private const val PART_ALL = "all"
private const val PART_NETWORK = "network"

/** The longest time of a request rule that has no end (Sdk.SidecarTeamRuleNoEnd: 250 years, as the sdk writes it). */
internal const val NO_END_MILLIS = 250L * 365 * 24 * 60 * 60 * 1000

/** What the person has changed in the Team's policy and not saved. It is one for all its pages. */
@Immutable
internal data class TeamDraftUi(
    val editCount: Long = 0,
    val conflictCount: Long = 0,
    // why it can't be reviewed now, "" where it can
    val reviewReasonId: String = "",
)

/** One entry of a rule's field, or one to choose for it. */
@Immutable
internal data class TeamRulePart(
    // as the policy writes it, and what the calls take
    val text: String,
    val kindId: String,
    val name: String = "",
    // whose device it is
    val email: String = "",
    // left the Team, or is not there
    val gone: Boolean = false,
)

/** One thing that a rule can allow, by the policy's own word. */
@Immutable
internal data class TeamRuleWay(val id: String, val on: Boolean)

/** Why the policy doesn't take a rule. */
@Immutable
internal data class TeamRuleProblem(
    val reasonId: String,
    // "" for the whole rule
    val fieldId: String = "",
    // as it was written
    val value: String = "",
    // the row it is about, in a review
    val rowKey: String = "",
)

/** The rule that is open. It is in no draft before [canKeep] let the person keep it. */
@Immutable
internal data class TeamRuleEditorUi(
    val id: Long,
    // "" for a new rule
    val rowKey: String = "",
    // it only lets people ask
    val request: Boolean = false,
    val name: String = "",
    val note: String = "",
    val from: List<TeamRulePart> = emptyList(),
    val to: List<TeamRulePart> = emptyList(),
    val ways: List<TeamRuleWay> = emptyList(),
    // none for every port
    val ports: List<TeamRulePart> = emptyList(),
    val via: List<TeamRulePart> = emptyList(),
    val expiresMillis: Long = 0,
    val approvers: List<TeamRulePart> = emptyList(),
    val approverCount: Long = 0,
    val maxDurationMillis: Long = 0,
    // what the policy says of it beside these
    val comment: String = "",
    val keptKeys: List<String> = emptyList(),
    // what can be chosen for the field that was asked for last
    val choiceFieldId: String = "",
    val choices: List<TeamRulePart> = emptyList(),
    val moreChoices: Boolean = false,
    val problem: TeamRuleProblem? = null,
    val changed: Boolean = false,
    val canKeep: Boolean = false,
    // somebody else changed it in the policy since it was opened
    val changedMeanwhile: Boolean = false,
) {
    val isNew: Boolean get() = rowKey.isEmpty()

    // a new rule counts as changed from the start, and nothing is lost with an empty one
    val losesWork: Boolean
        get() = if (!isNew) changed else name.isNotEmpty() || note.isNotEmpty() || from.isNotEmpty() || to.isNotEmpty() || ways.any { it.on } || ports.isNotEmpty()

    fun parts(fieldId: String): List<TeamRulePart> = when (fieldId) {
        FIELD_FROM -> from
        FIELD_TO -> to
        FIELD_PORTS -> ports
        FIELD_VIA -> via
        FIELD_APPROVERS -> approvers
        else -> emptyList()
    }
}

// ---------------------------------------------------------------------- words

/** An entry as a person says it. What this app has no words for stands as the policy writes it. */
@Composable
internal fun teamPartName(part: TeamRulePart): String = when (part.kindId) {
    PART_ALL -> stringResource(R.string.team_scope_all)
    PART_EVERYONE -> teamEveryone[part.name]?.let { stringResource(it) } ?: pageAddress(part.text)
    PART_PERSON -> pageAddress(part.name.ifEmpty { part.text })
    PART_NETWORK, Sdk.SidecarTeamAccessGroup, Sdk.SidecarTeamAccessTag -> pageName(part.name.ifEmpty { part.text })
    Sdk.SidecarTeamAccessDevice -> if (part.name.isEmpty()) stringResource(R.string.approval_field_device) else pageName(part.name)
    else -> pageAddress(part.text)
}

/** What it is, where its name doesn't say so, and whether it is there at all. */
@Composable
internal fun teamPartFacts(part: TeamRulePart): String? = kitFacts(
    when (part.kindId) {
        Sdk.SidecarTeamAccessGroup -> stringResource(R.string.approval_field_group)
        Sdk.SidecarTeamAccessTag -> stringResource(R.string.team_role_tag)
        Sdk.SidecarTeamAccessDevice -> if (part.email.isEmpty()) pageAddress(part.text) else pageAddress(part.email)
        PART_NETWORK -> stringResource(R.string.network)
        else -> null
    },
    when {
        !part.gone -> null
        part.kindId == PART_PERSON -> stringResource(R.string.team_rule_person_gone)
        else -> stringResource(R.string.team_role_gone)
    },
)

@Composable
internal fun teamPartNames(parts: List<TeamRulePart>): String? {
    val names = parts.map { teamPartName(it) }
    return if (names.isEmpty()) null else names.joinToString(", ")
}

/** The groups that the policy has by itself (DESIGN §8.4). */
private val teamEveryone = mapOf(
    "member" to R.string.team_rule_everyone,
    "admin" to R.string.team_rule_admins,
    "auditor" to R.string.team_rule_auditors,
    "self" to R.string.team_rule_own,
    // two that differ in what an admin has to know: the second one takes devices that nobody let in
    "sidecar" to R.string.team_rule_let_in,
    "network" to R.string.team_rule_network,
    "dst-owner" to R.string.team_rule_owner,
    "sponsor" to R.string.team_rule_sponsor,
    "tagged" to R.string.team_rule_tagged,
    "untagged" to R.string.team_rule_untagged,
    "ephemeral" to R.string.team_rule_temporary,
    "internet" to R.string.team_rule_internet,
    "public" to R.string.team_rule_public,
)

/** What a rule can allow, in words; null for a word of the policy that this app doesn't know, which stands as it is. */
@StringRes
internal fun teamWay(id: String): Int? = when (id) {
    "dial" -> R.string.team_rule_way_dial
    "listen" -> R.string.team_rule_way_listen
    "route" -> R.string.team_rule_way_route
    "publish" -> R.string.team_rule_way_publish
    "read" -> R.string.team_rule_way_read
    "write" -> R.string.team_rule_way_write
    "admin" -> R.string.team_rule_way_admin
    "deposit" -> R.string.team_rule_way_deposit
    "send" -> R.string.team_rule_way_send
    "infer" -> R.string.team_rule_way_infer
    "create" -> R.string.team_rule_way_create
    "buy" -> R.string.team_rule_way_buy
    "query" -> R.string.team_rule_way_query
    "ssh" -> R.string.team_rule_way_ssh
    "attach" -> R.string.team_rule_way_attach
    else -> null
}

@Composable
internal fun teamWayName(id: String): String = teamWay(id)?.let { stringResource(it) } ?: pageAddress(id)

/** What the draft does with a row; null for one that it leaves alone. */
@StringRes
internal fun teamMark(markId: String): Int? = when (markId) {
    MARK_ADDED -> R.string.team_rule_added
    MARK_CHANGED -> R.string.team_rule_changed
    MARK_REMOVED -> R.string.team_rule_removed
    MARK_MOVED -> R.string.team_rule_moved
    MARK_CONFLICT -> R.string.team_rule_conflict
    else -> null
}

/** Why the policy doesn't take it, with what was written where that helps. */
@Composable
internal fun teamProblem(problem: TeamRuleProblem): String {
    val value = pageAddress(problem.value)
    return when (problem.reasonId) {
        "text" -> stringResource(R.string.team_rule_bad_text, value)
        "place" -> stringResource(R.string.team_rule_bad_place, value)
        "empty" -> stringResource(R.string.team_rule_bad_empty)
        "rule" -> stringResource(R.string.team_rule_bad_rule)
        "not_in_team" -> stringResource(R.string.team_rule_bad_person, value)
        "no_group" -> stringResource(R.string.team_rule_bad_group, value)
        "no_tag" -> stringResource(R.string.team_rule_bad_tag, value)
        "no_network" -> stringResource(R.string.team_rule_bad_network, value)
        "no_repo" -> stringResource(R.string.team_rule_bad_repo, value)
        "ports" -> stringResource(R.string.team_rule_bad_ports)
        "via" -> stringResource(R.string.team_rule_bad_via)
        "approvers" -> stringResource(R.string.team_rule_bad_approvers)
        "too_long" -> stringResource(R.string.team_rule_bad_too_long)
        "limit" -> stringResource(R.string.team_rule_bad_limit)
        "address_unconfirmed" -> stringResource(R.string.team_address_unconfirmed)
        "directory_group" -> stringResource(R.string.team_rule_bad_directory)
        "role_names_group" -> stringResource(R.string.team_rule_bad_role)
        "name" -> stringResource(R.string.team_own_role_name_bad)
        "role_has_rights" -> stringResource(R.string.team_own_role_has_rights)
        else -> stringResource(R.string.team_rule_bad_other)
    }
}
