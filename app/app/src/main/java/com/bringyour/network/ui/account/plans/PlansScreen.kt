package com.bringyour.network.ui.account.plans

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.settings.connections.SignedDisclosureText
import com.bringyour.network.ui.shell.ComingScreen
import com.bringyour.network.ui.shell.SidecarArea
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import java.time.ZoneId

/**
 * Account › Plans (A6): ChatGPT and Grok, each with Connect, or the
 * account's name, its limit and reset, the switches the person's computers
 * reported for other harnesses, Replace and Disconnect. Google's Connect
 * opens T61 on the same enrollment with a separate machine directory.
 */
@Composable
internal fun PlansScreen(
    viewModel: PlansViewModel,
    onBack: () -> Unit,
    managedPlans: @Composable (() -> Unit)? = null,
    googleOnly: Boolean = false,
) {
    val host by viewModel.hostState.collectAsState()
    DisposableEffect(viewModel) {
        onDispose { viewModel.clearBinding() }
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.setVisible(true)
        onPauseOrDispose { viewModel.setVisible(false) }
    }
    val model = viewModel.model
    val machines = viewModel.machines
    var google by remember(machines) { mutableStateOf(googleOnly) }
    if (machines != null && google && sidecarSurfaceShows(host)) {
        val close: () -> Unit = {
            if (googleOnly) onBack() else {
                google = false
                machines.reload()
            }
        }
        BackHandler(onBack = close)
        val presentation = rememberMachinePresentation(machines) { viewModel.held(machines) }
        GooglePlansScreen(machines, presentation, close)
        return
    }
    val ui = if (machines == null) PlansUi(PlansPart.Failed("")) else model.ui
    if (ui.plans == PlansPart.Coming) {
        ComingScreen(area = SidecarArea.PLANS, onBack = onBack)
        return
    }
    PlansContent(
        ui = ui,
        hostShows = sidecarSurfaceShows(host),
        hostLine = sidecarStateWords(host).lineId,
        actions = PlansActions(
            connect = model::connect,
            replace = model::replace,
            disconnect = model::disconnect,
            confirm = model::confirm,
            noticeRead = model::noticeRead,
            disclosureAccepted = model::disclosureAccepted,
            cancel = model::cancel,
            dismissRefusal = model::dismissRefusal,
            retry = viewModel::retry,
        ),
        onBack = onBack,
        managedPlans = managedPlans ?: {
            if (machines != null) {
                GooglePlansAccountRow(machines) {
                    if (viewModel.held(machines)) {
                        google = true
                        machines.reload()
                    }
                }
            }
        },
    )
}

/** What the screen's controls do: the model's calls, or nothing in a preview. */
internal class PlansActions(
    val connect: (PlanProvider) -> Unit = {},
    val replace: (PlanProvider) -> Unit = {},
    val disconnect: (PlanProvider) -> Unit = {},
    val confirm: () -> Unit = {},
    val noticeRead: () -> Unit = {},
    val disclosureAccepted: () -> Unit = {},
    val cancel: () -> Unit = {},
    val dismissRefusal: () -> Unit = {},
    val retry: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlansContent(
    ui: PlansUi,
    hostShows: Boolean,
    hostLine: Int,
    actions: PlansActions,
    onBack: () -> Unit,
    managedPlans: @Composable (() -> Unit)? = null,
) {
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.account_plans), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        val nowMillis by produceState(System.currentTimeMillis(), ui.plans) { value = System.currentTimeMillis() }
        val locale = LocalConfiguration.current.locales[0]
        val zone = ZoneId.systemDefault()
        LazyColumn(
            modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val part = ui.plans) {
                PlansPart.Loading -> item {
                    PlanCard { CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally)) }
                }
                is PlansPart.Failed -> item {
                    PlanCard {
                        Text(
                            stringResource(R.string.plans_failed),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (part.message.isNotEmpty()) {
                            Text(part.message, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                        }
                        Button(
                            onClick = actions.retry,
                            modifier = Modifier.fillMaxWidth().focusRing(shape = CircleShape),
                        ) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
                PlansPart.Coming -> Unit
                is PlansPart.Ready -> if (!hostShows) {
                    item { PlanCard { Text(stringResource(hostLine), style = MaterialTheme.typography.titleMedium) } }
                } else {
                    items(part.plans, key = { it.provider.id }) { plan ->
                        val sending = (ui.step as? PlanStep.Sending)?.takeIf { it.provider == plan.provider }
                        PlanDetails(
                            plan = plan,
                            words = planStatusWords(plan, nowMillis, zone, locale),
                            sending = sending != null,
                            // one act at a time on the screen
                            actsEnabled = ui.step == null,
                            actions = actions,
                        )
                    }
                    if (managedPlans != null && ui.step == null) {
                        item(key = "plan:google") { managedPlans() }
                    }
                }
            }
        }
    }
    ui.step?.let { PlanStepDialog(it, actions) }
}

