package com.bringyour.network.ui.burner.rules

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBlock
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class RulesViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val rules = sidecarPage(
        host, access, { sidecar, api -> sidecar.openMailRulesViewController(api) }, ::mailRulesController,
        isLoading = { it.read.isLoading },
    )
}

/** What Rules asks for. */
internal interface RulesActions {
    fun refresh() = Unit

    /** What the rule would do now, read before it is turned on. */
    fun preview(ruleId: String) = Unit

    /** Whether the rule may leave this list, now and later. */
    fun leave(key: String, leave: Boolean) = Unit
    fun more() = Unit
    fun turnOn(preview: MailRulePreviewUi) = Unit
    fun turnOff(ruleId: String) = Unit
    fun cancelPreview() = Unit
    fun clearError() = Unit
}

/** Mail tools > Rules: what a model on this device does by itself, each rule with its switch. */
@Composable
internal fun RulesScreen(viewModel: RulesViewModel, onBack: () -> Unit, open: (BurnerRoute) -> Unit, openModels: () -> Unit) {
    SecureWindow()
    val page = viewModel.rules
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : RulesActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun preview(ruleId: String) {
                page.controller?.preview(ruleId)
            }

            override fun leave(key: String, leave: Boolean) {
                page.controller?.leave(key, leave)
            }

            override fun more() {
                page.controller?.loadMore()
            }

            override fun turnOn(preview: MailRulePreviewUi) {
                page.controller?.turnOn(preview.ruleId, preview.version)
            }

            override fun turnOff(ruleId: String) {
                page.controller?.turnOff(ruleId)
            }

            override fun cancelPreview() {
                page.controller?.cancelPreview()
            }

            override fun clearError() {
                page.controller?.clearError()
            }
        }
    }
    RulesFrame(page.shown(), host, actions, onBack, open, openModels)
}

/** Rules, drawn from state alone, with the lists that one would leave beside it or over it. */
@Composable
internal fun RulesFrame(
    ui: RulesUi?,
    host: SidecarHostState,
    actions: RulesActions,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit = {},
    openModels: () -> Unit = {},
) {
    val preview = ui?.preview
    KitPanes(
        detail = if (preview == null) null else ({ RulePreview(preview, ui.errorId, host, actions) }),
        onCloseDetail = actions::cancelPreview,
    ) {
        val read = ui?.read ?: pageReadOf(host)
        val failed = stringResource(R.string.load_failed)
        val words = pageWords(read, host, empty = failed, failed = failed)
        KitScreen(title = stringResource(R.string.burner_rules), onBack = onBack) {
            KitColumn {
                if (preview == null) error(ui?.errorId.orEmpty(), actions)
                read(read.shown, words, onRetry = actions::refresh) {
                    val anyWorks = ui?.rules.orEmpty().any { it.working }
                    ui?.rules.orEmpty().forEach { rule(it, anyWorks, actions, open, openModels) }
                }
            }
        }
    }
}

/** One rule: its switch, what it does and never does, and what it did. */
private fun KitColumnScope.rule(rule: MailRuleUi, others: Boolean, actions: RulesActions, open: (BurnerRoute) -> Unit, openModels: () -> Unit) {
    val name = mailRuleName(rule.id) ?: return
    group("rule:" + rule.id) {
        val title = stringResource(name)
        KitRow(
            title = title,
            supporting = if (!rule.on) null else kitFacts(
                if (rule.todayCount == 0) null else pluralStringResource(R.plurals.burner_rule_today, rule.todayCount, rule.todayCount),
                if (rule.lastRunMillis == 0L) null else stringResource(R.string.burner_rule_last_run, pageTime(rule.lastRunMillis)),
            ),
            // turning it on asks first, with the lists it would leave
            end = KitEnd.Switch(rule.on, onChange = { if (it) actions.preview(rule.id) else actions.turnOff(rule.id) }, busy = rule.working || others && rule.notHereId.isEmpty()),
            enabled = if (rule.on) rule.canTurnOff else rule.canTurnOn,
        )
        // what it would leave now, as the switch shows it before it is turned on
        if (!rule.on && rule.canTurnOn) {
            KitRow(
                title = stringResource(R.string.burner_rule_see_lists),
                end = KitEnd.Go(),
                enabled = !rule.working,
                onClick = { actions.preview(rule.id) },
            )
        }
        if (0 < rule.doneCount) {
            KitRow(
                title = pluralStringResource(R.plurals.burner_rule_done, rule.doneCount, rule.doneCount),
                end = KitEnd.Go(),
                onClick = { open(BurnerRoute.Blocked(Sdk.SidecarMailBlockedFilterRule)) },
            )
        }
        if (rule.canGetModel) KitRow(title = stringResource(R.string.burner_rule_get_model), end = KitEnd.Go(), onClick = openModels)
    }
    block("rule:" + rule.id + ":about", KitBlock.Note) {
        if (rule.notHereId == Sdk.SidecarMailRuleModelUnread) {
            KitMessage(stringResource(R.string.burner_rule_model_unread), action = KitAction(stringResource(R.string.try_again), onClick = actions::refresh))
        } else {
            notHereWords(rule)?.let { KitNote(it) }
        }
        KitNote(stringResource(R.string.burner_rule_unopened_lists_line, rule.messageMinCount, rule.windowDays, rule.dayMaxCount))
        KitNote(stringResource(R.string.burner_rule_private))
        KitNote(stringResource(R.string.burner_rule_never))
    }
}

