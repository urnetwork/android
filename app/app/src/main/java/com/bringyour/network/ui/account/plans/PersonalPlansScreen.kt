package com.bringyour.network.ui.account.plans

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.keys.ProviderKeyExits
import com.bringyour.network.ui.account.keys.ProviderKeyOver
import com.bringyour.network.ui.account.keys.ProviderKeyQuestion
import com.bringyour.network.ui.account.keys.ProviderKeysActions
import com.bringyour.network.ui.account.keys.ProviderKeysUi
import com.bringyour.network.ui.account.keys.ProviderKeysViewModel
import com.bringyour.network.ui.account.keys.isOver
import com.bringyour.network.ui.account.keys.providerKeys
import com.bringyour.network.ui.account.keys.providerKeysText
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.util.Locale

/** A6: the person's own plans, and under them their provider keys. */
@Composable
internal fun PlansScreen(
    onBack: () -> Unit,
    // a provider key whose page it opens on: Back leaves from there
    openKey: String? = null,
    viewModel: PersonalPlansViewModel = hiltViewModel(),
    keysViewModel: ProviderKeysViewModel = hiltViewModel(),
) {
    val host by viewModel.host.collectAsState()
    val ui = viewModel.page.shown() ?: PersonalPlansUi(read = pageReadOf(host))
    val keysUi = keysViewModel.page.shown() ?: ProviderKeysUi(read = pageReadOf(host))
    var exitsOf by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf(false) }
    val hasKeys = keysViewModel.page.controller != null
    LaunchedEffect(openKey, hasKeys) {
        if (openKey != null && hasKeys && !opened) {
            keysViewModel.openKey(openKey)
            opened = true
        }
    }
    if (exitsOf.isNotEmpty() && keysUi.page != null) {
        ProviderKeyExits(exitsOf, onBack = { exitsOf = "" })
    } else if (keysUi.isOver) {
        ProviderKeyOver(
            keysUi, keysViewModel, host,
            onBack = { if (openKey != null && openKey == keysUi.page?.row?.key) onBack() else keysViewModel.openKey("") },
            onExits = { exitsOf = it },
        )
    } else {
        PlansFrame(ui, viewModel, onBack, host, keys = keysUi, keysActions = keysViewModel)
    }
    ProviderKeyQuestion(keysUi, keysViewModel)
}

/** A6 over its values. */
@Composable
internal fun PlansFrame(
    ui: PersonalPlansUi,
    actions: PersonalPlansActions,
    onBack: () -> Unit,
    host: SidecarHostState = SidecarHostState.Online,
    // the person's own provider keys, under their plans
    keys: ProviderKeysUi? = null,
    keysActions: ProviderKeysActions? = null,
) {
    KitScreen(title = stringResource(R.string.account_plans), onBack = onBack) { PlanList(ui, actions, host, keys, keysActions) }
    ui.step?.let { PlanStep(it, actions) }
}

@Composable
private fun PlanList(
    ui: PersonalPlansUi,
    actions: PersonalPlansActions,
    host: SidecarHostState,
    keys: ProviderKeysUi?,
    keysActions: ProviderKeysActions?,
) {
    val locale = LocalConfiguration.current.locales[0]
    val failed = stringResource(R.string.plans_failed)
    val none = stringResource(R.string.plans_none)
    val words = pageWords(ui.read, host, empty = none, failed = failed)
    val keysText = providerKeysText()
    val keysWords = pageWords(keys?.read ?: ui.read, host, empty = keysText.failed, failed = keysText.failed)
    val here = stringResource(R.string.plans_this_device)
    val free = stringResource(R.string.plans_free)
    val links = LocalUriHandler.current
    KitColumn {
        note(here, key = "here")
        note(free, key = "free")
        read(ui.read.shown, words, actions::refresh, skeletonRows = 3) {
            if (ui.plans.isEmpty()) group("none") { KitRow(none, titleLines = KIT_WHOLE) }
            ui.plans.forEach { planGroup(it, ui, actions, links, locale) }
        }
        if (keys != null && keysActions != null) providerKeys(keys, keysActions, keysText, keysWords, locale)
    }
}

