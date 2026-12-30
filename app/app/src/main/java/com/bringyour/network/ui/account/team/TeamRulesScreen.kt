package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.workDuration
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAsked
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWritten
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.devices.InboxKeysLosses
import com.bringyour.sdk.Sdk

/** What the pages of the access rules ask for. Only [confirm] and [confirmSign] change anything in the Team. */
internal interface TeamRulesActions : TeamDraftActions {
    fun refresh() = Unit
    fun search(query: String) = Unit
    fun older() = Unit
    // the key of a role, a group or a tag, "" for all
    fun list(of: String) = Unit
    fun openRule(key: String) = Unit
    fun openChange(key: String) = Unit
    fun openCheck() = Unit
    // asks for this person's signature of a waiting change as it stands now
    fun openSign(key: String) = Unit
    fun confirmSign(id: Long) = Unit
    fun closeSign(id: Long) = Unit
    fun openApprovals() = Unit
    // the person has looked at the rules that the device took
    fun seeTaken(key: String) = Unit
    fun ownSessions(on: Boolean) = Unit
    fun computerUnlock(on: Boolean) = Unit

    // what the person's draft does with a rule, by its key
    fun newRule(request: Boolean) = Unit
    fun editRule(key: String) = Unit
    fun removeRule(key: String) = Unit
    fun undoRule(key: String) = Unit
    fun keepConflict(key: String) = Unit
    fun moveRule(key: String, up: Boolean) = Unit

    // a policy of its own for a Team that follows the one every Team starts with
    fun startPolicy() = Unit
    fun searchAskers(query: String) = Unit
    fun searchHosts(query: String) = Unit
    fun asker(key: String) = Unit
    fun host(key: String) = Unit
    fun protocol(id: String) = Unit
    fun port(port: Long) = Unit
    fun check() = Unit
}

/** The access rules (TM7), and over them a rule, a waiting change or the check. */
@Composable
internal fun TeamRulesPage(viewModel: TeamViewModel, place: TeamPlace, onOpenApprovals: () -> Unit, onBack: () -> Unit) {
    val toApprovals by rememberUpdatedState(onOpenApprovals)
    val page = viewModel.rules
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamRulesActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun search(query: String) {
                page.controller?.setQuery(query)
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun list(of: String) = viewModel.listRules(of)

            override fun openRule(key: String) = viewModel.openRule(key)

            override fun openChange(key: String) = viewModel.openWaitingChange(key)

            override fun openCheck() = viewModel.open(TeamPlace.Check)

            override fun openApprovals() = toApprovals()

            override fun seeTaken(key: String) {
                page.controller?.seeRulesTaken(key)
            }

            override fun ownSessions(on: Boolean) {
                page.controller?.openOwnSessions(on)
            }

            override fun computerUnlock(on: Boolean) {
                page.controller?.openComputerUnlock(on)
            }

            override fun openSign(key: String) {
                page.controller?.openSign(key)
            }

            override fun confirmSign(id: Long) {
                page.controller?.confirmSign(id)
            }

            override fun closeSign(id: Long) {
                page.controller?.cancelSign(id)
            }

            override fun newRule(request: Boolean) {
                page.controller?.addRule(if (request) Sdk.SidecarTeamAccessRuleRequest else Sdk.SidecarTeamAccessRuleGrant)
            }

            override fun editRule(key: String) {
                page.controller?.editRule(key)
            }

            override fun removeRule(key: String) {
                page.controller?.removeRule(key)
            }

            override fun undoRule(key: String) {
                page.controller?.undoRule(key)
            }

            override fun keepConflict(key: String) {
                page.controller?.keepConflict(key)
            }

            override fun moveRule(key: String, up: Boolean) {
                if (up) page.controller?.moveRuleUp(key) else page.controller?.moveRuleDown(key)
            }

            override fun startPolicy() {
                page.controller?.startPolicy()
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

            override fun searchAskers(query: String) {
                page.controller?.setAskerQuery(query)
            }

            override fun searchHosts(query: String) {
                page.controller?.setHostQuery(query)
            }

            override fun asker(key: String) {
                page.controller?.setAsker(key)
            }

            override fun host(key: String) {
                page.controller?.setHost(key)
            }

            override fun protocol(id: String) {
                page.controller?.setProtocol(id)
            }

            override fun port(port: Long) {
                page.controller?.setPort(port)
            }

            override fun check() {
                page.controller?.check()
            }
        }
    }
    val edit = remember(viewModel) {
        object : TeamRuleEditActions {
            override fun name(text: String) {
                page.controller?.setRuleName(text)
            }

            override fun note(text: String) {
                page.controller?.setRuleNote(text)
            }

            override fun add(fieldId: String, text: String) {
                page.controller?.addRulePart(fieldId, text)
            }

            override fun remove(fieldId: String, text: String) {
                page.controller?.removeRulePart(fieldId, text)
            }

            override fun way(id: String, on: Boolean) {
                page.controller?.setRuleWay(id, on)
            }

            override fun expires(millis: Long) {
                page.controller?.setRuleExpires(millis)
            }

            override fun approverCount(count: Long) {
                page.controller?.setRuleApproverCount(count)
            }

            override fun maxDuration(millis: Long) {
                page.controller?.setRuleMaxDuration(millis)
            }

            override fun choices(fieldId: String, query: String) {
                page.controller?.setRuleChoices(fieldId, query)
            }

            override fun keep() {
                page.controller?.keepRule()
            }

            override fun leave() {
                page.controller?.closeRule()
            }
        }
    }
    LaunchedEffect(page.holder) { viewModel.rulesOpened() }
    val host = viewModel.hostState.now()
    // the list keeps its place while another page stands over it, and the check its port as the controller does
    val kept = rememberSaveableStateHolder()
    val review = ui?.change?.takeIf { it.isReview }
    val editor = ui?.editor
    if (review != null) {
        TeamRulesReviewFrame(review, actions)
        return
    }
    if (editor != null) {
        val rule = ui.rules.rows.firstOrNull { it.key == editor.rowKey }
        TeamRuleEditFrame(editor, rule?.let { teamRuleTitle(it) } ?: stringResource(R.string.team_rules_new), edit)
        return
    }
    when (place) {
        TeamPlace.Rule -> TeamRuleFrame(ui, viewModel.ruleKey, host, actions, onBack)
        TeamPlace.WaitingChange -> TeamWaitingChangeFrame(ui, viewModel.changeKey, host, actions, onBack)
        TeamPlace.Check -> kept.SaveableStateProvider(place) { TeamCheckFrame(ui, host, actions, onBack) }
        else -> kept.SaveableStateProvider(place) { TeamRulesFrame(ui, viewModel.rulesOf, host, actions, onBack) }
    }
    ui?.change?.let { TeamRulesChangeSheet(it, actions) }
}

