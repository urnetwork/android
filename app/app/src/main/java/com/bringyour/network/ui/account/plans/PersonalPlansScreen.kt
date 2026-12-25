package com.bringyour.network.ui.account.plans

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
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
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitActions
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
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
import java.text.NumberFormat
import java.util.Locale

/** A6, and with [googleOnly] T61 alone, for an entry that is about Google AI. */
@Composable
internal fun PlansScreen(
    onBack: () -> Unit,
    googleOnly: Boolean = false,
    // a provider key whose page it opens on: Back leaves from there
    openKey: String? = null,
    viewModel: PersonalPlansViewModel = hiltViewModel(),
    keysViewModel: ProviderKeysViewModel = hiltViewModel(),
) {
    val host by viewModel.host.collectAsState()
    val ui = viewModel.page.shown() ?: PersonalPlansUi(read = pageReadOf(host))
    if (googleOnly) {
        // Google's Connect opens the machines once the plans are read, and again for the controller after a long absence
        val controller = viewModel.page.controller
        var asked by remember(controller) { mutableStateOf(false) }
        LaunchedEffect(controller, ui.plans.isEmpty(), ui.machinesOpen) {
            if (ui.machinesOpen) asked = true else if (asked) onBack() else viewModel.connect(Sdk.SidecarPersonalPlanGoogle)
        }
    }
    if (googleOnly) {
        PlansFrame(ui, viewModel, onBack, googleOnly = true, host)
        return
    }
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
        PlansFrame(ui, viewModel, onBack, host = host, keys = keysUi, keysActions = keysViewModel)
    }
    ProviderKeyQuestion(keysUi, keysViewModel)
}

/** A6 or T61 over their values. */
@Composable
internal fun PlansFrame(
    ui: PersonalPlansUi,
    actions: PersonalPlansActions,
    onBack: () -> Unit,
    googleOnly: Boolean = false,
    host: SidecarHostState = SidecarHostState.Online,
    // the person's own provider keys, under their plans
    keys: ProviderKeysUi? = null,
    keysActions: ProviderKeysActions? = null,
) {
    if (googleOnly || ui.machinesOpen) {
        KitScreen(
            title = stringResource(R.string.google_plan_title),
            onBack = { if (googleOnly) onBack() else actions.closeMachines() },
        ) { PlanMachines(ui, actions, host) }
    } else {
        KitScreen(title = stringResource(R.string.account_plans), onBack = onBack) { PlanList(ui, actions, host, keys, keysActions) }
    }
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
    val words = pageWords(ui.read, host, empty = failed, failed = failed)
    val keysText = providerKeysText()
    val keysWords = pageWords(keys?.read ?: ui.read, host, empty = keysText.failed, failed = keysText.failed)
    KitColumn {
        read(ui.read.shown, words, actions::refresh, skeletonRows = 3) {
            ui.plans.forEach { planGroup(it, ui, actions, locale) }
        }
        if (keys != null && keysActions != null) providerKeys(keys, keysActions, keysText, keysWords, locale)
    }
}

