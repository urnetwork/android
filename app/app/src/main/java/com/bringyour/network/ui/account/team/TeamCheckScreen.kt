package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitDotMark
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.sdk.Sdk

private const val ASKER = "asker"
private const val HOST = "host"

/** "Can this role reach that?" (TM7), answered by the policy that this device last checked, with the rule that the answer stands on. */
@Composable
internal fun TeamCheckFrame(ui: TeamRulesUi?, host: SidecarHostState, actions: TeamRulesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = teamPolicyWords(read, host)
    val check = ui?.check
    val content = check != null && read.shown.body == KitBody.Content
    val about = stringResource(R.string.team_rules_check_about)
    val same = stringResource(R.string.team_rules_check_same)
    val protocol = stringResource(R.string.team_rules_protocol)
    val aboutRole = stringResource(R.string.team_rules_about_role)
    val ruleTitle = check?.answer?.rule?.let { teamRuleTitle(it) }.orEmpty()
    val asOf = check?.answer?.asOfMillis?.takeIf { 0 < it }?.let { stringResource(R.string.go_app_last_seen, pageDate(it, time = true)) }
    // which of the two is being chosen
    var choosing by rememberSaveable { mutableStateOf("") }
    KitScreen(
        title = stringResource(R.string.team_rules_check),
        onBack = onBack,
        foot = if (!content || check == null) null else {
            {
                TeamFootNote(if (check.stateId == Sdk.SidecarTeamAccessCheckFailed) stringResource(R.string.team_rules_check_failed) else null)
                KitButton(
                    KitAction(stringResource(R.string.team_rules_check_run), enabled = check.canCheck, onClick = actions::check),
                    KitWeight.Primary,
                    fill = true,
                    busy = check.stateId == Sdk.SidecarTeamAccessCheckChecking,
                )
            }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (check == null) return@read
                note(about, key = "about")
                group("who") {
                    TeamChosenRow(stringResource(R.string.team_rules_check_who), check.asker) { choosing = ASKER }
                    TeamChosenRow(stringResource(R.string.team_rules_check_host), check.host) { choosing = HOST }
                }
                if (check.asker != null && check.asker.key == check.host?.key) note(same, key = "same")
                title(protocol, key = "title:protocol")
                block("protocol") {
                    KitChoice(
                        // names of protocols, the same in every language
                        options = listOf(KitOption(Sdk.SidecarTeamAccessTcp, "TCP"), KitOption(Sdk.SidecarTeamAccessUdp, "UDP")),
                        selected = check.protocolId,
                        onSelect = actions::protocol,
                    )
                }
                block("port") { TeamPortField(check.port, actions) }
                check.answer?.let { answer ->
                    group("answer") { TeamCheckAnswerCard(answer, check) }
                    answer.rule?.let { rule ->
                        title(ruleTitle, key = "title:rule")
                        group("rule") { KitFacts(teamRuleFacts(rule)) }
                    }
                    if (check.asker?.isDevice == false) note(aboutRole, key = "role")
                    asOf?.let { note(it, key = "as-of") }
                }
            }
        }
    }
    if (check == null) return
    // the next choice starts from all of them
    val done = {
        if (choosing == ASKER) actions.searchAskers("") else actions.searchHosts("")
        choosing = ""
    }
    when (choosing) {
        ASKER -> TeamChoiceSheet(
            title = stringResource(R.string.team_rules_check_who),
            search = stringResource(R.string.team_rules_check_search),
            choices = check.askers,
            more = check.moreAskers,
            chosen = check.asker?.key,
            onSearch = actions::searchAskers,
            onChoose = {
                actions.asker(it)
                done()
            },
            onDismiss = done,
        )
        HOST -> TeamChoiceSheet(
            title = stringResource(R.string.team_rules_check_host),
            search = stringResource(R.string.bridge_search_devices),
            choices = check.hosts,
            more = check.moreHosts,
            chosen = check.host?.key,
            onSearch = actions::searchHosts,
            onChoose = {
                actions.host(it)
                done()
            },
            onDismiss = done,
        )
    }
}