/** The page of all rules in its frame, drawn from state alone. [of] is the role asked for, which the policy may have no more. */
@Composable
internal fun TeamRulesFrame(ui: TeamRulesUi?, of: String, host: SidecarHostState, actions: TeamRulesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    val lines = rulesWords(ui, of)
    var choosing by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val content = ui != null && read.shown.body == KitBody.Content
    val new = KitAction(stringResource(R.string.team_rules_new), icon = Icons.Filled.Add, onClick = { adding = true })
    KitScreen(
        title = stringResource(R.string.team_scope_policy),
        onBack = onBack,
        action = if (content && ui?.editReasonId?.isEmpty() == true) new else null,
        foot = teamDraftFoot(ui?.draft?.takeIf { content }, actions),
    ) {
        KitWindowList(
            window = ui?.rules ?: noRules,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = {},
            // the rules that open nothing before somebody approves come last, under these words
            groupTitle = { lines.request },
            head = {
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                    if (ui != null) rulesHead(ui, of, lines, actions) { choosing = true }
                }
            },
        ) { rule ->
            KitRow(
                title = teamRuleTitle(rule),
                titleLines = KIT_WHOLE,
                supporting = teamRuleSummary(rule),
                end = KitEnd.Go(),
                onClick = { actions.openRule(rule.key) },
            )
        }
    }
    if (adding) {
        TeamNewRuleSheet(onDismiss = { adding = false }) { request ->
            adding = false
            actions.newRule(request)
        }
    }
    if (choosing && ui != null) {
        val done = {
            choosing = false
            // the check chooses from the same list
            actions.searchAskers("")
        }
        TeamChoiceSheet(
            title = stringResource(R.string.team_rules_of),
            search = stringResource(R.string.team_roles_search),
            choices = ui.check.askers.filterNot { it.isDevice },
            more = ui.check.moreAskers,
            chosen = of,
            every = stringResource(R.string.team_rules_of_all),
            onSearch = actions::searchAskers,
            onChoose = {
                actions.list(it)
                done()
            },
            onDismiss = done,
        )
    }
}

private val noRules = KitWindow<TeamRuleRow>(emptyList(), KitNewest.First)

private class RulesWords(
    val defaultPolicy: String,
    val waiting: String,
    // "Changes like these need the signatures of 2 of the team's 3 admins.", null where one signs alone
    val takes: String?,
    val ownSessionsOff: String,
    val ownSessionsSome: String,
    val unlock: String,
    // what some rules say otherwise than the switch, null where none does
    val unlockRules: String?,
    val rules: String,
    val search: String,
    val request: String,
    val none: String,
    // what the policy has beside these rules, and who saved it
    val kept: String?,
    val tests: String?,
    val savedBy: String?,
)

@Composable
private fun rulesWords(ui: TeamRulesUi?, of: String) = RulesWords(
    defaultPolicy = stringResource(R.string.team_roles_default_policy),
    waiting = stringResource(R.string.other_device_pending),
    takes = ui?.takeIf { 1 < it.neededCount }?.let {
        stringResource(R.string.team_change_takes, kitCount(it.neededCount), kitCount(it.adminCount))
    },
    ownSessionsOff = stringResource(R.string.team_rules_own_sessions_off),
    ownSessionsSome = stringResource(R.string.team_rules_own_sessions_some),
    unlock = stringResource(R.string.team_rules_unlock_note),
    unlockRules = when {
        ui == null -> null
        ui.computerUnlock == Sdk.SidecarTeamUnlockSome -> stringResource(R.string.team_rules_unlock_some)
        ui.computerUnlock == Sdk.SidecarTeamUnlockOn && 0 < ui.computerUnlockRuleCount -> stringResource(R.string.team_rules_unlock_on_except)
        else -> null
    },
    rules = stringResource(R.string.team_rules_rules),
    search = stringResource(R.string.team_rules_search),
    request = stringResource(R.string.team_role_rule_request),
    none = stringResource(
        when {
            ui?.query.orEmpty().isNotEmpty() -> R.string.bot_agents_no_match
            of.isEmpty() -> R.string.team_rules_empty
            ui?.of == null -> R.string.team_role_gone
            else -> R.string.team_role_no_rules
        },
    ),
    kept = ui?.keptKeys?.ifEmpty { null }?.let { stringResource(R.string.team_rules_kept, teamSelectors(it)) },
    tests = ui?.testCount?.takeIf { 0 < it }?.let { stringResource(R.string.team_rules_tests, kitCount(it)) },
    savedBy = ui?.savedBy?.let { stringResource(R.string.team_rules_saved_by, teamSubjectNames(listOf(it), 1), pageDate(ui.savedAtMillis, time = true)) },
)

