package com.bringyour.network.ui.account.team

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitDotMark
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.sdk.Sdk

/** What every page that changes the Team's policy asks for. Only [confirm] saves. */
internal interface TeamDraftActions {
    fun discard() = Unit
    fun review() = Unit
    fun confirm(id: Long) = Unit
    fun close(id: Long) = Unit
    fun understood(id: Long, on: Boolean) = Unit

    // what puts a change right that can't be saved: both work it out again
    fun removeCheck(id: Long, key: String) = Unit
    fun dropDeparted(id: Long) = Unit
}

// ---------------------------------------------------------------- the draft

/** The foot of a page of the policy; null while nothing in it waits to be saved. */
internal fun teamDraftFoot(draft: TeamDraftUi?, actions: TeamDraftActions): (@Composable ColumnScope.() -> Unit)? =
    if (draft == null || draft.editCount == 0L) null else ({ TeamDraftFoot(draft, actions) })

/** The foot of a page while something in it isn't saved: how much, and Discard, which asks, beside Review. */
@Composable
internal fun TeamDraftFoot(draft: TeamDraftUi, actions: TeamDraftActions) {
    var discarding by rememberSaveable { mutableStateOf(false) }
    TeamFootNote(
        listOfNotNull(
            stringResource(R.string.team_rules_unsaved, kitCount(draft.editCount)),
            when {
                0 < draft.conflictCount -> stringResource(R.string.team_rules_conflicts, kitCount(draft.conflictCount))
                draft.reviewReasonId.isEmpty() || draft.reviewReasonId == REVIEW_CONFLICT -> null
                draft.reviewReasonId == REVIEW_ROLE_NAME -> stringResource(R.string.team_own_role_name_first)
                else -> teamReason(draft.reviewReasonId)
            },
        ).joinToString("\n"),
    )
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.programs_discard), onClick = { discarding = true }), KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.other_device_review), enabled = draft.reviewReasonId.isEmpty(), onClick = actions::review),
                KitWeight.Primary,
                fill = true,
            )
        },
    )
    if (discarding) {
        KitConfirm(
            title = stringResource(R.string.team_rules_discard_title),
            body = stringResource(R.string.team_rules_discard_body),
            confirm = KitAction(stringResource(R.string.programs_discard), danger = true) {
                discarding = false
                actions.discard()
            },
            onDismiss = { discarding = false },
        )
    }
}

// --------------------------------------------------------------- the review

/**
 * What saving the draft does: what stands in its way, what to think of twice,
 * who gains and who loses, and each rule before and after. The page is the
 * question: Save waits until its end was on screen.
 */
@Composable
internal fun TeamRulesReviewFrame(change: TeamRulesChangeUi, actions: TeamDraftActions) {
    val close = { if (!change.saving) actions.close(change.id) }
    BackHandler(onBack = close)
    val asked = if (!change.asks) null else rememberKitAskedPage(remember(change) { change.copy(stateId = "", understood = false).toString() })
    val content = teamReviewContent(change, actions)
    KitScreen(
        title = stringResource(if (change.changeId == CHANGE_START) R.string.team_rules_start else R.string.team_rules_review),
        onBack = close,
        foot = { TeamReviewFoot(change, read = asked?.read == true, actions) },
    ) {
        if (asked == null) KitColumn(content = content) else KitAskedPage(asked, content = content)
    }
}

@Composable
internal fun TeamReviewFoot(change: TeamRulesChangeUi, read: Boolean, actions: TeamDraftActions) {
    val close = { actions.close(change.id) }
    if (!change.asks && !change.working) {
        KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true)
        return
    }
    // nobody agrees to what this app can't say
    if (!change.sayable) TeamFootNote(stringResource(R.string.team_change_not_shown))
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !change.saving, onClick = close), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(
                    stringResource(R.string.save),
                    enabled = change.stateId == Sdk.SidecarTeamRulesStepConfirm && change.canConfirm && change.sayable && read,
                    onClick = { actions.confirm(change.id) },
                ),
                KitWeight.Primary,
                fill = true,
                busy = change.saving,
            )
        },
    )
}