/** A plan: whose it is and how it stands, then what the sdk says can be done about it. */
private fun KitColumnScope.planGroup(plan: PersonalPlanUi, ui: PersonalPlansUi, actions: PersonalPlansActions, links: UriHandler, locale: Locale) {
    group("plan:" + plan.key) {
        // one act at a time on the page
        val free = ui.step == null
        val acts = planActs(plan, actions, links, free)
        val sending = ui.step?.plan == plan.key && ui.step.kind == Sdk.SidecarPersonalPlanStepSending
        KitRow(
            title = plan.name,
            pill = tierPill(plan.tierId),
            supporting = (listOfNotNull(plan.account.ifEmpty { null }) + planStateLines(plan, locale)).joinToString("\n").ifEmpty { null },
            end = when {
                sending -> KitEnd.Busy(stringResource(R.string.loading))
                acts.size == 1 -> KitEnd.Act(acts.single())
                else -> KitEnd.None
            },
        )
        if (1 < acts.size) {
            acts.forEach { KitRow(it.label, titleLines = KIT_WHOLE, danger = it.danger, enabled = it.enabled, end = KitEnd.Go(), onClick = it.onClick) }
        }
        if (plan.canSetBackground) {
            KitRow(
                stringResource(R.string.plans_background),
                titleLines = KIT_WHOLE,
                enabled = free,
                end = KitEnd.Switch(plan.background) { actions.setBackground(plan.key, it) },
            )
        }
        if (plan.canSetLimitWait) {
            KitRow(
                stringResource(R.string.plans_wait_limit),
                titleLines = KIT_WHOLE,
                enabled = free,
                end = KitEnd.Switch(plan.waitAtLimit) { actions.setLimitWait(plan.key, it) },
            )
        }
        plan.apps.forEach { app ->
            KitRow(
                app.name,
                supporting = stringResource(R.string.plans_gateway_title),
                enabled = free,
                end = KitEnd.Switch(app.allowed) { actions.setAllowed(plan.key, app.harness, it) },
            )
        }
    }
    // a plan that is switched off says so in its row
    if (plan.connectError.isNotEmpty() && plan.state != Sdk.SidecarPersonalPlanOff) {
        block("cant:" + plan.key) { KitNote(planErrorText(plan.connectError, plan.name, plan.company)) }
    }
    if (plan.appsWarn) {
        block("warn:" + plan.key) {
            KitNote(stringResource(R.string.plans_gateway_warning, plan.company))
            KitNote(stringResource(R.string.plans_gateway_recorded))
        }
    }
    if (ui.errorId.isNotEmpty() && ui.errorPlan == plan.key) {
        block("error:" + plan.key) {
            KitMessage(
                planErrorText(ui.errorId, plan.name, plan.company),
                action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError),
                inCard = true,
            )
        }
    }
}

/** Each thing to do that the row allows, the one that helps first. */
@Composable
private fun planActs(plan: PersonalPlanUi, actions: PersonalPlansActions, links: UriHandler, free: Boolean): List<KitAction> = listOfNotNull(
    if (!plan.canConnect) null else {
        val label = if (plan.knownAccount.isEmpty()) stringResource(R.string.plans_connect) else stringResource(R.string.plans_continue_as, plan.knownAccount)
        KitAction(label, enabled = free) { actions.connect(plan.key) }
    },
    if (!plan.canSignInAgain) null else KitAction(stringResource(R.string.plans_sign_in_again), enabled = free) { actions.connect(plan.key) },
    if (plan.usageUrl.isEmpty() || plan.state != Sdk.SidecarPersonalPlanLimited) {
        null
    } else {
        KitAction(stringResource(R.string.plans_manage_usage)) { runCatching { links.openUri(plan.usageUrl) } }
    },
    if (!plan.canTryAgain) null else KitAction(stringResource(R.string.plans_try_again), enabled = free) { actions.tryAgain(plan.key) },
    if (!plan.canUseAnother) null else KitAction(stringResource(R.string.plans_use_another), enabled = free) { actions.connectAnother(plan.key) },
    if (!plan.canDisconnect) null else KitAction(stringResource(R.string.plans_disconnect), danger = true, enabled = free) { actions.disconnect(plan.key) },
)