private fun KitColumnScope.rulesHead(ui: TeamRulesUi, of: String, words: RulesWords, actions: TeamRulesActions, onChoose: () -> Unit) {
    ui.taken?.let { taken -> block("taken:" + taken.key) { TeamRulesTakenCard(taken) { actions.seeTaken(taken.key) } } }
    if (!ui.hasPolicy) note(words.defaultPolicy)
    if (ui.editReasonId == Sdk.SidecarTeamRulesNoPolicy) {
        group("start") {
            KitRow(
                title = stringResource(R.string.team_rules_start),
                supporting = stringResource(R.string.team_rules_start_about),
                titleLines = KIT_WHOLE,
                end = KitEnd.Go(),
                onClick = actions::startPolicy,
            )
        }
    }
    if (ui.waiting.isNotEmpty()) {
        title(words.waiting, key = "title:waiting")
        rows(ui.waiting, key = { "waiting:" + it.key }) { change ->
            KitRow(
                title = teamChangeTitle(change),
                modifier = Modifier.semantics { isSensitiveData = true },
                supporting = teamChangeSummary(change),
                end = KitEnd.Go(),
                onClick = { actions.openChange(change.key) },
            )
        }
        words.takes?.let { note(it, key = "takes") }
    }
    group("check") { KitRow(stringResource(R.string.team_rules_check), end = KitEnd.Go(), onClick = actions::openCheck) }
    // an older core doesn't say how it stands
    if (ui.ownSessions.isNotEmpty()) {
        group("sessions") { TeamOwnSessionsRow(ui, actions::ownSessions) }
        note(words.ownSessionsOff, key = "sessions:off")
        if (ui.ownSessions == Sdk.SidecarTeamOwnSessionsSome) note(words.ownSessionsSome, key = "sessions:some")
    }
    if (ui.computerUnlock.isNotEmpty()) {
        group("unlock") { TeamUnlockRow(ui, actions::computerUnlock) }
        note(words.unlock, key = "unlock:about")
        words.unlockRules?.let { note(it, key = "unlock:rules") }
    }
    title(words.rules, key = "title:rules")
    group("of") {
        KitRow(
            title = stringResource(R.string.team_rules_of),
            end = KitEnd.Go(ui.of?.let { teamChoiceName(it) } ?: if (of.isEmpty()) stringResource(R.string.team_rules_of_all) else null),
            onClick = onChoose,
        )
    }
    // over the rules, since a long list has no end to put it under
    listOfNotNull(words.kept, words.tests, words.savedBy).ifEmpty { null }?.let { note(it.joinToString("\n"), key = "policy") }
    if (ui.showSearch) block("search") { KitListSearch(ui.query, words.search, actions::search) }
    if (ui.rules.rows.isEmpty()) block("none") { KitMessage(words.none) }
}

/** Whether people may open their own Bot sessions. Where rules let some people alone it is neither on nor off, and offers both. */
@Composable
private fun TeamOwnSessionsRow(ui: TeamRulesUi, onTurn: (Boolean) -> Unit) {
    val title = stringResource(R.string.team_rules_own_sessions)
    val some = ui.ownSessions == Sdk.SidecarTeamOwnSessionsSome
    val on = ui.ownSessions == Sdk.SidecarTeamOwnSessionsOn
    KitRow(
        title = title,
        titleLines = KIT_WHOLE,
        supporting = when (ui.ownSessionsReasonId) {
            Sdk.SidecarTeamOwnSessionsEnclavesOff -> stringResource(R.string.team_rules_enclaves_off)
            Sdk.SidecarTeamRulesNoPolicy -> stringResource(R.string.team_rules_no_policy)
            else -> teamReason(ui.ownSessionsReasonId)
        },
        end = when {
            ui.ownSessionsReasonId.isNotEmpty() -> if (some) KitEnd.None else KitEnd.Value(stringResource(if (on) R.string.on else R.string.off))
            some -> KitEnd.Menu(
                listOf(
                    KitAction(stringResource(R.string.team_rules_own_sessions_everyone), enabled = ui.change == null, onClick = { onTurn(true) }),
                    KitAction(stringResource(R.string.team_rules_own_sessions_nobody), enabled = ui.change == null, onClick = { onTurn(false) }),
                ),
                label = title,
            )
            else -> KitEnd.Switch(on, onTurn)
        },
        enabled = ui.ownSessionsReasonId.isNotEmpty() || ui.change == null,
    )
}

/** Whether a computer's own unlock approves what an agent on it asks for. Where only some rules take it, the switch is off. */
@Composable
private fun TeamUnlockRow(ui: TeamRulesUi, onTurn: (Boolean) -> Unit) {
    val on = ui.computerUnlock == Sdk.SidecarTeamUnlockOn
    val reasonId = ui.computerUnlockReasonId
    KitRow(
        title = stringResource(R.string.team_rules_unlock),
        titleLines = KIT_WHOLE,
        supporting = if (reasonId == Sdk.SidecarTeamRulesNoPolicy) stringResource(R.string.team_rules_no_policy) else teamReason(reasonId),
        end = if (reasonId.isEmpty()) KitEnd.Switch(on, onTurn) else KitEnd.Value(stringResource(if (on) R.string.on else R.string.off)),
        enabled = reasonId.isNotEmpty() || ui.change == null,
    )
}

// ---------------------------------------------------------------------- one rule

/** "Rule 3 · databases": its place among the rules of its kind, and the name that its writer gave it. */
@Composable
internal fun teamRuleTitle(rule: TeamRuleRow): String = kitFacts(
    stringResource(R.string.team_role_rule_number, kitCount(rule.number)),
    rule.name.ifEmpty { null }?.let(::pageName),
).orEmpty()

