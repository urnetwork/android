package com.bringyour.network.ui.account.team

import com.bringyour.network.ui.account.SESSION_SHORT_ID_LENGTH
import com.bringyour.network.ui.bot.programs.values
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarTeamAccessSubjectList
import com.bringyour.sdk.SidecarTeamGroupPersonRow
import com.bringyour.sdk.SidecarTeamGroupSnapshot
import com.bringyour.sdk.SidecarTeamGroupViewController
import com.bringyour.sdk.SidecarTeamLeftOutList
import com.bringyour.sdk.SidecarTeamRuleEditor
import com.bringyour.sdk.SidecarTeamRulePart
import com.bringyour.sdk.SidecarTeamRulePartList
import com.bringyour.sdk.SidecarTeamRuleProblem
import com.bringyour.sdk.SidecarTeamRulesChange
import com.bringyour.sdk.SidecarTeamRulesDraftState
import com.bringyour.sdk.SidecarTeamRulesEffectList
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamRulesWarningList
import com.bringyour.sdk.SidecarTeamAddressMoves

// What a person changes in the Team's policy (the sdk's sidecar_team_rules_draft.go,
// _editor.go, _change.go and sidecar_team_group_view_controller.go) as the pages draw it.

internal fun teamDraft(draft: SidecarTeamRulesDraftState) = TeamDraftUi(draft.editCount, draft.conflictCount, draft.reviewReasonId)

internal fun teamRuleEditor(editor: SidecarTeamRuleEditor) = TeamRuleEditorUi(
    id = editor.id,
    rowKey = editor.rowKey,
    request = editor.kindId == Sdk.SidecarTeamAccessRuleRequest,
    name = editor.name,
    note = editor.note,
    from = teamParts(editor.from),
    to = teamParts(editor.to),
    ways = sdkValues(editor.ways.len(), editor.ways::get) { TeamRuleWay(it.wayId, it.on) },
    ports = teamParts(editor.ports),
    via = teamParts(editor.via),
    expiresMillis = editor.expiresMillis,
    approvers = teamParts(editor.approvers),
    approverCount = editor.approverCount,
    maxDurationMillis = editor.maxDurationMillis,
    maxDurationChoices = editor.maxDurationChoices.values(),
    comment = editor.comment,
    keptKeys = editor.keptKeys.texts(),
    choiceFieldId = editor.choiceFieldId,
    choices = teamParts(editor.choices),
    moreChoices = editor.moreChoices,
    problem = editor.problem?.let(::teamRuleProblem),
    changed = editor.changed,
    canKeep = editor.canKeep,
    changedMeanwhile = editor.changedMeanwhile,
)

private fun teamParts(parts: SidecarTeamRulePartList) = sdkValues(parts.len(), parts::get, ::teamRulePart)

private fun teamRulePart(part: SidecarTeamRulePart) = TeamRulePart(part.text, part.kindId, part.name, part.email, part.gone)

private fun teamRecords(records: SidecarTeamLeftOutList) = sdkValues(records.len(), records::get) { TeamLeftOut(it.recordId, teamSubject(it.signer)) }

private fun teamRuleProblem(problem: SidecarTeamRuleProblem) = TeamRuleProblem(problem.reasonId, problem.fieldId, problem.value, problem.rowKey)

internal fun teamWarnings(warnings: SidecarTeamRulesWarningList) = sdkValues(warnings.len(), warnings::get) {
    TeamWarning(it.warningId, teamSubjects(it.subjects), it.subjectCount, teamParts(it.parts))
}