/** A plan: whose it is and how it stands, then the one thing to do about it. */
private fun KitColumnScope.planGroup(plan: PersonalPlanUi, ui: PersonalPlansUi, actions: PersonalPlansActions, locale: Locale) {
    group("plan:" + plan.key) {
        // one act at a time on the page
        val free = ui.step == null
        KitRow(
            title = plan.name,
            pill = tierPill(plan.tierId),
            supporting = kitFacts(plan.account.ifEmpty { null }, planStateWords(plan, locale)),
            end = when {
                ui.step?.plan == plan.key && ui.step.kind == Sdk.SidecarPersonalPlanStepSending -> KitEnd.Busy(stringResource(R.string.loading))
                plan.canConnect -> KitEnd.Act(
                    KitAction(
                        stringResource(if (plan.state == Sdk.SidecarPersonalPlanWaiting) R.string.plans_sign_in_here else R.string.plans_connect),
                        enabled = free && plan.connectError.isEmpty(),
                    ) { actions.connect(plan.key) },
                )
                plan.canReplace || plan.canDisconnect -> KitEnd.Menu(
                    listOfNotNull(
                        KitAction(stringResource(R.string.plans_replace), enabled = free && plan.connectError.isEmpty()) { actions.replace(plan.key) }
                            .takeIf { plan.canReplace },
                        KitAction(stringResource(R.string.plans_disconnect), danger = true, enabled = free) { actions.disconnect(plan.key) }
                            .takeIf { plan.canDisconnect },
                    ),
                    plan.name,
                )
                else -> KitEnd.None
            },
        )
        plan.machines.forEach { MachineRow(it, actions, free, ofPlan = true) }
        if (plan.state == Sdk.SidecarPersonalPlanLimited || plan.waitAtLimit) {
            KitRow(
                stringResource(R.string.plans_wait_limit),
                enabled = free,
                end = KitEnd.Switch(plan.waitAtLimit) { actions.setLimitWait(plan.key, it) },
            )
        }
        plan.apps.forEach { app ->
            val on = stringResource(if (app.allowed) R.string.on else R.string.off)
            KitRow(
                stringResource(R.string.plans_gateway_row, app.name, app.deviceName.ifEmpty { stringResource(R.string.bot_sessions_another_device) }),
                supporting = stringResource(R.string.plans_gateway_title),
                enabled = free,
                // another computer's switch is turned there
                end = if (app.here) KitEnd.Switch(app.allowed) { actions.setAllowed(plan.key, app.harness, it) } else KitEnd.Value(on),
            )
        }
    }
    if ((plan.canConnect || plan.canReplace) && plan.connectError.isNotEmpty()) {
        block("cant:" + plan.key) { KitNote(planErrorText(plan.connectError, plan.name, plan.company)) }
    }
    if (plan.appsWarn) {
        block("warn:" + plan.key) {
            KitNote(stringResource(R.string.plans_gateway_warning, plan.company))
            KitNote(stringResource(R.string.plans_gateway_recorded))
        }
    }
    if (ui.errorId.isNotEmpty() && ui.errorPlan == plan.key && ui.errorMachine.isEmpty()) {
        block("error:" + plan.key) { PlanError(planErrorText(ui.errorId, plan.name, plan.company), actions) }
    }
}

@Composable
private fun PlanError(text: String, actions: PersonalPlansActions) {
    KitMessage(text, action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError), inCard = true)
}

/** T61: where Antigravity runs, each with the one thing it needs. */
@Composable
private fun PlanMachines(ui: PersonalPlansUi, actions: PersonalPlansActions, host: SidecarHostState) {
    val google = ui.plans.firstOrNull { it.key == Sdk.SidecarPersonalPlanGoogle }
    val failed = stringResource(R.string.plans_failed)
    val words = pageWords(ui.machinesRead, host, empty = stringResource(R.string.google_plan_no_machine), failed = failed)
    val where = stringResource(R.string.google_plan_where)
    val footer = stringResource(R.string.google_plan_footer)
    val links = LocalUriHandler.current
    var search by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    // the words outlive the app's process, the search doesn't
    LaunchedEffect(Unit) { if (search.text.isNotEmpty()) actions.setMachineQuery(search.text) }
    KitColumn {
        if (ui.errorId.isNotEmpty()) {
            block("error") { PlanError(planErrorText(ui.errorId, google?.name ?: "Google AI", google?.company ?: "Google"), actions) }
        }
        read(ui.machinesRead.shown, words, actions::refresh, skeletonRows = 3) {
            title(where)
            if (12 < ui.machineCount || search.text.isNotEmpty()) {
                block("search") {
                    KitSearch(
                        search,
                        onChange = {
                            val changed = it.text != search.text
                            search = it
                            if (changed) actions.setMachineQuery(it.text)
                        },
                        label = stringResource(R.string.burner_search_title),
                    )
                }
            }
            rows(ui.machines, { "machine:" + it.key }) { MachineRow(it, actions, free = ui.step == null, ofPlan = false) }
            more(if (ui.moreMachines) KitMore.Ready else KitMore.End, failed, "machines:more", actions::loadMoreMachines)
            if (ui.machines.any { !it.enclave && (it.state == Sdk.SidecarPlanMachineNotFound || it.state == Sdk.SidecarPlanMachineTooOld) }) {
                group("install") {
                    KitRow(stringResource(R.string.learn_more), end = KitEnd.Go(), onClick = { runCatching { links.openUri("https://antigravity.google/docs/install/") } })
                }
            }
        }
        note(footer)
    }
}