/** In a list of rules: what the draft does with it, who reaches what, with what, and whether it still counts. Its page has the rest. */
@Composable
private fun teamRuleSummary(rule: TeamRuleRow): String = listOfNotNull(
    teamMark(rule.markId)?.let { stringResource(it) },
    stringResource(R.string.team_rules_line, teamSelectors(rule.from), teamSelectors(rule.to)),
    kitFacts(
        teamSelectors(rule.allow),
        rule.ports.ifEmpty { null }?.let { stringResource(R.string.team_rules_ports, teamSelectors(it)) },
        if (rule.expired) stringResource(R.string.claim_expired) else null,
    ),
).joinToString("\n")

/** All that a rule says, its lists as the policy writes them. */
@Composable
internal fun teamRuleFacts(rule: TeamRuleRow): List<KitFact> {
    val locale = LocalConfiguration.current.locales[0]
    return listOfNotNull(
        selectorsFact(stringResource(R.string.approval_field_from), rule.from),
        selectorsFact(stringResource(R.string.approval_field_reaches), rule.to),
        selectorsFact(stringResource(R.string.approval_field_allows), rule.allow),
        selectorsFact(stringResource(R.string.approval_field_ports), rule.ports),
        selectorsFact(stringResource(R.string.team_rules_via), rule.via),
        selectorsFact(stringResource(R.string.team_rules_approvers), rule.approvers),
        // one is what a person expects
        if (1 < rule.approverCount) KitFact(stringResource(R.string.team_rules_approvals_needed), kitCount(rule.approverCount)) else null,
        if (0 < rule.maxDurationMillis) {
            KitFact(stringResource(R.string.team_rules_at_most), workDuration(rule.maxDurationMillis / 1000, locale))
        } else {
            null
        },
        when {
            rule.expired -> KitFact(stringResource(R.string.expires), stringResource(R.string.claim_expired))
            0 < rule.expiresMillis -> KitFact(stringResource(R.string.expires), pageDate(rule.expiresMillis, time = true))
            else -> null
        },
    )
}

private fun selectorsFact(label: String, selectors: List<String>): KitFact? =
    if (selectors.isEmpty()) null else KitFact(label, teamSelectors(selectors))

/** One rule, all of it. The policy may have it no more. */
@Composable
internal fun TeamRuleFrame(ui: TeamRulesUi?, key: String, host: SidecarHostState, actions: TeamRulesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    val rule = ui?.rules?.rows?.firstOrNull { it.key == key }
    val request = stringResource(R.string.team_role_rule_request)
    // a rule that is taken out, or that somebody else changed too, is only taken back
    val edits = rule != null && read.shown.body == KitBody.Content && ui?.editReasonId?.isEmpty() == true && rule.markId != MARK_REMOVED && rule.markId != MARK_CONFLICT
    val order = stringResource(R.string.team_rule_order)
    KitScreen(
        title = rule?.let { teamRuleTitle(it) } ?: stringResource(R.string.team_scope_policy),
        onBack = onBack,
        overflow = if (!edits || rule == null) emptyList() else listOf(
            KitAction(stringResource(R.string.bot_deadline_move_up), enabled = rule.canMoveUp, onClick = { actions.moveRule(key, up = true) }),
            KitAction(stringResource(R.string.team_rule_move_down), enabled = rule.canMoveDown, onClick = { actions.moveRule(key, up = false) }),
            KitAction(stringResource(R.string.remove), danger = true) {
                actions.removeRule(key)
                // one that was only in the draft has no page any more
                if (rule.markId == MARK_ADDED) onBack()
            },
        ),
        foot = if (!edits) null else {
            {
                KitButton(KitAction(stringResource(R.string.programs_edit), onClick = { actions.editRule(key) }), KitWeight.Primary, fill = true)
            }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                if (rule == null) {
                    block("gone") { KitMessage(stringResource(R.string.team_role_gone)) }
                    return@read
                }
                if (rule.markId.isNotEmpty()) block("mark") { TeamRuleMark(rule, actions, onBack) }
                if (rule.markId == MARK_MOVED) note(order, key = "order")
                if (rule.request) note(request, key = "request")
                group("facts") { KitFacts(teamRuleFacts(rule)) }
                if (rule.note.isNotEmpty()) note(pageWritten(rule.note), key = "written")
            }
        }
    }
}

/** What the person's draft does with the rule, and taking that back. */
@Composable
private fun TeamRuleMark(rule: TeamRuleRow, actions: TeamRulesActions, onBack: () -> Unit) {
    val conflict = rule.markId == MARK_CONFLICT
    val wantsChanged = conflict && rule.wantedId != MARK_REMOVED
    KitMessage(
        text = when {
            wantsChanged -> stringResource(R.string.team_rule_conflict_changed)
            conflict -> stringResource(R.string.team_rule_conflict_removed)
            else -> kitFacts(teamMark(rule.markId)?.let { stringResource(it) }, stringResource(R.string.team_rule_unsaved)).orEmpty()
        },
        action = KitAction(stringResource(R.string.burner_undo)) {
            actions.undoRule(rule.key)
            // nothing of these two is left to show
            if (conflict || rule.markId == MARK_ADDED) onBack()
        },
        inCard = true,
    )
    if (wantsChanged) {
        KitButton(
            KitAction(stringResource(R.string.team_rule_keep)) {
                actions.keepConflict(rule.key)
                onBack()
            },
            KitWeight.Secondary,
            fill = true,
        )
    }
}

// ------------------------------------------------------ a change that waits