internal fun teamRulesChange(change: SidecarTeamRulesChange) = TeamRulesChangeUi(
    id = change.id,
    changeId = change.changeId,
    stateId = change.stateId,
    added = change.added.texts(),
    removed = change.removed.texts(),
    pending = teamRecords(change.pending),
    leftOut = teamRecords(change.leftOut),
    errorId = change.errorId,
    presenceId = change.presenceId,
    items = sdkValues(change.items.len(), change.items::get) { TeamChangeItem(it.markId, it.before, it.after, it.group, it.email, it.followsGroup) },
    gains = teamEffects(change.gains),
    loses = teamEffects(change.loses),
    moreEffectCount = change.moreEffectCount,
    warnings = teamWarnings(change.warnings),
    needsUnderstood = change.needsUnderstood,
    understood = change.understood,
    canConfirm = change.canConfirm,
    people = sdkValues(change.people.len(), change.people::get) { TeamNamedPerson(it.email, it.roleId, it.deviceCount) },
    repoCount = change.repoCount,
    repos = teamRulesRepos(change.repos),
    closedEnclaves = teamParts(change.closedEnclaves),
    problems = sdkValues(change.problems.len(), change.problems::get, ::teamRuleProblem),
    failed = sdkValues(change.failed.len(), change.failed::get) {
        TeamFailedCheck(it.key, it.asker?.let(::teamRulePart), it.check, it.wantsAllowed, it.unknown)
    },
    departed = change.departed.texts(),
    addresses = change.addresses?.let(::teamAddressMoves),
)

internal fun teamAddressMoves(addresses: SidecarTeamAddressMoves) = TeamAddressMoves(
    stateId = addresses.stateId,
    updates = teamSubjects(addresses.updates),
    moreUpdates = addresses.moreUpdates,
    moves = sdkValues(addresses.moves.len(), addresses.moves::get) {
        TeamAddressMove(teamSubject(it.device), it.address, it.range, it.roleId, it.role, it.waits)
    },
    moveCount = addresses.moveCount,
)

internal fun teamEffects(effects: SidecarTeamRulesEffectList) = sdkValues(effects.len(), effects::get) {
    TeamEffect(
        kindId = it.kindId,
        who = teamSubjects(it.who),
        whoCount = it.whoCount,
        to = teamSubjects(it.to),
        toCount = it.toCount,
        what = it.what?.let(::teamRulePart),
        ways = it.ways.texts(),
        ports = it.ports.texts(),
    )
}

/** The names of a person's devices, and the start of the id of one without a name. */
internal fun teamDevices(devices: SidecarTeamAccessSubjectList) =
    sdkValues(devices.len(), devices::get) { it.deviceName.ifEmpty { it.deviceId.take(SESSION_SHORT_ID_LENGTH) } }

private fun teamSubjects(subjects: SidecarTeamAccessSubjectList) = sdkValues(subjects.len(), subjects::get, ::teamSubject)

internal fun teamGroupController(controller: SidecarTeamGroupViewController) =
    object : KitController<SidecarTeamGroupSnapshot, TeamGroupUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamGroupSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamGroupSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamGroupSnapshot, previous: TeamGroupUi?): TeamGroupUi {
            val people = snapshot.list.rows(previous?.people?.rows, snapshot.rows::get, ::teamGroupPerson)
            return TeamGroupUi(
                read = snapshot.read.toPage(),
                role = snapshot.role?.let(::teamAccessChoice),
                editReasonId = snapshot.editReasonId,
                draft = teamDraft(snapshot.draft),
                query = snapshot.query,
                showSearch = snapshot.list.hasSearch(snapshot.query),
                people = snapshot.list.toWindow(people, KitNewest.First, snapshot.version),
                choices = teamParts(snapshot.choices),
                moreChoices = snapshot.moreChoices,
                problem = snapshot.problem?.let(::teamRuleProblem),
                change = snapshot.change?.let(::teamRulesChange),
            )
        }
    }

private fun teamGroupPerson(row: SidecarTeamGroupPersonRow) = TeamGroupPerson(
    key = row.key,
    email = row.email,
    memberId = row.memberId,
    me = row.me,
    gone = row.gone,
    addressId = row.addressId,
    markId = row.markId,
)