@Composable
private fun MachineRow(machine: PlanMachineUi, actions: PersonalPlansActions, free: Boolean, ofPlan: Boolean) {
    val locale = LocalConfiguration.current.locales[0]
    val acts = listOfNotNull(
        Sdk.SidecarPlanMachineSignIn.takeIf { machine.canSignIn },
        Sdk.SidecarPlanMachineSetup.takeIf { machine.canSetUp },
        (if (machine.sandbox) Sdk.SidecarPlanMachineSandboxOff else Sdk.SidecarPlanMachineSandboxOn).takeIf { machine.canSetSandbox && !ofPlan },
        Sdk.SidecarPlanMachineDisconnect.takeIf { machine.canDisconnect },
    ).map { act ->
        KitAction(planMachineActWords(act), danger = act == Sdk.SidecarPlanMachineDisconnect, enabled = free) { actions.askMachine(machine.key, act) }
    }
    KitRow(
        title = machine.name,
        supporting = planMachineFacts(machine),
        end = when (acts.size) {
            0 -> KitEnd.None
            1 -> KitEnd.Act(acts.single())
            else -> KitEnd.Menu(acts, machine.name)
        },
    )
    machine.limits.forEach { limit ->
        val left = remember(limit.leftBasisPoints, locale) { NumberFormat.getPercentInstance(locale).format(limit.leftBasisPoints / 10_000.0) }
        KitRow(
            kitFacts(limit.group, limit.window).orEmpty(),
            supporting = stringResource(R.string.google_plan_remaining, left, planTime(limit.resetMillis, locale)),
        )
    }
    if (!ofPlan && machine.models.isNotEmpty()) KitRow(machine.models.joinToString(", "))
}

/** What is asked or shown on the way of an act. While it only waits, the row shows that. */
@Composable
private fun PlanStep(step: PlanStepUi, actions: PersonalPlansActions) {
    when (step.kind) {
        Sdk.SidecarPersonalPlanStepConfirm, Sdk.SidecarPersonalPlanStepNotice -> {
            val question = if (step.kind == Sdk.SidecarPersonalPlanStepNotice) {
                PlanQuestion(step.planName, step.text.ifEmpty { stringResource(R.string.plans_grok_notice) }, stringResource(R.string.continue_txt))
            } else {
                planQuestion(step)
            }
            KitConfirm(
                title = question.title,
                body = question.body,
                confirm = KitAction(question.button, danger = step.act == Sdk.SidecarPersonalPlanDisconnect || step.act == Sdk.SidecarPlanMachineDisconnect) {
                    actions.proceed(step.revision)
                },
                onDismiss = actions::cancel,
                extra = { PlanChanged(step) },
            )
        }
        Sdk.SidecarPersonalPlanStepAccount -> KitConfirm(
            title = stringResource(R.string.plans_replace_title, step.planName),
            body = stringResource(R.string.plans_disconnect_body, step.company),
            confirm = KitAction(stringResource(R.string.plans_replace), danger = true) { actions.proceed(step.revision) },
            onDismiss = actions::cancel,
            extra = {
                KitNote(stringResource(R.string.plans_change_from, step.account))
                KitNote(stringResource(R.string.plans_change_to, step.newAccount))
            },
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
        Sdk.SidecarPersonalPlanStepBrowser, Sdk.SidecarPersonalPlanStepCode, Sdk.SidecarPersonalPlanStepRelay -> KitSheet(
            title = step.machineName.ifEmpty { step.planName },
            onDismiss = actions::cancel,
            foot = { KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::cancel), KitWeight.Text) },
        ) {
            when (step.kind) {
                Sdk.SidecarPersonalPlanStepBrowser -> {
                    KitNote(stringResource(R.string.plans_signing_in_browser, step.company))
                    KitSkeleton(1)
                }
                Sdk.SidecarPersonalPlanStepCode -> PlanCode(step)
                else -> PlanRelay(step, actions)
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

/** The sign-in of another machine: its address opened here, and the code Google shows sent back. */
@Composable
private fun ColumnScope.PlanRelay(step: PlanStepUi, actions: PersonalPlansActions) {
    val copy = rememberKitCopy()
    val links = LocalUriHandler.current
    val copied = stringResource(R.string.copy)
    // not in saved state: it signs in to the person's account
    var code by remember(step.address) { mutableStateOf("") }
    KitNote(stringResource(R.string.google_plan_open_signin))
    Text(step.address, style = KitType.code, color = TextPrimary)
    KitActions(
        listOf(
            KitAction(stringResource(R.string.google_plan_open)) { runCatching { links.openUri(step.address) } },
            KitAction(copied) { copy(copied, step.address, true) },
        ),
        step.machineName,
    )
    OutlinedTextField(
        value = code,
        onValueChange = { code = it },
        label = { Text(stringResource(R.string.google_plan_paste)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    KitButton(
        KitAction(stringResource(R.string.done), enabled = code.isNotBlank()) {
            actions.sendCode(code)
            code = ""
        },
        KitWeight.Primary,
        fill = true,
    )
}