/** The page's blocks. Its titles are read here, since a column's own scope is no composition. */
@Composable
private fun teamReviewContent(change: TeamRulesChangeUi, actions: TeamDraftActions): KitColumnScope.() -> Unit {
    val outcome = teamReviewOutcome(change)
    val about = stringResource(R.string.team_rules_start_about)
    val blocked = stringResource(R.string.team_rules_blocked)
    val departed = stringResource(R.string.team_rules_departed)
    val gains = stringResource(R.string.team_rules_gains)
    val loses = stringResource(R.string.team_rules_loses)
    val more = stringResource(R.string.team_rules_effects_more, kitCount(change.moreEffectCount))
    val people = stringResource(R.string.team_rules_people)
    val repos = stringResource(R.string.team_rules_repos, kitCount(change.repoCount))
    val moved = stringResource(R.string.team_rules_repos_moved)
    val closed = stringResource(R.string.team_rules_closed_enclaves)
    val closedWhy = stringResource(R.string.team_rules_closed_enclaves_why)
    val rules = stringResource(R.string.team_rules_rules)
    val pending = stringResource(R.string.team_rules_pending_title)
    val pendingWhy = stringResource(R.string.team_rules_pending)
    val leftOut = stringResource(R.string.approval_field_left_out)
    val leftOutWhy = stringResource(R.string.team_rules_left_out)
    return {
        when {
            change.working -> block("reading") { KitSkeleton(4) }
            outcome != null -> block("outcome") { KitMessage(outcome) }
            else -> {
                if (change.changeId == CHANGE_START) block("about") { KitMessage(about) }
                if (change.problems.isNotEmpty() || change.failed.isNotEmpty()) {
                    title(blocked, key = "title:blocked")
                    rows(change.problems.withIndex().toList(), key = { "problem:" + it.index }) { (_, problem) ->
                        KitRow(teamProblem(problem), titleLines = KIT_WHOLE, leading = { KitDotMark(KitDot.Caution) })
                    }
                    rows(change.failed, key = { "failed:" + it.key }) { check -> TeamFailedRow(check) { actions.removeCheck(change.id, check.key) } }
                }
                if (change.departed.isNotEmpty()) {
                    title(departed, key = "title:departed")
                    rows(change.departed, key = { "departed:$it" }) { KitRow(pageAddress(it), Modifier.semantics { isSensitiveData = true }) }
                    block("drop") {
                        KitButton(
                            KitAction(stringResource(R.string.team_rules_departed_drop), onClick = { actions.dropDeparted(change.id) }),
                            KitWeight.Secondary,
                            fill = true,
                        )
                    }
                }
                if (change.warnings.isNotEmpty()) {
                    group("warnings") {
                        TeamWarningRows(change.warnings, change.needsUnderstood, change.understood, enabled = !change.saving) { actions.understood(change.id, it) }
                    }
                }
                effects("gains", gains, change.gains)
                effects("loses", loses, change.loses)
                if (0 < change.moreEffectCount) note(more, key = "more")
                if (change.people.isNotEmpty()) {
                    title(people, key = "title:people")
                    rows(change.people, key = { "person:" + it.email }) { person ->
                        KitRow(
                            title = pageAddress(person.email),
                            modifier = Modifier.semantics { isSensitiveData = true },
                            supporting = kitFacts(
                                if (person.roleId.isEmpty()) null else stringResource(teamRole(person.roleId)),
                                pluralStringResource(R.plurals.team_roles_devices, person.deviceCount.toInt(), person.deviceCount.toInt()),
                            ),
                        )
                    }
                }
                if (0 < change.repoCount) note(repos, key = "repos")
                if (change.repos.isNotEmpty()) {
                    title(moved, key = "title:repos")
                    rows(change.repos, key = { "repo:" + it.repoId }) { TeamRulesRepoRow(it) }
                }
                if (change.closedEnclaves.isNotEmpty()) {
                    title(closed, key = "title:closed")
                    rows(change.closedEnclaves.withIndex().toList(), key = { "closed:" + it.index }) { (_, enclave) -> TeamPartRow(enclave, KitEnd.None) }
                    note(closedWhy, key = "closed:why")
                }
                change.addresses?.takeIf { it.shows }?.let { block("addresses") { TeamAddressMovesPart(it) } }
                // the save also puts in force what others changed, and drops what its signer may not sign, whatever it is about itself
                if (change.pending.isNotEmpty()) {
                    title(pending, key = "title:pending")
                    note(pendingWhy, key = "pending:why")
                    block("pending") { TeamRecords(change.pending) }
                }
                if (change.leftOut.isNotEmpty()) {
                    title(leftOut, key = "title:left-out")
                    note(leftOutWhy, key = "left-out:why")
                    block("left-out") { TeamRecords(change.leftOut) }
                }
                if (change.items.isNotEmpty()) {
                    title(rules, key = "title:rules")
                    change.items.forEachIndexed { index, item -> block("item:$index") { TeamChangeItemText(item) } }
                }
            }
        }
    }
}