/** What a waiting change does. */
@Composable
internal fun teamChangeTitle(change: TeamWaitingChange): String = stringResource(
    when (change.changeId) {
        Sdk.SidecarTeamChangeRoles -> R.string.team_change_roles
        Sdk.SidecarTeamChangeMemberAdmit -> R.string.team_change_member_admit
        Sdk.SidecarTeamChangeMemberRemove -> R.string.team_remove
        Sdk.SidecarTeamChangeDeviceAdmit -> R.string.team_change_device_admit
        Sdk.SidecarTeamChangeEnclaveAdmit -> R.string.team_change_enclave_admit
        Sdk.SidecarTeamChangeDeviceRevoke -> R.string.team_change_device_revoke
        Sdk.SidecarTeamChangeSuspend -> R.string.team_change_suspend
        Sdk.SidecarTeamChangeUnsuspend -> R.string.team_change_unsuspend
        Sdk.SidecarTeamChangeRecoveryCode -> R.string.team_change_recovery_code
        CHANGE_ROLE_RIGHTS -> R.string.team_change_role_rights
        Sdk.SidecarTeamChangeRoleFollow -> R.string.team_change_role_follow
        else -> R.string.team_change_other
    },
)

/** Whom or what it is about, of several people none, and how far it is. */
@Composable
private fun teamChangeSummary(change: TeamWaitingChange): String? = kitFacts(
    // an enclave has no name of its own: whose agents work on it says more
    if (change.changeId == Sdk.SidecarTeamChangeEnclaveAdmit) change.subject?.let { teamPersonName(it.email) }
    else (change.subject ?: change.roles.singleOrNull()?.person)?.let { teamSubjectName(it) },
    teamChangeSignatures(change),
)

@Composable
private fun teamChangeSignatures(change: TeamWaitingChange): String =
    stringResource(R.string.team_change_signatures, kitCount(change.signedCount), kitCount(change.neededCount))

/**
 * The rules that this device took after it was offline for long, above the
 * rules until the person has looked: since when it couldn't check, who signed
 * them, and what they allow beyond the rules it had.
 */
@Composable
private fun TeamRulesTakenCard(taken: TeamRulesTaken, onSeen: () -> Unit) {
    val signer = taken.signedBy?.let { signer ->
        val date = pageDate(taken.takenMillis, time = true)
        if (signer.recovery) {
            kitFacts(stringResource(R.string.team_change_recovery), date)
        } else {
            stringResource(R.string.team_rules_taken_signed, teamSubjectNames(listOf(signer), 1), date)
        }
    }
    val allows = stringResource(
        when {
            !taken.compared -> R.string.team_rules_taken_unknown
            taken.gains.isEmpty() -> R.string.team_rules_taken_same
            else -> R.string.team_rules_taken_more
        },
    )
    val body = if (taken.beforeMillis == 0L) {
        stringResource(R.string.team_rules_taken_body_unknown)
    } else {
        stringResource(R.string.team_rules_taken_body, pageDate(taken.beforeMillis))
    }
    KitGroup {
        KitRow(
            title = stringResource(R.string.team_rules_taken_title),
            modifier = Modifier.semantics { isSensitiveData = true },
            titleLines = KIT_WHOLE,
            supporting = listOfNotNull(body, signer, allows).joinToString("\n"),
        )
        if (taken.compared) {
            taken.gains.forEach { effect ->
                KitRow(
                    title = teamSubjectNames(effect.who, effect.whoCount),
                    modifier = Modifier.semantics { isSensitiveData = true },
                    titleLines = KIT_WHOLE,
                    supporting = teamEffect(effect),
                )
            }
            if (0 < taken.moreGainCount) {
                KitRow(title = stringResource(R.string.team_rules_effects_more, kitCount(taken.moreGainCount)), titleLines = KIT_WHOLE)
            }
        }
        if (taken.stepId == Sdk.SidecarTeamRulesTakenFailed) {
            KitRow(title = stringResource(R.string.team_rules_taken_failed), titleLines = KIT_WHOLE)
        }
        val working = taken.stepId == Sdk.SidecarTeamRulesTakenWorking
        Box(Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.s)) {
            KitButton(
                KitAction(stringResource(R.string.team_rules_taken_seen), enabled = !working, onClick = onSeen),
                KitWeight.Secondary,
                fill = true,
                busy = working,
            )
        }
    }
}

/** A person by their address, a device by its name. */
@Composable
internal fun teamSubjectName(subject: TeamSubject): String = when {
    subject.deviceId.isEmpty() -> teamPersonName(subject.email)
    subject.deviceName.isEmpty() -> stringResource(R.string.approval_field_device)
    else -> pageName(subject.deviceName)
}

/** Beside it: whose device, and an id where nothing else tells it apart. */
@Composable
private fun teamSubjectFacts(subject: TeamSubject): String? = kitFacts(
    if (subject.me) stringResource(R.string.team_people_you) else null,
    if (subject.deviceId.isEmpty() || subject.email.isEmpty()) null else pageAddress(subject.email),
    when {
        subject.deviceId.isEmpty() -> teamPersonId(subject.email, subject.memberId)
        subject.deviceName.isEmpty() -> teamShortId(subject.deviceId)
        else -> null
    },
)

/** The member whose agents work on an enclave, and which machine it is. */
@Composable
private fun teamEnclaveFacts(subject: TeamSubject): String = kitFacts(
    teamPersonName(subject.email),
    if (subject.me) stringResource(R.string.team_people_you) else null,
    teamPersonId(subject.email, subject.memberId),
    if (subject.deviceName.isEmpty()) teamShortId(subject.deviceId) else pageName(subject.deviceName),
).orEmpty()