@Composable
private fun TeamChosenRow(title: String, chosen: TeamAccessChoice?, onChoose: () -> Unit) {
    KitRow(
        title = title,
        modifier = Modifier.semantics { isSensitiveData = true },
        end = KitEnd.Go(chosen?.let { teamChoiceName(it) } ?: stringResource(R.string.cloud_choose)),
        onClick = onChoose,
    )
}

/** A port. What stands in the field is the person's: a controller that opened since, with no [port], hears it again. */
@Composable
private fun TeamPortField(port: Long, actions: TeamRulesActions) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(if (port == 0L) "" else port.toString())) }
    LaunchedEffect(port) { if (port == 0L && teamPort(text.text) != 0L) actions.port(teamPort(text.text)) }
    val valid = text.text.isEmpty() || teamPort(text.text) != 0L
    URTextInput(
        value = text,
        onValueChange = { typed ->
            if (typed.text.length <= PORT_DIGITS && typed.text.all(Char::isDigit)) {
                val changed = typed.text != text.text
                text = typed
                if (changed) actions.port(teamPort(typed.text))
            }
        },
        label = stringResource(R.string.approval_field_port),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isValid = valid,
        supportingText = if (valid) null else stringResource(R.string.vless_error_port_invalid),
    )
}

private const val PORT_DIGITS = 5

/** The port that [text] names, in any language's digits; 0 for none. */
internal fun teamPort(text: String): Long = text.toLongOrNull()?.takeIf { it in Sdk.SidecarPortMin..Sdk.SidecarPortMax } ?: 0

/** The answer, why, and which of the two devices it is about. */
@Composable
private fun TeamCheckAnswerCard(answer: TeamCheckAnswer, check: TeamCheckUi) {
    val state = teamDeviceStands(answer.reasonId)
    KitRow(
        title = stringResource(
            when (answer.id) {
                Sdk.SidecarTeamAccessAllowed -> R.string.team_rules_allowed
                Sdk.SidecarTeamAccessDenied -> R.string.team_rules_denied
                else -> R.string.team_rules_unknown
            },
        ),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        titleLines = KIT_WHOLE,
        supporting = when (answer.reasonId) {
            Sdk.SidecarTeamAccessReasonRule -> stringResource(if (answer.granted) R.string.team_rules_why_approved else R.string.team_rules_why_rule)
            Sdk.SidecarTeamAccessReasonNoRule -> stringResource(R.string.team_rules_why_none)
            Sdk.SidecarTeamAccessReasonOwnDevices -> stringResource(R.string.team_rules_why_own_devices)
            Sdk.SidecarTeamAccessReasonShared -> stringResource(R.string.team_rules_why_shared)
            Sdk.SidecarTeamAccessReasonSealed -> stringResource(R.string.team_rules_why_sealed)
            Sdk.SidecarTeamAccessNotHeld -> stringResource(R.string.team_roles_not_held)
            Sdk.SidecarTeamAccessUpgrade -> stringResource(R.string.team_roles_upgrade)
            Sdk.SidecarTeamAccessForked -> stringResource(R.string.team_roles_forked)
            // of a reason that this app has no words for the answer stands alone
            else -> if (state == null) null else stringResource(R.string.team_rules_why_device)
        },
        leading = {
            KitDotMark(
                when (answer.id) {
                    Sdk.SidecarTeamAccessAllowed -> KitDot.Good
                    Sdk.SidecarTeamAccessDenied -> KitDot.Idle
                    else -> KitDot.Caution
                },
            )
        },
    )
    val device = if (answer.ofHost) check.host else check.asker
    if (state != null && device != null) KitFacts(listOf(KitFact(teamChoiceName(device), state)))
}

