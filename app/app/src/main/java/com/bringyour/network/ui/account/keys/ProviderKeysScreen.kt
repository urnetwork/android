package com.bringyour.network.ui.account.keys

import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.util.Locale

/*
 * The person's own provider keys (DESIGN-THIRD-PASS.md section 56): their part
 * of Account > Plans, a key's page, and the steps of an act. What is allowed
 * and what comes next is the sdk's controller's.
 */

/** Whether a key's page or a step of one stands in the place of the plans. */
internal val ProviderKeysUi.isOver: Boolean get() = page != null || step != null && step.kind != Sdk.SidecarProviderKeyStepConfirm

/** The page or the step that is open over the plans. */
@Composable
internal fun ProviderKeyOver(
    ui: ProviderKeysUi,
    actions: ProviderKeysActions,
    host: SidecarHostState,
    // from a key's page
    onBack: () -> Unit = { actions.openKey("") },
    onExits: ((String) -> Unit)? = null,
) {
    val step = ui.step
    if (step != null && step.kind != Sdk.SidecarProviderKeyStepConfirm) {
        BackHandler(onBack = actions::cancel)
        ProviderKeyStepPage(step, ui, actions)
    } else if (ui.page != null) {
        BackHandler(onBack = onBack)
        ProviderKeyPage(ui.page, ui, actions, host, onBack, onExits)
    }
}

/** The question before a key is removed, over whatever page asked it. */
@Composable
internal fun ProviderKeyQuestion(ui: ProviderKeysUi, actions: ProviderKeysActions) {
    val step = ui.step?.takeIf { it.kind == Sdk.SidecarProviderKeyStepConfirm } ?: return
    KitConfirm(
        title = stringResource(R.string.provider_key_remove_title, step.name),
        body = stringResource(R.string.provider_key_remove_body, step.reader()),
        confirm = KitAction(stringResource(R.string.remove), danger = true) { actions.proceed(step.revision) },
        onDismiss = actions::cancel,
        extra = { if (step.changed) KitNote(stringResource(R.string.agent_prefs_moved)) },
    )
}

/** The words of [providerKeys], which its column cannot read itself. */
internal class ProviderKeysText(val title: String, val about: String, val another: String, val failed: String)

@Composable
internal fun providerKeysText() = ProviderKeysText(
    title = stringResource(R.string.provider_keys_title),
    about = stringResource(R.string.provider_keys_about),
    another = stringResource(R.string.provider_keys_add_address),
    failed = stringResource(R.string.provider_keys_failed),
)

/** The keys under the plans: a row for each provider, and one that adds an address. */
internal fun KitColumnScope.providerKeys(
    ui: ProviderKeysUi,
    actions: ProviderKeysActions,
    text: ProviderKeysText,
    words: KitReadWords,
    locale: Locale,
) {
    title(text.title)
    if (ui.removedName.isNotEmpty()) block("keys:removed") { KeyRemoved(ui, actions) }
    if (ui.errorId.isNotEmpty() && ui.page == null) block("keys:error") { KeyError(ui, actions) }
    read(ui.read.shown, words, actions::refresh, key = "keys", skeletonRows = 5, skeletonLines = 1) {
        rows(ui.keys, { "key:" + it.key }) { KeyRow(it, actions, locale, free = ui.step == null) }
        if (ui.canAddAddress) {
            group("keys:another") { KitRow(text.another, enabled = ui.step == null, end = KitEnd.Go(), onClick = actions::addAddress) }
        }
    }
    note(text.about)
}

@Composable
private fun KeyRow(key: ProviderKeyUi, actions: ProviderKeysActions, locale: Locale, free: Boolean) {
    val state = keyStateWords(key)
    KitRow(
        title = key.name,
        pill = tierPill(key.tierId),
        supporting = kitFacts(state, keyMonthWords(key, locale)),
        enabled = free,
        end = if (key.canConnect) KitEnd.Act(KitAction(stringResource(R.string.plans_connect), enabled = free) { actions.connect(key.provider) }) else {
            KitEnd.Go(dot = KitDot.Caution.takeIf { key.notices.any(needsPerson::contains) })
        },
        onClick = if (key.canConnect) null else ({ actions.openKey(key.key) }),
    )
}

private val needsPerson = setOf(
    Sdk.SidecarProviderKeyNoticeTypeAgain, Sdk.SidecarProviderKeyNoticeRefused, Sdk.SidecarProviderKeyNoticeChoices, Sdk.SidecarProviderKeyNoticeFormer,
)