/** All that a waiting change does. */
@Composable
private fun teamChangeFacts(change: TeamWaitingChange): List<KitFact> {
    val facts = mutableListOf<KitFact>()
    val enclave = change.changeId == Sdk.SidecarTeamChangeEnclaveAdmit
    if (enclave) change.subject?.let { facts += KitFact(stringResource(R.string.approval_field_member), teamEnclaveFacts(it)) }
    change.subject?.takeIf { !enclave }?.let { subject ->
        val label = if (subject.deviceId.isEmpty()) R.string.approval_field_member else R.string.approval_field_device
        facts += KitFact(stringResource(label), kitFacts(teamSubjectName(subject), teamSubjectFacts(subject)).orEmpty())
    }
    if (change.roleId.isNotEmpty()) facts += KitFact(stringResource(R.string.team_change_role), stringResource(teamRole(change.roleId)))
    if (change.roleName.isNotEmpty()) facts += KitFact(stringResource(R.string.team_change_role), pageName(change.roleName))
    selectorsFact(stringResource(R.string.team_change_tags), change.tags)?.let { facts += it }
    change.roles.forEach { move ->
        facts += KitFact(
            kitFacts(teamSubjectName(move.person), teamSubjectFacts(move.person)).orEmpty(),
            stringResource(R.string.team_change_from_to, stringResource(teamRole(move.beforeRoleId)), stringResource(teamRole(move.afterRoleId))),
        )
    }
    if (0 < change.neededAfter) {
        facts += KitFact(
            stringResource(R.string.team_change_needed),
            stringResource(R.string.team_change_from_to, kitCount(change.neededBefore), kitCount(change.neededAfter)),
        )
    }
    return facts
}

/**
 * A change that waits for another admin: what it does, who signed it, when it
 * ends, and this person's own signature, or why they can't give one. The page
 * is the question: what is signed is what stands on it, and Sign waits until
 * its end was on screen, again after it changed.
 */
@Composable
internal fun TeamWaitingChangeFrame(ui: TeamRulesUi?, key: String, host: SidecarHostState, actions: TeamRulesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    val change = ui?.waiting?.firstOrNull { it.key == key }
    val facts = change?.let { teamChangeFacts(it) }.orEmpty()
    val signatures = change?.let { teamChangeSignatures(it) }.orEmpty()
    val code = change?.takeIf { it.changeId == Sdk.SidecarTeamChangeRecoveryCode }
    val enclave = change?.takeIf { it.changeId == Sdk.SidecarTeamChangeEnclaveAdmit && it.reasonId != Sdk.SidecarTeamChangeNotShown }
    val enclaveKey = stringResource(R.string.team_change_enclave_key)
    val notes = listOfNotNull(
        change?.takeIf { it.changeId == Sdk.SidecarTeamChangeRoleFollow }?.let { teamFollowText(it) },
        if (enclave == null) null else stringResource(R.string.team_change_enclave_admit_body),
        enclave?.let { stringResource(R.string.team_change_enclave_until, pageDate(it.enclaveEndsMillis, time = true)) },
        if (code == null && change?.compromised == true) stringResource(R.string.team_change_compromised) else null,
        code?.let { stringResource(if (it.replaces) R.string.team_change_recovery_code_replaces else R.string.team_change_recovery_code_first) },
        if (code?.compromised == true) stringResource(R.string.team_change_recovery_code_compromised) else null,
        if (code == null) null else stringResource(R.string.team_change_recovery_code_body),
        if (change?.recoveryWait != true) null else {
            stringResource(if (change.recoveryOwner) R.string.team_change_recovery_wait_owner else R.string.team_change_recovery_wait)
        },
    ) + change?.roles.orEmpty().filter { it.addressId.isNotEmpty() || it.devices.isNotEmpty() }.map { move ->
        // under the facts, whose lines are short
        listOfNotNull(teamSubjectName(move.person), teamDeviceNames(move.devices), teamAddressWarning(move.addressId)).joinToString("\n")
    }
    // said once: at the foot where it is why this person can't sign yet
    val owner = if (change?.needsOwner == true && change.reasonId != REASON_OWNER_FIRST) stringResource(R.string.team_sign_owner_needed) else null
    val ends = change?.endsMillis?.takeIf { 0 < it }?.let { stringResource(R.string.team_change_ends, pageDate(it, time = true)) }
    // one that this page has no words for is nobody's to sign here
    val reasonId = if (change == null || change.sayable) change?.reasonId.orEmpty() else change.reasonId.ifEmpty { Sdk.SidecarTeamChangeNotShown }
    val sign = ui?.sign?.takeIf { it.key == key }
    val signed = sign?.stateId == Sdk.SidecarTeamStepDone
    val signs = change != null && reasonId.isEmpty() && !signed
    val loses = stringResource(R.string.team_loses_title)
    val losing = sign?.losing.orEmpty()
    val asked = if (!signs) null else rememberKitAskedPage(remember(change, losing, sign?.bySignIn) { "$change\n$losing\n${sign?.bySignIn}" })
    // a row that changed since is asked about anew
    LaunchedEffect(change, signs) { if (signs) actions.openSign(key) }
    val signId = sign?.id
    DisposableEffect(signId) { onDispose { signId?.let(actions::closeSign) } }
    val reason = when (reasonId) {
        Sdk.SidecarTeamChangeSigned -> stringResource(R.string.team_change_signed)
        Sdk.SidecarTeamChangeNotCounted -> stringResource(R.string.team_change_not_counted)
        Sdk.SidecarTeamChangeNotShown -> stringResource(R.string.team_change_not_shown)
        REASON_SUPERSEDED -> stringResource(R.string.team_sign_superseded)
        REASON_ALL_ADMINS -> stringResource(R.string.team_sign_all_admins)
        REASON_ON_APPROVALS -> stringResource(R.string.team_sign_on_approvals)
        REASON_NO_DEVICE -> stringResource(R.string.team_role_change_no_device)
        REASON_OWNER_FIRST -> stringResource(R.string.team_sign_owner_needed)
        // whose address it is stands on the page
        Sdk.SidecarTeamErrorAddressUnconfirmed -> stringResource(R.string.team_address_unconfirmed)
        // a signature that got no answer can be there all the same
        Sdk.SidecarTeamChangeNoAnswer -> stringResource(R.string.team_sign_no_answer)
        else -> teamReason(reasonId)
    }
    KitScreen(
        title = change?.let { teamChangeTitle(it) } ?: stringResource(R.string.other_device_pending),
        onBack = onBack,
        foot = when {
            read.shown.body != KitBody.Content || change == null || signed -> null
            signs && sign?.checking == true -> null
            signs -> {
                { TeamSignFoot(change, sign, read = asked?.read == true, actions) }
            }
            reason == null -> null
            reasonId == REASON_ON_APPROVALS -> {
                {
                    TeamFootNote(reason)
                    KitButton(KitAction(stringResource(R.string.other_device_review), onClick = actions::openApprovals), KitWeight.Primary, fill = true)
                }
            }
            else -> {
                { KitNote(reason) }
            }
        },
    ) {
        val content: KitColumnScope.() -> Unit = {
            read(read.shown, words, onRetry = actions::refresh) {
                if (signed) block("signed") { TeamSignedWords(sign?.signatureId.orEmpty(), stringResource(R.string.team_sign_done)) }
                if (change == null) {
                    // one that is in force now waits no more, which the words above say
                    if (!signed) block("gone") { KitMessage(stringResource(R.string.team_change_gone)) }
                    return@read
                }
                if (facts.isNotEmpty()) {
                    block("facts") { KitGroup(Modifier.semantics { isSensitiveData = true }) { KitFacts(facts) } }
                }
                if (change.changeId == CHANGE_ROLE_RIGHTS && change.sayable) block("rights") { TeamRightsMoves(change.rightsBefore, change.rightsAfter, change.rights) }
                notes.forEach { note(it) }
                if (sign?.checking == true) block("checking") { KitSkeleton(2) }
                if (sign != null && (losing.isNotEmpty() || sign.bySignIn)) block("losing") { TeamGroupLosing(losing, sign.bySignIn) }
                if (change.losses.isNotEmpty()) {
                    title(loses, key = "title:losses")
                    block("losses") { InboxKeysLosses(change.losses) }
                }
                if (enclave != null) {
                    title(enclaveKey, key = "title:key")
                    block("key") { KitCode(enclave.enclaveKeySha256) }
                }
                title(signatures, key = "title:signers")
                // two signatures can be one person's, from two devices
                rows(change.signers.withIndex().toList(), key = { "signer:" + it.index }) { (_, signer) -> TeamSignerRow(signer) }
                owner?.let { note(it, key = "owner") }
                ends?.let { note(it, key = "ends") }
            }
        }
        if (asked == null) KitColumn(content = content) else KitAskedPage(asked, content = content)
    }
}