/** Whether a changed role does anything to the addresses of the Team's devices. */
internal val TeamAddressMoves.shows: Boolean
    get() = stateId == Sdk.SidecarTeamAddressesStay || stateId == Sdk.SidecarTeamAddressesTurnOn || moves.isNotEmpty()

/**
 * What a changed role does to the addresses of the Team's devices: nothing
 * before those listed are updated, else each device that takes another. The
 * save that turns this on for good says so.
 */
@Composable
internal fun TeamAddressMovesPart(addresses: TeamAddressMoves) {
    if (!addresses.shows) return
    val devices = @Composable { rows: List<Pair<TeamSubject, String?>> ->
        if (rows.isNotEmpty()) {
            KitGroup {
                rows.forEach { (device, line) ->
                    KitRow(teamSubjectName(device), Modifier.semantics { isSensitiveData = true }, titleLines = KIT_WHOLE, supporting = line)
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitSectionTitle(stringResource(R.string.team_addresses_title))
        if (addresses.stateId == Sdk.SidecarTeamAddressesStay) {
            KitNote(stringResource(R.string.team_role_moves_update))
            devices(addresses.updates.map { it to null })
            if (addresses.moreUpdates) KitNote(stringResource(R.string.team_role_moves_more))
        } else {
            if (addresses.stateId == Sdk.SidecarTeamAddressesTurnOn) KitNote(stringResource(R.string.team_role_moves_save))
            devices(addresses.moves.map { it.device to teamAddressMove(it) })
            if (addresses.moves.size < addresses.moveCount) {
                KitNote(stringResource(R.string.team_rules_effects_more, kitCount(addresses.moveCount - addresses.moves.size)))
            }
            if (addresses.moves.any { !it.waits }) KitNote(stringResource(R.string.team_addresses_reconnect))
        }
    }
}

@Composable
private fun teamAddressMove(move: TeamAddressMove): String {
    val role = if (move.roleId.isEmpty()) move.roleName else stringResource(teamRole(move.roleId))
    return when {
        move.waits -> stringResource(R.string.team_address_waits, move.address, move.range)
        role.isEmpty() -> stringResource(R.string.team_address_moves_out, move.address, move.range)
        else -> stringResource(R.string.team_address_moves_to, move.address, role, move.range)
    }
}

/** What to think of twice, and the yes to it where a change takes one. */
@Composable
internal fun TeamWarningRows(warnings: List<TeamWarning>, needsUnderstood: Boolean, understood: Boolean, enabled: Boolean, onUnderstood: (Boolean) -> Unit) {
    warnings.forEach { warning ->
        KitRow(
            title = teamWarning(warning),
            modifier = Modifier.semantics { isSensitiveData = true },
            titleLines = KIT_WHOLE,
            leading = { KitDotMark(KitDot.Caution) },
        )
    }
    if (needsUnderstood) KitRow(stringResource(R.string.bot_run_understand), end = KitEnd.Switch(understood, onUnderstood), enabled = enabled)
}

private fun KitColumnScope.effects(key: String, heading: String, effects: List<TeamEffect>) {
    if (effects.isEmpty()) return
    title(heading, key = "title:$key")
    rows(effects.withIndex().toList(), key = { key + ":" + it.index }) { (_, effect) ->
        KitRow(
            title = teamSubjectNames(effect.who, effect.whoCount),
            modifier = Modifier.semantics { isSensitiveData = true },
            titleLines = KIT_WHOLE,
            supporting = teamEffect(effect),
        )
    }
}

/** What came of the change; null while it is asked, or shown with what stands in its way. */
@Composable
private fun teamReviewOutcome(change: TeamRulesChangeUi): String? = when (change.stateId) {
    Sdk.SidecarTeamRulesStepReading, Sdk.SidecarTeamRulesStepConfirm, Sdk.SidecarTeamRulesStepSaving, STEP_BLOCKED -> null
    Sdk.SidecarTeamRulesStepDone -> stringResource(R.string.team_rules_saved)
    Sdk.SidecarTeamRulesStepChanged -> stringResource(R.string.team_rules_changed_draft)
    STEP_SAME -> stringResource(R.string.team_rules_same)
    else -> if (change.errorId == ERROR_PRESENCE) teamSignRefusal(change.errorId, change.presenceId) else teamRulesFailure(change.errorId)
}

/** A test of the policy that would fail, and taking it out. */
@Composable
private fun TeamFailedRow(check: TeamFailedCheck, onRemove: () -> Unit) {
    val text = pageAddress(check.check)
    KitRow(
        title = when {
            check.unknown || check.asker == null -> stringResource(R.string.team_rules_test_unknown, text)
            check.wantsAllowed -> stringResource(R.string.team_rules_test_allow, teamPartName(check.asker), text)
            else -> stringResource(R.string.team_rules_test_refuse, teamPartName(check.asker), text)
        },
        titleLines = KIT_WHOLE,
        end = KitEnd.Act(KitAction(stringResource(R.string.team_rules_test_remove), onClick = onRemove)),
    )
}

/** One rule or person of the change: what is done, and the policy's text of it before and after. */
@Composable
private fun TeamChangeItemText(item: TeamChangeItem) {
    KitNote(
        kitFacts(
            teamMark(item.markId)?.let { stringResource(it) },
            if (item.email.isEmpty()) null else pageAddress(item.email),
            if (item.group.isEmpty()) null else pageName(item.group),
        ).orEmpty(),
        Modifier.semantics { isSensitiveData = true },
    )
    // a rule that only moved says the same before and after
    val moved = item.before == item.after
    if (item.before.isNotEmpty() && !moved) {
        if (item.after.isNotEmpty()) KitNote(stringResource(R.string.team_rules_before))
        KitCode(item.before)
    }
    if (item.after.isNotEmpty()) {
        if (item.before.isNotEmpty() && !moved) KitNote(stringResource(R.string.team_rules_after))
        KitCode(item.after)
        // a role that is taken out follows no group any more
        TeamFollowsGroupNote(pageName(item.group), item.followsGroup)
    }
}

// ---------------------------------------------------------------------- words

/** People by their address and devices by their name, with how many more there are. */
@Composable
internal fun teamSubjectNames(subjects: List<TeamSubject>, count: Long): String {
    val names = subjects.map { if (it.me && it.deviceId.isEmpty()) stringResource(R.string.team_people_you) else teamSubjectName(it) }.joinToString(", ")
    val more = count - subjects.size
    return if (more <= 0) names else stringResource(R.string.team_rules_and_more, names, kitCount(more))
}

private const val EFFECT_REACH = "reach"
private const val EFFECT_ROUTE = "route"
private const val EFFECT_OWN = "own"
private const val EFFECT_OWN_ROUTE = "own_route"
private const val EFFECT_RESOURCE = "resource"
private const val EFFECT_ASK = "ask"
private const val EFFECT_TAG = "tag"
private const val EFFECT_APPROVE = "approve"

// nobody else has to say yes to what they ask for
private const val EFFECT_APPROVE_OWN = "approve_own"

private val EFFECTS = setOf(EFFECT_REACH, EFFECT_ROUTE, EFFECT_OWN, EFFECT_OWN_ROUTE, EFFECT_RESOURCE, EFFECT_ASK, EFFECT_TAG, EFFECT_APPROVE, EFFECT_APPROVE_OWN)

/** What somebody gains or loses, with the ports where it isn't every one. */
@Composable
internal fun teamEffect(effect: TeamEffect): String? {
    val to = teamSubjectNames(effect.to, effect.toCount)
    val what = effect.what?.let { teamPartName(it) }.orEmpty()
    val ways = teamWayNames(effect.ways).orEmpty()
    return kitFacts(
        when (effect.kindId) {
            EFFECT_REACH -> stringResource(R.string.team_rules_effect_reach, to)
            EFFECT_ROUTE -> stringResource(R.string.team_rules_effect_route, to)
            EFFECT_OWN -> stringResource(R.string.team_rules_effect_own)
            EFFECT_OWN_ROUTE -> stringResource(R.string.team_rules_effect_own_route)
            EFFECT_RESOURCE -> stringResource(R.string.team_rules_effect_resource, what, ways)
            EFFECT_ASK -> stringResource(R.string.team_rules_effect_ask, what, ways)
            EFFECT_TAG -> stringResource(R.string.team_rules_effect_tag, what)
            EFFECT_APPROVE -> stringResource(R.string.team_rules_effect_approve, what, ways)
            EFFECT_APPROVE_OWN -> stringResource(R.string.team_rules_effect_approve_own, what, ways)
            // it stops the save, and still says what it is about
            else -> kitFacts(to.ifEmpty { null }, what.ifEmpty { null }, ways.ifEmpty { null })
        },
        if (effect.ports.isEmpty()) null else stringResource(R.string.team_rules_ports, teamSelectors(effect.ports)),
    )
}

private const val WARN_YOU = "you_lose"
private const val WARN_ADMINS = "admins_lose"
private const val WARN_NOBODY = "no_rules"
private const val WARN_OWN = "own_devices"
private const val WARN_OUTSIDE = "outside"
private const val WARN_EVERYONE = "everyone"
private const val WARN_APPROVER = "nobody_approves"

private val WARNINGS = setOf(WARN_YOU, WARN_ADMINS, WARN_NOBODY, WARN_OWN, WARN_OUTSIDE, WARN_EVERYONE, WARN_APPROVER, Sdk.SidecarTeamRulesWarnFollows)

@Composable
private fun teamWarning(warning: TeamWarning): String {
    val who = listOfNotNull(
        if (warning.subjects.isEmpty()) null else teamSubjectNames(warning.subjects, warning.subjectCount),
        teamPartNames(warning.parts),
    ).joinToString(", ")
    return when (warning.id) {
        WARN_YOU -> stringResource(R.string.team_rules_warn_you)
        WARN_ADMINS -> stringResource(R.string.team_rules_warn_admins, who)
        WARN_NOBODY -> stringResource(R.string.team_rules_warn_nobody)
        WARN_OWN -> stringResource(R.string.team_rules_warn_own, who)
        WARN_OUTSIDE -> stringResource(R.string.team_rules_warn_outside, who)
        WARN_EVERYONE -> stringResource(R.string.team_rules_warn_everyone)
        WARN_APPROVER -> stringResource(R.string.team_rules_warn_approver, who)
        Sdk.SidecarTeamRulesWarnFollows -> stringResource(
            R.string.team_rules_warn_follows_group, teamSubjectNames(warning.subjects, warning.subjectCount), teamPartNames(warning.parts).orEmpty(),
        )
        // it stops the save, and still says whom it is about
        else -> listOf(stringResource(R.string.team_change_not_shown), who).filter { it.isNotEmpty() }.joinToString("\n")
    }
}

/** Whether this app has words for each of them: a change with another is nobody's to agree to here. */
internal fun teamWarningsSayable(warnings: List<TeamWarning>): Boolean = warnings.all { it.id in WARNINGS }

/** Whether this app has words for all that the change does. */
internal val TeamRulesChangeUi.sayable: Boolean
    get() = changeId in REVIEWS && teamWarningsSayable(warnings) && (gains + loses).all { it.kindId in EFFECTS } && items.all { teamMark(it.markId) != null }