/** What removing can't do: the key still works until its provider deletes it. */
@Composable
private fun KeyRemoved(ui: ProviderKeysUi, actions: ProviderKeysActions) {
    val links = LocalUriHandler.current
    KitMessage(
        stringResource(R.string.provider_keys_removed, ui.removedName),
        action = if (ui.removedKeyPageUrl.isEmpty()) KitAction(stringResource(R.string.got_it), onClick = actions::clearError) else {
            KitAction(stringResource(R.string.provider_key_open, ui.removedName)) {
                runCatching { links.openUri(ui.removedKeyPageUrl) }
                actions.clearError()
            }
        },
        inCard = true,
    )
}

@Composable
private fun KeyError(ui: ProviderKeysUi, actions: ProviderKeysActions) {
    val name = ui.keys.firstOrNull { it.key == ui.errorKey }?.name.orEmpty()
    KitMessage(
        keyErrorWords(ui.errorId, name, most = ui.addressMaxCount),
        action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError),
        inCard = true,
    )
    ProviderSaid(name, ui.providerText)
}

/** The provider's own words, told apart from the app's. */
@Composable
internal fun ProviderSaid(name: String, text: String) {
    if (text.isEmpty()) return
    KitNote(stringResource(R.string.provider_key_said, name))
    Text(text, style = KitType.detail, color = TextPrimary)
}

/** One key: what waits on the person, its month, its models, what may use it, and what it was used for. */
@Composable
private fun ProviderKeyPage(
    page: ProviderKeyPageUi,
    ui: ProviderKeysUi,
    actions: ProviderKeysActions,
    host: SidecarHostState,
    onBack: () -> Unit,
    onExits: ((String) -> Unit)?,
) {
    val locale = LocalConfiguration.current.locales[0]
    val key = page.row
    val free = ui.step == null
    var allTime by rememberSaveable(key.key) { mutableStateOf(false) }
    val title = stringResource(R.string.provider_key_title, key.name)
    val limitNote = stringResource(R.string.provider_key_limit_exact, key.name)
    val unsettled = if (key.unsettledNanoUsd == 0L) null else {
        stringResource(R.string.provider_key_unsettled, kitMoney(key.unsettledNanoUsd, KitMoney.Balance, locale))
    }
    val limit = if (key.noLimit) stringResource(R.string.provide_share_no_limit) else kitMoney(key.limitNanoUsd, KitMoney.Balance, locale)
    val models = stringResource(R.string.models_title)
    val choose = stringResource(R.string.provider_key_choose)
    val used = stringResource(R.string.provider_key_usage)
    val programs = stringResource(R.string.programs_section_other)
    val programsNote = stringResource(if (page.apps.any { it.here && !it.allowed && !it.canAllow }) R.string.provider_key_error_needs_limit else R.string.provider_key_apps_note)
    val usageFailed = stringResource(R.string.provider_key_usage_failed)
    val usageWords = pageWords(page.usageRead, host, empty = stringResource(R.string.provider_key_usage_none), failed = usageFailed)
    KitScreen(
        title = title,
        onBack = onBack,
        overflow = listOfNotNull(
            KitAction(stringResource(R.string.plans_replace), enabled = free) { actions.replace(key.key) }.takeIf { key.canReplace },
            KitAction(stringResource(R.string.compute_pay_check), enabled = free) { actions.checkAgain(key.key) }.takeIf { key.canCheck },
            KitAction(stringResource(R.string.remove), danger = true, enabled = free) { actions.remove(key.key) }.takeIf { key.canRemove },
        ),
    ) {
        KitColumn {
            if (ui.errorId.isNotEmpty()) block("error") { KeyError(ui, actions) }
            key.notices.forEach { notice -> block("notice:$notice") { KeyNotice(notice, key, actions, locale, free) } }
            group("month") {
                KitRow(
                    stringResource(R.string.skills_spent),
                    end = KitEnd.Value(
                        key.spentNanoUsd?.let { stringResource(R.string.provider_key_about, kitMoney(it, KitMoney.Balance, locale)) }
                            ?: stringResource(R.string.provider_key_unknown),
                    ),
                )
                KitRow(
                    stringResource(R.string.skills_limit),
                    enabled = free,
                    end = if (key.canChoose) KitEnd.Go(limit) else KitEnd.Value(limit),
                    onClick = if (key.canChoose) ({ actions.choose(key.key) }) else null,
                )
            }
            if (unsettled != null) note(unsettled)
            if (!key.noLimit) note(limitNote)
            if (page.models.isNotEmpty()) {
                title(models, action = KitAction(choose, enabled = free) { actions.choose(key.key) }.takeIf { key.canChoose })
                rows(page.models, { "model:" + it.key }) { KitRow(it.title, supporting = keyPriceWords(it.price, locale)) }
            }
            if (page.apps.isNotEmpty()) {
                title(programs)
                rows(page.apps, { "app:" + it.key }) { KeyAppRow(it, key, actions, free) }
                note(programsNote)
            }
            title(used)
            read(page.usageRead.shown, usageWords, actions::refresh, key = "usage", skeletonRows = 2) {
                block("usage:when") {
                    KitChoice(
                        listOf(KitOption(false, stringResource(R.string.provider_key_this_month)), KitOption(true, stringResource(R.string.compute_window_all))),
                        allTime,
                        { allTime = it },
                    )
                }
                rows(page.usage, { "usage:" + it.key }) { KeyUsageRow(it, allTime, locale) }
            }
            group("more") {
                if (onExits != null) KitRow(stringResource(R.string.models_exits_title), end = KitEnd.Go(), onClick = { onExits(key.key) })
                KitRow(stringResource(R.string.provider_key_sees, key.name), enabled = free, end = KitEnd.Go(), onClick = { actions.readTerms(key.key) })
            }
        }
    }
}