/** Which group a role follows from then on, or that it stops following one. */
@Composable
private fun teamFollowText(change: TeamWaitingChange): String {
    val role = if (change.roleName.isNotEmpty()) pageName(change.roleName) else stringResource(teamRole(change.roleId))
    return if (change.follows) {
        stringResource(R.string.team_change_role_follow_to, role, pageName(change.followGroup))
    } else {
        stringResource(R.string.team_change_role_follow_none, role)
    }
}

// the reasons of plan/TEAM-ROLE-PAGES.md that the sdk names from its next binding on
private const val REASON_SUPERSEDED = "superseded"
private const val REASON_ALL_ADMINS = "all_admins"
private const val REASON_ON_APPROVALS = "on_approvals"
private const val REASON_NO_DEVICE = "no_device"
private const val REASON_OWNER_FIRST = "owner_first"

/** Sign, and over it what the signature does or why it wasn't given. [sign] is null until the core has the question. */
@Composable
private fun TeamSignFoot(change: TeamWaitingChange, sign: TeamSignUi?, read: Boolean, actions: TeamRulesActions) {
    if (sign?.stateId == Sdk.SidecarTeamStepFailed) {
        TeamFootNote(teamSignRefusal(sign.errorId, sign.presenceId))
        // a second signature is no way to find out whether the first one counts
        if (sign.errorId == Sdk.SidecarTeamErrorUnknown) return
        KitButton(KitAction(stringResource(R.string.try_again), onClick = { actions.openSign(change.key) }), KitWeight.Primary, fill = true)
        return
    }
    TeamFootNote(
        when {
            sign == null -> null
            sign.completes -> stringResource(R.string.team_sign_completes)
            0 < sign.missingAfter -> stringResource(R.string.team_sign_missing, kitCount(sign.missingAfter))
            else -> null
        },
    )
    KitButton(
        // the id that stands on the screen: a change that moved meanwhile signs nothing
        KitAction(
            stringResource(R.string.team_sign),
            enabled = sign?.stateId == Sdk.SidecarTeamStepConfirm && read,
            onClick = { sign?.let { actions.confirmSign(it.id) } },
        ),
        KitWeight.Primary,
        fill = true,
        busy = sign?.sending == true,
    )
}

/** Who signed, and on what. */
@Composable
private fun TeamSignerRow(signer: TeamSubject) {
    val byDevice = signer.email.isEmpty() && signer.deviceId.isNotEmpty()
    KitRow(
        title = if (byDevice) teamSubjectName(signer) else teamPersonName(signer.email),
        modifier = Modifier.semantics { isSensitiveData = true },
        supporting = kitFacts(
            if (signer.me) stringResource(R.string.team_people_you) else null,
            if (byDevice || signer.deviceName.isEmpty()) null else pageName(signer.deviceName),
            if (signer.recovery) stringResource(R.string.team_change_recovery) else null,
        ),
    )
}