@Composable
private fun PlanCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
private fun PlanDetails(
    plan: Plan,
    words: PlanWords?,
    sending: Boolean,
    actsEnabled: Boolean,
    actions: PlansActions,
) {
    PlanCard {
        Text(
            planName(plan.provider),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (plan.account.isNotEmpty()) {
            // the company's own name for the account, an address or a handle
            Text(
                plan.account,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
            )
        }
        words?.let {
            Text(
                stringResource(it.id, *it.args.toTypedArray()),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
            )
        }
        if (planShowsGateway(plan)) PlanGateway(plan)
        if (sending) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (act in planButtons(plan)) {
                    val label = stringResource(planActLabel(plan, act))
                    val onClick = when (act) {
                        PlanAct.CONNECT -> { { actions.connect(plan.provider) } }
                        PlanAct.REPLACE -> { { actions.replace(plan.provider) } }
                        PlanAct.DISCONNECT -> { { actions.disconnect(plan.provider) } }
                    }
                    if (act == PlanAct.DISCONNECT) {
                        TextButton(onClick = onClick, enabled = actsEnabled, modifier = Modifier.focusRing(shape = CircleShape)) {
                            Text(label)
                        }
                    } else {
                        OutlinedButton(onClick = onClick, enabled = actsEnabled && plan.signInAvailable, modifier = Modifier.focusRing(shape = CircleShape)) {
                            Text(label)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The other harnesses that may use the plan, as the person's computers
 * reported them (§30.10): read-only here, since each switch is kept on its
 * own computer (QD-1741), with the company's warning and the recorded copy's
 * sentence (QD-1770) when one is on.
 */
@Composable
private fun PlanGateway(plan: Plan) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.plans_gateway_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        if (plan.gateway.isEmpty()) {
            Text(stringResource(R.string.plans_gateway_none), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
        } else {
            for (switch in plan.gateway) {
                Row(
                    modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(
                            R.string.plans_gateway_row,
                            switch.harness,
                            switch.device.ifBlank { stringResource(R.string.bot_sessions_another_device) },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(if (switch.on) R.string.on else R.string.off),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                }
            }
            Text(stringResource(R.string.plans_gateway_where), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        if (planGatewayWarns(plan)) {
            Text(
                stringResource(R.string.plans_gateway_warning, planCompany(plan.provider)),
                style = MaterialTheme.typography.bodySmall,
            )
            // the owner's sentence for gateway calls (QD-1770): they are recorded whole, in the person's vault
            Text(stringResource(R.string.plans_gateway_recorded), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The step's dialog: a confirmation, Grok's notice, the disclosure, a sign-in waiting, or a refusal. */
@Composable
internal fun PlanStepDialog(step: PlanStep, actions: PlansActions) {
    val name = planName(step.provider)
    val company = planCompany(step.provider)
    when (step) {
        is PlanStep.Confirm -> {
            val (title, body) = planConfirmWords(step.provider, step.act) ?: return
            FoldSafeAlertDialog(
                onDismissRequest = actions.cancel,
                title = { Text(stringResource(title.id, *title.args.toTypedArray())) },
                text = { Text(stringResource(body.id, *body.args.toTypedArray())) },
                confirmButton = {
                    TextButton(onClick = actions.confirm) {
                        Text(stringResource(if (step.act == PlanAct.REPLACE) R.string.plans_replace else R.string.plans_disconnect))
                    }
                },
                dismissButton = { TextButton(onClick = actions.cancel) { Text(stringResource(R.string.cancel)) } },
            )
        }
        is PlanStep.Notice -> FoldSafeAlertDialog(
            onDismissRequest = actions.cancel,
            title = { Text(name) },
            text = { Text(step.text ?: stringResource(R.string.plans_grok_notice)) },
            confirmButton = { TextButton(onClick = actions.noticeRead) { Text(stringResource(R.string.continue_txt)) } },
            dismissButton = { TextButton(onClick = actions.cancel) { Text(stringResource(R.string.cancel)) } },
        )
        is PlanStep.Disclosure -> FoldSafeAlertDialog(
            onDismissRequest = actions.cancel,
            title = { Text(name) },
            text = { PlanDisclosureText(step.disclosure) },
            confirmButton = {
                TextButton(onClick = actions.disclosureAccepted) {
                    Text(stringResource(R.string.plans_continue_to, company))
                }
            },
            dismissButton = { TextButton(onClick = actions.cancel) { Text(stringResource(R.string.cancel)) } },
        )
        is PlanStep.Sending -> when (val signIn = step.signIn) {
            // a Disconnect, or a sign-in before the sdk said how it goes on: the card shows it
            null -> Unit
            PlanSignIn.Browser -> FoldSafeAlertDialog(
                onDismissRequest = {},
                title = { Text(name) },
                text = { Text(stringResource(R.string.plans_signing_in_browser, company)) },
                confirmButton = { TextButton(onClick = actions.cancel) { Text(stringResource(R.string.cancel)) } },
            )
            is PlanSignIn.ChangeAccount -> FoldSafeAlertDialog(
                onDismissRequest = actions.cancel,
                title = { Text(stringResource(R.string.plans_replace_title, name)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.plans_change_from, signIn.standing))
                        Text(stringResource(R.string.plans_change_to, signIn.next))
                        Text(stringResource(R.string.plans_disconnect_body, company))
                    }
                },
                confirmButton = {
                    TextButton(onClick = signIn.approve) { Text(stringResource(R.string.plans_replace)) }
                },
                dismissButton = { TextButton(onClick = actions.cancel) { Text(stringResource(R.string.cancel)) } },
            )
            is PlanSignIn.DeviceCode -> FoldSafeAlertDialog(
                onDismissRequest = {},
                title = { Text(name) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.plans_device_code, signIn.address))
                        SelectionContainer {
                            Text(
                                signIn.code,
                                style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr),
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = actions.cancel) { Text(stringResource(R.string.cancel)) } },
            )
        }
        is PlanStep.Refused -> FoldSafeAlertDialog(
            onDismissRequest = actions.dismissRefusal,
            title = { Text(stringResource(R.string.plans_refused, name)) },
            // the sdk's own words for a person, as it wrote them
            text = { if (step.message.isNotEmpty()) Text(step.message) },
            confirmButton = { TextButton(onClick = actions.dismissRefusal) { Text(stringResource(R.string.close)) } },
        )
    }
}

/** The disclosure, whole, in the language the signed text was given in. */
@Composable
internal fun PlanDisclosureText(disclosure: PlanDisclosure) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SignedDisclosureText(disclosure.summary, disclosure.locale, MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.support_exposed),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        for (line in disclosure.exposed) {
            SignedDisclosureText(line, disclosure.locale, MaterialTheme.typography.bodyMedium)
        }
        Text(
            stringResource(R.string.support_private),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        for (line in disclosure.privateLines) {
            SignedDisclosureText(line, disclosure.locale, MaterialTheme.typography.bodyMedium)
        }
    }
}

// a preview's plans: placeholder names that read as examples, never shown outside a preview
private val previewDisclosure = PlanDisclosure(
    id = "plan:chatgpt",
    version = 1,
    revision = 0,
    locale = "en",
    summary = "Summary",
    exposed = listOf("Exposed"),
    privateLines = listOf("Private"),
)

@Preview
@Composable
private fun PlansReadyPreview() {
    URNetworkTheme {
        PlansContent(
            ui = PlansUi(
                plans = PlansPart.Ready(
                    listOf(
                        Plan(
                            provider = PlanProvider.CHATGPT,
                            status = PlanStatus.Limited(resetAtMillis = 0),
                            account = "person@example.com",
                            gateway = listOf(PlanGatewaySwitch(device = "laptop", harness = "Codex", on = true)),
                            disclosure = previewDisclosure,
                        ),
                        Plan(
                            provider = PlanProvider.GROK,
                            status = PlanStatus.NotConnected,
                            account = "",
                            gateway = listOf(),
                            disclosure = previewDisclosure.copy(id = "plan:grok"),
                        ),
                    ),
                ),
            ),
            hostShows = true,
            hostLine = R.string.sidecar_state_online,
            actions = PlansActions(),
            onBack = {},
        )
    }
}