/** What is asked or shown on the way of an act. While it only waits, the row shows that. */
@Composable
internal fun PlanStep(step: PlanStepUi, actions: PersonalPlansActions) {
    when (step.kind) {
        Sdk.SidecarPersonalPlanStepConfirm, Sdk.SidecarPersonalPlanStepNotice -> {
            val question = planQuestion(step) ?: return
            KitConfirm(
                title = question.title,
                body = question.body,
                confirm = KitAction(question.button, danger = step.act == Sdk.SidecarPersonalPlanDisconnect) { actions.proceed(step.revision) },
                onDismiss = actions::cancel,
                extra = { PlanChanged(step) },
            )
        }
        Sdk.SidecarPersonalPlanStepAccount -> KitConfirm(
            title = step.planName,
            body = stringResource(R.string.plans_change_from, step.account) + "\n" + stringResource(R.string.plans_change_to, step.newAccount),
            confirm = KitAction(stringResource(R.string.plans_use_another)) { actions.proceed(step.revision) },
            onDismiss = actions::cancel,
            extra = { PlanChanged(step) },
        )
        Sdk.SidecarPersonalPlanStepDisclosure -> {
            val asked = rememberKitAsked(remember(step) { (listOf(step.text) + step.exposed + step.private).joinToString("\n") })
            KitSheet(
                title = step.planName,
                onDismiss = actions::cancel,
                foot = {
                    PlanChanged(step)
                    KitButton(
                        KitAction(stringResource(R.string.plans_continue_to, step.company), enabled = asked.read) { actions.proceed(step.revision) },
                        KitWeight.Primary,
                        fill = true,
                    )
                    KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::cancel), KitWeight.Text)
                },
                asked = asked,
            ) { PlanDisclosureLines(step) }
        }
        Sdk.SidecarPersonalPlanStepConnected -> {
            val over = { actions.proceed(step.revision) }
            KitSheet(
                title = step.planName,
                onDismiss = over,
                foot = { KitButton(KitAction(stringResource(R.string.plans_connected_done), onClick = over), KitWeight.Primary, fill = true) },
            ) { KitText(stringResource(R.string.plans_connected, step.planName), KitType.body, TextPrimary) }
        }
        Sdk.SidecarPersonalPlanStepBrowser, Sdk.SidecarPersonalPlanStepCode -> {
            val links = LocalUriHandler.current
            KitSheet(
                title = step.planName,
                onDismiss = actions::cancel,
                foot = {
                    if (step.kind == Sdk.SidecarPersonalPlanStepCode) {
                        KitButton(
                            KitAction(stringResource(R.string.plans_continue_to, step.company)) { runCatching { links.openUri(step.address) } },
                            KitWeight.Primary,
                            fill = true,
                        )
                    }
                    KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::cancel), KitWeight.Text)
                },
            ) {
                if (step.kind == Sdk.SidecarPersonalPlanStepCode) {
                    PlanCode(step)
                } else {
                    KitNote(stringResource(R.string.plans_signing_in_browser, step.company))
                    KitSkeleton(1)
                }
            }
        }
    }
}

@Composable
private fun PlanChanged(step: PlanStepUi) {
    if (step.changed) KitNote(stringResource(R.string.agent_prefs_moved))
}

/** The disclosure whole, in the words the core gives. */
@Composable
private fun PlanDisclosureLines(step: PlanStepUi) {
    KitText(step.text, KitType.body, TextPrimary)
    KitSectionTitle(stringResource(R.string.support_exposed))
    step.exposed.forEach { KitText(it, KitType.body, TextPrimary) }
    KitSectionTitle(stringResource(R.string.support_private))
    step.private.forEach { KitText(it, KitType.body, TextPrimary) }
}

/** A code to type at the company's address, in any browser. */
@Composable
private fun PlanCode(step: PlanStepUi) {
    val copy = rememberKitCopy()
    val copied = stringResource(R.string.copy)
    val locale = LocalConfiguration.current.locales[0]
    KitNote(stringResource(R.string.plans_device_code, step.address))
    Text(step.code, style = KitType.figure.copy(textDirection = TextDirection.Ltr), color = TextPrimary)
    if (0 < step.expireMillis) KitNote(kitFacts(stringResource(R.string.expires), planTime(step.expireMillis, locale)).orEmpty())
    KitButton(KitAction(copied) { copy(copied, step.code, true) }, KitWeight.Secondary, fill = true)
}
