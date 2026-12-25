package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.shown

/** The people of one of the policy's groups (TM6), which a person changes in the same draft as the rules. */
@Immutable
internal data class TeamGroupUi(
    val read: PageRead,
    // null once the policy has it no more
    val role: TeamAccessChoice?,
    // why the person can't change it, "" where they can
    val editReasonId: String = "",
    val draft: TeamDraftUi = TeamDraftUi(),
    val query: String = "",
    val showSearch: Boolean = false,
    val people: KitWindow<TeamGroupPerson>,
    // people of the Team who are not in it
    val choices: List<TeamRulePart> = emptyList(),
    val moreChoices: Boolean = false,
    val problem: TeamRuleProblem? = null,
    val change: TeamRulesChangeUi? = null,
)

@Immutable
internal data class TeamGroupPerson(
    override val key: String,
    val email: String,
    val memberId: String = "",
    val me: Boolean = false,
    // left the Team
    val gone: Boolean = false,
    // ADDRESS_UNCONFIRMED where [email] may be another person's
    val addressId: String = "",
    // MARK_ADDED or MARK_REMOVED: what the draft does with them
    val markId: String = "",
) : KitRowValue

internal interface TeamGroupActions : TeamDraftActions {
    fun refresh() = Unit
    fun search(query: String) = Unit
    fun older() = Unit
    fun choices(query: String) = Unit
    fun add(email: String) = Unit
    fun remove(key: String) = Unit
    fun undo(key: String) = Unit
}

/** A group's page over its controller, and the review of the draft in its place. */
@Composable
internal fun TeamGroupPage(viewModel: TeamViewModel, onBack: () -> Unit) {
    val page = viewModel.group ?: return
    val ui = page.shown()
    val actions = remember(page) {
        object : TeamGroupActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun search(query: String) {
                page.controller?.setQuery(query)
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun choices(query: String) {
                page.controller?.setChoices(query)
            }

            override fun add(email: String) {
                page.controller?.addPerson(email)
            }

            override fun remove(key: String) {
                page.controller?.removePerson(key)
            }

            override fun undo(key: String) {
                page.controller?.undoPerson(key)
            }

            override fun discard() {
                page.controller?.discardDraft()
            }

            override fun review() {
                page.controller?.review()
            }

            override fun confirm(id: Long) {
                page.controller?.confirmChange(id)
            }

            override fun close(id: Long) {
                page.controller?.closeChange(id)
            }

            override fun understood(id: Long, on: Boolean) {
                page.controller?.setChangeUnderstood(id, on)
            }

            override fun removeCheck(id: Long, key: String) {
                page.controller?.removeCheck(id, key)
            }

            override fun dropDeparted(id: Long) {
                page.controller?.dropDeparted(id)
            }
        }
    }
    val review = ui?.change?.takeIf { it.isReview }
    if (review != null) TeamRulesReviewFrame(review, actions) else TeamGroupFrame(ui, viewModel.hostState.now(), actions, onBack)
}

/** A group's people, each with Remove or, where the draft has done something with them, Undo. */
@Composable
internal fun TeamGroupFrame(ui: TeamGroupUi?, host: SidecarHostState, actions: TeamGroupActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    val content = ui != null && read.shown.body == KitBody.Content
    val edits = content && ui?.role != null && ui.editReasonId.isEmpty()
    val gone = stringResource(R.string.team_role_gone)
    val search = stringResource(R.string.team_group_search)
    val none = stringResource(if (ui?.query.orEmpty().isEmpty()) R.string.team_group_empty else R.string.bot_agents_no_match)
    val reason = ui?.editReasonId?.let { if (it == REASON_DIRECTORY) stringResource(R.string.team_rule_bad_directory) else teamReason(it) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val add = KitAction(stringResource(R.string.team_group_add), icon = Icons.Filled.Add, onClick = { adding = true })
    KitScreen(
        title = ui?.role?.let { teamChoiceName(it) } ?: stringResource(R.string.team_people),
        onBack = onBack,
        action = if (edits) add else null,
        foot = teamDraftFoot(ui?.draft?.takeIf { content }, actions),
    ) {
        KitWindowList(
            window = ui?.people ?: noGroupPeople,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = {},
            head = {
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                    if (ui == null) return@read
                    if (ui.role == null) {
                        block("gone") { KitMessage(gone) }
                        return@read
                    }
                    reason?.let { note(it, key = "reason") }
                    if (ui.showSearch) block("search") { KitListSearch(ui.query, search, actions::search) }
                    if (ui.people.rows.isEmpty()) block("none") { KitMessage(none) }
                }
            },
        ) { person -> TeamGroupPersonRow(person, edits, actions) }
    }
    if (adding && edits && ui != null) TeamGroupAddSheet(ui, actions) { adding = false }
}

private val noGroupPeople = KitWindow<TeamGroupPerson>(emptyList(), KitNewest.First)

/** An identity provider keeps the group (Sdk.SidecarTeamRuleProblemDirectory from the next binding on). */
private const val REASON_DIRECTORY = "directory_group"

@Composable
private fun TeamGroupPersonRow(person: TeamGroupPerson, edits: Boolean, actions: TeamGroupActions) {
    KitRow(
        title = teamPersonName(person.email),
        modifier = Modifier.semantics { isSensitiveData = true },
        supporting = kitFacts(
            teamMark(person.markId)?.let { stringResource(it) },
            if (person.me) stringResource(R.string.team_people_you) else null,
            teamPersonId(person.email, person.memberId),
            if (person.gone) stringResource(R.string.team_rule_person_gone) else null,
            teamAddressWarning(person.addressId),
        ),
        end = when {
            !edits -> KitEnd.None
            person.markId.isEmpty() -> KitEnd.Act(KitAction(stringResource(R.string.remove), onClick = { actions.remove(person.key) }))
            else -> KitEnd.Act(KitAction(stringResource(R.string.burner_undo), onClick = { actions.undo(person.key) }))
        },
    )
}

@Composable
private fun TeamGroupAddSheet(ui: TeamGroupUi, actions: TeamGroupActions, onDone: () -> Unit) {
    LaunchedEffect(Unit) { actions.choices("") }
    KitSheet(
        title = stringResource(R.string.team_group_add),
        onDismiss = onDone,
        foot = { KitButton(KitAction(stringResource(R.string.done), onClick = onDone), KitWeight.Primary, fill = true) },
    ) { TeamGroupAddContent(ui, actions) }
}

/** Whom of the Team to add. Somebody added stands in the list under the sheet, and here no more. */
@Composable
internal fun TeamGroupAddContent(ui: TeamGroupUi, actions: TeamGroupActions) {
    var text by remember { mutableStateOf(TextFieldValue()) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        KitSearch(
            value = text,
            onChange = {
                text = it
                actions.choices(it.text)
            },
            label = stringResource(R.string.team_group_search),
        )
        ui.problem?.let { KitMessage(teamProblem(it)) }
        if (ui.choices.isEmpty()) {
            if (ui.problem == null) KitMessage(stringResource(R.string.team_group_none))
        } else {
            KitGroup {
                ui.choices.forEach { person ->
                    TeamPartRow(person, KitEnd.Act(KitAction(stringResource(R.string.add), onClick = { actions.add(person.name) })))
                }
            }
        }
        if (ui.moreChoices) KitNote(stringResource(R.string.team_rules_more))
    }
}