/** What keeps a device out; null for a reason that is no device's. */
@Composable
private fun teamDeviceStands(reasonId: String): String? = when (reasonId) {
    Sdk.SidecarTeamAccessReasonUnadmitted -> stringResource(R.string.team_rules_not_let_in)
    Sdk.SidecarTeamAccessReasonRevoked -> stringResource(R.string.other_device_revoked)
    Sdk.SidecarTeamAccessReasonExpired -> stringResource(R.string.claim_expired)
    Sdk.SidecarTeamAccessReasonParked -> stringResource(R.string.bot_wait_parked)
    Sdk.SidecarTeamAccessReasonSuspended -> stringResource(R.string.connections_suspended)
    else -> null
}

// ---------------------------------------------------------- whom to choose

/** A built-in role in words, or a group's, a tag's or a device's own name. */
@Composable
internal fun teamChoiceName(choice: TeamAccessChoice): String = when {
    choice.kindId == Sdk.SidecarTeamAccessBuiltIn -> stringResource(teamRole(choice.roleId))
    choice.name.isEmpty() -> stringResource(R.string.approval_field_device)
    else -> pageName(choice.name)
}

/** What it is, which tells two of one name apart. */
@Composable
private fun teamChoiceFacts(choice: TeamAccessChoice): String? = when (choice.kindId) {
    Sdk.SidecarTeamAccessGroup -> stringResource(R.string.approval_field_group)
    Sdk.SidecarTeamAccessTag -> stringResource(R.string.team_role_tag)
    Sdk.SidecarTeamAccessDevice -> kitFacts(
        choice.email.ifEmpty { null }?.let(::pageAddress),
        choice.address.ifEmpty { null }?.let(::pageAddress),
        if (choice.name.isEmpty()) teamShortId(choice.key) else null,
    )
    else -> null
}

/** One of the Team's roles, groups, tags or devices. The sdk gives the first of them, and a search the others. */
@Composable
internal fun TeamChoiceSheet(
    title: String,
    search: String,
    choices: List<TeamAccessChoice>,
    more: Boolean,
    // the chosen one's key, "" for every one of them and null for none yet
    chosen: String?,
    onSearch: (String) -> Unit,
    onChoose: (String) -> Unit,
    onDismiss: () -> Unit,
    // the words of the row that chooses all
    every: String? = null,
) {
    KitSheet(title = title, onDismiss = onDismiss) {
        TeamChoiceContent(search, choices, more, chosen, onSearch, onChoose, every)
    }
}

/** A [TeamChoiceSheet]'s inside, apart for a screenshot. */
@Composable
internal fun TeamChoiceContent(
    search: String,
    choices: List<TeamAccessChoice>,
    more: Boolean,
    chosen: String?,
    onSearch: (String) -> Unit,
    onChoose: (String) -> Unit,
    every: String? = null,
) {
    var text by remember { mutableStateOf(TextFieldValue()) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (more || text.text.isNotEmpty()) {
            KitSearch(
                value = text,
                onChange = {
                    text = it
                    onSearch(it.text)
                },
                label = search,
            )
        }
        if (every != null && text.text.isEmpty()) {
            KitGroup { KitRow(every, titleLines = KIT_WHOLE, end = KitEnd.Choice(chosen == ""), onClick = { onChoose("") }) }
        }
        if (choices.isEmpty()) {
            KitMessage(stringResource(R.string.bot_agents_no_match))
        } else {
            KitGroup {
                choices.forEach { choice ->
                    KitRow(
                        title = teamChoiceName(choice),
                        modifier = Modifier.semantics { isSensitiveData = true },
                        titleLines = KIT_WHOLE,
                        supporting = teamChoiceFacts(choice),
                        end = KitEnd.Choice(choice.key == chosen),
                        onClick = { onChoose(choice.key) },
                    )
                }
            }
        }
        if (more) KitNote(stringResource(R.string.team_rules_more))
    }
}