/** One thing that is to be known of a key, with what the person can do about it. */
@Composable
private fun KeyNotice(notice: String, key: ProviderKeyUi, actions: ProviderKeysActions, locale: Locale, free: Boolean) {
    val replace = KitAction(stringResource(R.string.plans_replace), enabled = free && key.canReplace) { actions.replace(key.key) }
    when (notice) {
        Sdk.SidecarProviderKeyNoticeTypeAgain -> KitAttention(stringResource(R.string.provider_key_type_again), listOf(replace))
        Sdk.SidecarProviderKeyNoticeRefused -> KitAttention(stringResource(R.string.provider_key_refused, key.name), listOf(replace))
        Sdk.SidecarProviderKeyNoticeChoices -> KitAttention(
            stringResource(R.string.provider_key_choices),
            listOf(KitAction(stringResource(R.string.provider_key_choices_keep), enabled = free) { actions.answerChoices(key.key, key.revision, true) }),
            body = kitFacts(
                keyLimitWords(key.unconfirmedNoLimit, key.unconfirmedLimitNanoUsd, locale),
                pluralStringResource(R.plurals.models_allow_some, key.unconfirmedModelCount.toInt(), key.unconfirmedModelCount.toInt()),
            ),
            refuse = KitAction(stringResource(R.string.provider_key_choices_strict), enabled = free) { actions.answerChoices(key.key, key.revision, false) },
        )
        Sdk.SidecarProviderKeyNoticeFormer -> KitAttention(
            stringResource(R.string.provider_key_former, key.name),
            listOf(replace, KitAction(stringResource(R.string.provider_key_former_keep), enabled = free) { actions.keepKey(key.key, key.revision) }),
        )
        Sdk.SidecarProviderKeyNoticeWaiting -> KitMessage(stringResource(R.string.plans_waiting_for_copy), inCard = true)
        Sdk.SidecarProviderKeyNoticeUnchecked -> KitMessage(
            stringResource(R.string.provider_key_unchecked),
            action = KitAction(stringResource(R.string.compute_pay_check), enabled = free) { actions.checkAgain(key.key) }.takeIf { key.canCheck },
            inCard = true,
        )
        Sdk.SidecarProviderKeyNoticeOpen -> KitMessage(stringResource(R.string.provider_key_open_address), inCard = true)
        Sdk.SidecarProviderKeyNoticeUnpriced -> KitMessage(
            stringResource(R.string.provider_key_unpriced),
            action = KitAction(stringResource(R.string.provider_key_choose), enabled = free) { actions.choose(key.key) }.takeIf { key.canChoose },
            inCard = true,
        )
    }
}

@Composable
private fun KeyAppRow(app: KeyAppUi, key: ProviderKeyUi, actions: ProviderKeysActions, free: Boolean) {
    KitRow(
        title = if (app.here) app.name else stringResource(R.string.plans_gateway_row, app.name, app.deviceName.ifEmpty { stringResource(R.string.bot_sessions_another_device) }),
        enabled = free && (app.allowed || app.canAllow),
        // another computer's switch is turned there
        end = if (app.here) KitEnd.Switch(app.allowed) { actions.setAllowed(key.key, app.harness, it) } else {
            KitEnd.Value(stringResource(if (app.allowed) R.string.on else R.string.off))
        },
    )
}

@Composable
private fun KeyUsageRow(usage: KeyUsageUi, allTime: Boolean, locale: Locale) {
    val use = if (allTime) usage.allTime else usage.month
    KitRow(
        title = usage.name,
        supporting = kitFacts(
            stringResource(R.string.provider_key_tokens, kitCount(use.inputTokens), kitCount(use.outputTokens)),
            if (usage.notReported == 0L) null else stringResource(R.string.provider_key_not_reported, kitCount(usage.notReported)),
        ),
        end = KitEnd.Value(stringResource(R.string.provider_key_about, kitMoney(use.nanoUsd, KitMoney.Balance, locale))),
    )
}
