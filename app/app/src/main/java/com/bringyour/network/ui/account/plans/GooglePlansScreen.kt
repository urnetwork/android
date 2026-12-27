package com.bringyour.network.ui.account.plans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Only the address or an approved install instruction can leave the view by an explicit tap. */
internal interface MachinePresentation {
    fun copyAddress(challenge: GoogleChallenge)
    fun openAddress(challenge: GoogleChallenge)
    fun copyCommand(machine: GoogleMachine)
    fun installationPage()
}

@Composable
internal fun GooglePlansAccountRow(flow: GoogleMachineFlow, onConnect: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.google_plan_title), style = MaterialTheme.typography.titleLarge)
        val current = flow.page as? GooglePage.Current
        if (current?.data?.accepted == true) {
            for (machine in current.data.machines.filter { it.offer != null }) {
                GoogleMachineCard(flow, current, machine, null)
            }
        }
        TextButton(onClick = onConnect) { Text(stringResource(R.string.plans_connect)) }
    }
}

/** On a phone every eligible machine is elsewhere. The relay never opens an embedded browser. */
@Composable
internal fun GooglePlansScreen(flow: GoogleMachineFlow, presentation: MachinePresentation, onBack: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                Text(stringResource(R.string.google_plan_title), style = MaterialTheme.typography.titleLarge)
            }
            when (val page = flow.page) {
                GooglePage.Loading -> Text(stringResource(R.string.loading))
                GooglePage.Unavailable -> {
                    Text(stringResource(R.string.plans_failed))
                    TextButton(onClick = flow::reload) { Text(stringResource(R.string.retry)) }
                }
                is GooglePage.Current -> if (!page.data.accepted) {
                    Column(modifier = Modifier.weight(1f)) { PlanDisclosureText(page.data.disclosure) }
                    TextButton(onClick = { flow.accept(page) }) { Text(stringResource(R.string.continue_txt)) }
                } else {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.google_plan_where), style = MaterialTheme.typography.titleMedium)
                        if (page.data.machines.isEmpty()) Text(stringResource(R.string.google_plan_no_machine))
                        for (machine in page.data.machines) {
                            key(machine.id, machine.incarnation) { GoogleMachineCard(flow, page, machine, presentation) }
                        }
                        Text(stringResource(R.string.google_plan_footer))
                    }
                }
                is GooglePage.Relay -> GoogleCodeEntry(flow, page, presentation)
            }
        }
    }
}

@Composable
private fun GoogleMachineCard(
    flow: GoogleMachineFlow,
    page: GooglePage.Current,
    machine: GoogleMachine,
    presentation: MachinePresentation?,
) {
    var preview by remember(page, machine) { mutableStateOf<MachineAction?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(machine.name, style = MaterialTheme.typography.titleMedium)
            if (machine.version.isNotEmpty()) Text(stringResource(R.string.google_plan_version, machine.version))
            if (machine.status != GooglePresence.CONNECTED) {
                val label = when (machine.status) {
                    GooglePresence.MISSING -> R.string.google_plan_missing
                    GooglePresence.OUTDATED -> R.string.google_plan_old
                    GooglePresence.SIGNED_OUT -> R.string.google_plan_signed_out
                    GooglePresence.RESTARTED -> R.string.google_plan_restart
                    else -> R.string.sidecar_state_unavailable
                }
                Text(stringResource(label))
            }
            machine.offer?.let { offer ->
                Text(stringResource(R.string.google_plan_identity, offer.account))
                if (offer.plan.isNotBlank()) Text(offer.plan)
                if (offer.workspace) Text(stringResource(R.string.google_plan_workspace))
                for (limit in offer.limits) {
                    val ratio = NumberFormat.getPercentInstance(Locale.getDefault()).apply { maximumFractionDigits = 2 }
                    val reset = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
                        .withZone(ZoneId.systemDefault()).format(limit.resets)
                    Text(listOf(limit.group, limit.window, stringResource(
                        R.string.google_plan_remaining, ratio.format(limit.left), reset,
                    )).joinToString(" · "))
                }
                if (presentation != null) {
                    for (model in offer.models) Text(model)
                    if (offer.credits) Text(stringResource(R.string.google_plan_credits))
                }
            }
            if (presentation != null) {
                if (!machine.enclave && machine.status in setOf(GooglePresence.MISSING, GooglePresence.OUTDATED)) {
                    if (machine.approvedCommand != null) {
                        Text(machine.approvedCommand)
                        TextButton(onClick = { if (flow.page === page) presentation.copyCommand(machine) }) {
                            Text(stringResource(R.string.copy))
                        }
                    }
                    TextButton(onClick = presentation::installationPage) { Text(stringResource(R.string.learn_more)) }
                }
                machine.sandbox?.let { enabled ->
                    val state = stringResource(if (enabled) R.string.on else R.string.off)
                    Text(stringResource(R.string.google_plan_sandbox, state))
                }
            }
            for (action in MachineAction.entries) {
                if (machine.allows(action) && (presentation != null || action == MachineAction.DISCONNECT)) {
                    TextButton(onClick = { preview = action }) { Text(actionLabel(action)) }
                }
            }
        }
    }
    preview?.let { action ->
        FoldSafeAlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(machine.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    machine.offer?.let { Text(it.account) }
                    Text(when (action) {
                        MachineAction.CONNECT -> stringResource(R.string.google_plan_footer)
                        MachineAction.SETUP -> stringResource(R.string.google_plan_setup_warning)
                        MachineAction.DISCONNECT -> stringResource(
                            if (machine.enclave) R.string.google_plan_enclave_disconnect else R.string.google_plan_disconnect,
                        )
                        else -> actionLabel(action)
                    })
                    if (action == MachineAction.SETUP) machine.approvedCommand?.let { Text(it) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    preview = null
                    flow.confirm(page, machine, action)
                }) { Text(actionLabel(action)) }
            },
            dismissButton = {
                TextButton(onClick = { preview = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun actionLabel(action: MachineAction): String = when (action) {
    MachineAction.SETUP -> stringResource(R.string.google_plan_setup)
    MachineAction.CONNECT -> stringResource(R.string.sign_in)
    MachineAction.DISCONNECT -> stringResource(R.string.plans_disconnect)
    MachineAction.SANDBOX_ON -> stringResource(R.string.google_plan_sandbox, stringResource(R.string.on))
    MachineAction.SANDBOX_OFF -> stringResource(R.string.google_plan_sandbox, stringResource(R.string.off))
}

@Composable
private fun GoogleCodeEntry(flow: GoogleMachineFlow, page: GooglePage.Relay, presentation: MachinePresentation) {
    val challenge = page.challenge
    var text by remember(challenge) { mutableStateOf("") }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(challenge.machine.name, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.google_plan_open_signin))
        Text(challenge.address)
        Row {
            TextButton(onClick = { if (flow.page === page) presentation.copyAddress(challenge) }) {
                Text(stringResource(R.string.copy))
            }
            TextButton(onClick = { if (flow.page === page) presentation.openAddress(challenge) }) {
                Text(stringResource(R.string.google_plan_open))
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.google_plan_paste)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(
            enabled = validGoogleCode(text),
            onClick = {
                val send = text
                text = ""
                flow.send(page, send)
            },
        ) { Text(stringResource(R.string.done)) }
        TextButton(onClick = {
            text = ""
            flow.reload()
        }) { Text(stringResource(R.string.cancel)) }
    }
}