// ------------------------------------------------------ a change of the rules

/** What a change of the rules adds and takes out, asked once, and then what became of it. */
@Composable
private fun TeamRulesChangeSheet(change: TeamRulesChangeUi, actions: TeamRulesActions) {
    val asked = teamRulesChangeAsked(change)
    KitSheet(
        title = stringResource(R.string.team_rules_change),
        onDismiss = { actions.close(change.id) },
        foot = { TeamRulesChangeFoot(change, asked?.read == true, actions) },
        asked = asked,
        content = { TeamRulesChangeContent(change) },
    )
}

/** All that Save agrees to; null where nothing is asked. */
@Composable
internal fun teamRulesChangeAsked(change: TeamRulesChangeUi): KitAsked<ScrollState>? =
    if (!change.asks) null else rememberKitAsked(
        remember(change) { listOf(change.id, change.changeId, change.added, change.removed, change.leftOut, change.pending).joinToString("\n") },
    )

@Composable
internal fun TeamRulesChangeFoot(change: TeamRulesChangeUi, read: Boolean, actions: TeamRulesActions) {
    val close = { actions.close(change.id) }
    if (!change.asks && !change.working) {
        KitButton(KitAction(stringResource(R.string.done), onClick = close), KitWeight.Primary, fill = true)
        return
    }
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !change.saving, onClick = close), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(
                    stringResource(
                        when (change.changeId) {
                            Sdk.SidecarTeamRulesUnlockOn -> R.string.turn_on
                            Sdk.SidecarTeamRulesUnlockOff -> R.string.turn_off
                            else -> R.string.save
                        },
                    ),
                    // nobody agrees to what this app can't say
                    enabled = change.stateId == Sdk.SidecarTeamRulesStepConfirm && read && teamRulesEffect(change.changeId) != null,
                    onClick = { actions.confirm(change.id) },
                ),
                KitWeight.Primary,
                fill = true,
                busy = change.saving,
            )
        },
    )
}

/** What a change does; null for one that this app has no words for. */
@StringRes
private fun teamRulesEffect(changeId: String): Int? = when (changeId) {
    Sdk.SidecarTeamRulesOwnSessionsOn -> R.string.team_rules_own_sessions
    Sdk.SidecarTeamRulesOwnSessionsOff -> R.string.team_rules_own_sessions_off
    Sdk.SidecarTeamRulesUnlockOn -> R.string.team_rules_unlock_ask_on
    Sdk.SidecarTeamRulesUnlockOff -> R.string.team_rules_unlock_ask_off
    else -> null
}

@Composable
internal fun TeamRulesChangeContent(change: TeamRulesChangeUi) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        when {
            change.working -> KitSkeleton(2)
            change.asks -> {
                KitMessage(stringResource(teamRulesEffect(change.changeId) ?: R.string.team_change_not_shown))
                TeamRulesText(stringResource(R.string.team_rules_added), change.added)
                TeamRulesText(stringResource(R.string.team_rules_removed), change.removed)
                if (change.pending.isNotEmpty()) {
                    KitSectionTitle(stringResource(R.string.team_rules_pending_title))
                    KitNote(stringResource(R.string.team_rules_pending))
                    TeamRecords(change.pending)
                }
                if (change.leftOut.isNotEmpty()) {
                    KitSectionTitle(stringResource(R.string.approval_field_left_out))
                    KitNote(stringResource(R.string.team_rules_left_out))
                    TeamRecords(change.leftOut)
                }
            }
            change.stateId == Sdk.SidecarTeamRulesStepDone -> KitMessage(stringResource(R.string.team_rules_saved))
            change.stateId == Sdk.SidecarTeamRulesStepChanged -> KitMessage(stringResource(R.string.team_rules_changed))
            else -> KitMessage(teamRulesFailure(change.errorId))
        }
    }
}

/** Why a change of the rules wasn't saved. */
@Composable
internal fun teamRulesFailure(errorId: String): String = stringResource(
    when (errorId) {
        Sdk.SidecarTeamRulesErrorDevice -> R.string.team_rules_not_here
        Sdk.SidecarTeamErrorRole -> R.string.team_reason_role
        Sdk.SidecarTeamOwnSessionsEnclavesOff -> R.string.team_rules_enclaves_off
        Sdk.SidecarTeamRulesNoPolicy -> R.string.team_rules_no_policy
        Sdk.SidecarTeamRulesErrorTests -> R.string.team_rules_tests_fail
        Sdk.SidecarViewNotBuilt -> R.string.coming_soon
        Sdk.SidecarViewUpdateRequired -> R.string.sidecar_update_required
        else -> R.string.storage_act_refused
    },
)

/** Rules exactly as the policy has them. */
@Composable
private fun TeamRulesText(title: String, rules: List<String>) {
    if (rules.isEmpty()) return
    KitSectionTitle(title)
    rules.forEach { KitCode(it) }
}

/** Settings by their name, each with who changed it. */
@Composable
internal fun TeamRecords(records: List<TeamLeftOut>) {
    KitGroup(Modifier.semantics { isSensitiveData = true }) {
        KitFacts(records.map { KitFact(teamRecordName(it.recordId), teamSubjectName(it.signer)) })
    }
}

@Composable
private fun teamRecordName(recordId: String): String = stringResource(
    when (recordId) {
        Sdk.SidecarTeamRecordServices -> R.string.team_rules_left_services
        Sdk.SidecarTeamRecordVersions -> R.string.team_rules_left_versions
        Sdk.SidecarTeamRecordPolicy -> R.string.team_scope_policy
        Sdk.SidecarTeamRecordBridge -> R.string.team_rules_left_bridge
        else -> R.string.team_rules_left_other
    },
)