/** Why a rule doesn't run on this device, null where it does. */
@Composable
private fun notHereWords(rule: MailRuleUi): String? = when (rule.notHereId) {
    "" -> null
    // the row that downloads one says it
    Sdk.SidecarMailRuleModelNotReady -> if (rule.on) stringResource(R.string.burner_rule_no_model_on) else null
    else -> stringResource(if (rule.on) R.string.burner_rule_no_model_on else R.string.burner_rule_no_model)
}

/** The lists it would leave, each of which the person can take out, and then the one press that turns it on. */
@Composable
private fun RulePreview(preview: MailRulePreviewUi, errorId: String, host: SidecarHostState, actions: RulesActions) {
    val none = stringResource(R.string.burner_rule_none_today)
    val words = pageWords(preview.read, host, empty = none, failed = stringResource(R.string.load_failed))
    val line = stringResource(R.string.burner_rule_preview_line)
    val checking = if (preview.checkedCount < preview.toCheckCount) {
        stringResource(R.string.burner_rule_checking, preview.checkedCount, preview.toCheckCount)
    } else {
        null
    }
    val today = if (preview.todayCount == 0) null else pluralStringResource(R.plurals.burner_rule_today, preview.todayCount, preview.todayCount)
    val after = stringResource(R.string.burner_rule_after)
    val leave = stringResource(R.string.burner_rule_leave)
    KitScreen(
        title = stringResource(R.string.burner_rule_preview_title),
        onBack = actions::cancelPreview,
        foot = {
            KitButton(
                KitAction(
                    if (preview.leaveCount == 0) {
                        stringResource(R.string.turn_on)
                    } else {
                        pluralStringResource(R.plurals.burner_rule_turn_on_count, preview.leaveCount, preview.leaveCount)
                    },
                    enabled = preview.canTurnOn,
                ) { actions.turnOn(preview) },
                KitWeight.Primary,
                fill = true,
                busy = preview.working,
            )
        },
    ) {
        KitColumn {
            error(errorId, actions)
            note(line, key = "line")
            checking?.let { note(it, key = "checking") }
            read(preview.read.shown, words, onRetry = actions::refresh, skeletonRows = 5) {
                rows(preview.rows, key = { it.key }) { list ->
                    KitRow(
                        title = pageName(list.name.ifEmpty { list.address }),
                        supporting = listOfNotNull(
                            pageAddress(list.address).takeIf { list.name.isNotEmpty() && list.address.isNotEmpty() },
                            pluralStringResource(R.plurals.burner_rule_sender_line, list.messageCount, list.messageCount, pageDate(list.lastMillis)),
                        ).joinToString("\n"),
                        end = KitEnd.Switch(list.leave, onChange = { actions.leave(list.key, it) }, busy = preview.working),
                        // what its switch does, to a screen reader: the title is the list's
                        modifier = Modifier.semantics { onClick(leave, null) },
                    )
                }
                more(preview.more, words.failed, onMore = actions::more)
            }
            today?.let { note(it, key = "today") }
            note(after, key = "after")
        }
    }
}

/** Why the last act wasn't done, until the person has read it. */
private fun KitColumnScope.error(errorId: String, actions: RulesActions) {
    if (errorId.isEmpty()) return
    block("error") {
        KitMessage(
            stringResource(if (errorId == Sdk.SidecarMailRuleErrorChanged) R.string.burner_rule_changed else R.string.burner_rule_failed),
            action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError),
            inCard = true,
        )
    }
}
