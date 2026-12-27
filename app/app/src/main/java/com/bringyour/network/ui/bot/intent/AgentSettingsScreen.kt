package com.bringyour.network.ui.bot.intent

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.serialization.Serializable

/** The route contains no vault, drafts, private preferences, authority or open-work details. */
@Serializable
internal data object AgentSettingsRoute

@Composable
internal fun AgentSettingsScreen(onBack: () -> Unit, model: AgentSettingsModel = hiltViewModel()) {
    LifecycleResumeEffect(model) {
        model.visible(true)
        onPauseOrDispose { model.visible(false) }
    }
    AgentSettingsPage(model.page, onBack, model::refresh, model::confirm)
}

@Composable
internal fun AgentSettingsPage(
    page: SettingsPage,
    onBack: () -> Unit,
    retry: () -> Unit,
    confirm: (SettingsPage.Ready, SettingsChange) -> Unit,
) {
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        AgentSettingsContent(page, onBack, retry, confirm)
    }
}

@Composable
private fun AgentSettingsContent(
    page: SettingsPage,
    onBack: () -> Unit,
    retry: () -> Unit,
    confirm: (SettingsPage.Ready, SettingsChange) -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize().semantics { isSensitiveData = true }) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                Text(stringResource(R.string.bot_agents_title), style = MaterialTheme.typography.titleLarge)
            }
            key(page) {
                when {
                    page == SettingsPage.Loading -> Text(stringResource(R.string.loading))
                    page is SettingsPage.Ready && page.current() -> {
                        Column(
                            Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            var pending by remember { mutableStateOf<SettingsChange?>(null) }
                            page.personal?.let { prefs ->
                                PersonalDefaults(prefs) { pending = SettingsChange.Personal(it) }
                            } ?: SettingsUnavailable(retry)
                            page.open?.let { open ->
                                OpenWorkDefaults(open, page.candidates, retry) { pending = SettingsChange.Open(it) }
                            } ?: SettingsUnavailable(retry)
                            pending?.let { change ->
                                ConfirmSettingsChange(
                                    change,
                                    dismiss = { pending = null },
                                    confirm = {
                                        pending = null
                                        confirm(page, change)
                                    },
                                )
                            }
                        }
                    }
                    else -> SettingsUnavailable(retry)
                }
            }
        }
    }
}

@Composable
internal fun SettingsUnavailable(retry: () -> Unit) {
    Text(stringResource(R.string.agent_prefs_unavailable))
    TextButton(onClick = retry) { Text(stringResource(R.string.retry)) }
}

@Composable
internal fun SettingsHeading(@StringRes title: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun PersonalDefaults(prefs: AgentPreferences, review: (PreferenceChange) -> Unit) {
    val original = prefs.instructions
    var text by remember { mutableStateOf(original.text) }
    SettingsHeading(R.string.agent_prefs_instructions)
    Text(stringResource(R.string.agent_prefs_explanation))
    original.changed?.let {
        val time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
            .withZone(ZoneId.systemDefault()).format(Instant.parse(it))
        Text(stringResource(R.string.agent_prefs_changed) + " " + time)
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(stringResource(R.string.agent_prefs_instructions)) },
        supportingText = {
            Text(stringResource(R.string.agent_prefs_byte_count, text.toByteArray().size, original.bytes))
        },
        readOnly = !original.writable,
        isError = text != original.text && !original.accepts(text),
        minLines = 3,
        maxLines = 12,
        modifier = Modifier.fillMaxWidth(),
    )
    if (original.writable) {
        TextButton(
            enabled = original.accepts(text),
            onClick = { review(PreferenceChange.Edit(text)) },
        ) { Text(stringResource(R.string.save)) }
    }
    prefs.parallel?.let { originalTiming ->
        var timing by remember { mutableStateOf(originalTiming) }
        SettingsHeading(R.string.agent_prefs_hedge)
        Text(stringResource(R.string.agent_prefs_hedge_help))
        for ((value, label) in hedgeLabels) {
            Choice(timing.hedge == value, label, original.writable) { timing = timing.copy(hedge = value) }
        }
        SettingsHeading(R.string.agent_prefs_busy)
        Text(stringResource(R.string.agent_prefs_busy_help))
        for ((value, label) in busyLabels) {
            Choice(timing.busy == value, label, original.writable) { timing = timing.copy(busy = value) }
        }
        if (original.writable) {
            TextButton(
                enabled = timing.valid && timing != originalTiming,
                onClick = { review(PreferenceChange.Timing(timing)) },
            ) { Text(stringResource(R.string.save)) }
        }
    }
    prefs.deadlines?.let { originalLimit ->
        var minutes by remember { mutableStateOf(originalLimit.minutes.toString()) }
        var maximum by remember { mutableStateOf(originalLimit.maximum.toString()) }
        var notify by remember { mutableStateOf(originalLimit.notify) }
        val limits = Deadlines(minutes.toLongOrNull() ?: 0L, maximum.toLongOrNull() ?: 0L, notify)
        SettingsHeading(R.string.bot_deadline_default)
        Text(stringResource(R.string.agent_prefs_deadline_help))
        Minutes(R.string.bot_deadline_default, minutes, original.writable) { minutes = it }
        Minutes(R.string.bot_deadline_maximum, maximum, original.writable) { maximum = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.bot_deadline_notify), Modifier.weight(1f))
            Switch(checked = notify, enabled = original.writable, onCheckedChange = { notify = it })
        }
        if (original.writable) {
            TextButton(
                enabled = limits.valid && limits != originalLimit,
                onClick = { review(PreferenceChange.Limit(limits)) },
            ) { Text(stringResource(R.string.save)) }
        }
    }
}

private val hedgeLabels = mapOf("auto" to R.string.auto, "on" to R.string.on, "off" to R.string.off)
private val busyLabels = mapOf("auto" to R.string.auto, "new_session" to R.string.bot_run_new_session, "queue" to R.string.bot_run_queue)

@Composable
private fun Choice(selected: Boolean, @StringRes label: Int, enabled: Boolean, choose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = choose, enabled = enabled)
        TextButton(onClick = choose, enabled = enabled) { Text(stringResource(label)) }
    }
}

@Composable
private fun Minutes(@StringRes label: Int, value: String, writable: Boolean, edit: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { next -> if (next.all { it in '0'..'9' }) edit(next) },
        label = { Text(stringResource(label)) },
        suffix = { Text(stringResource(R.string.agent_prefs_minutes)) },
        readOnly = !writable,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ConfirmSettingsChange(change: SettingsChange, dismiss: () -> Unit, confirm: () -> Unit) {
    FoldSafeAlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.bot_agents_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (change) {
                    is SettingsChange.Personal -> when (val option = change.value) {
                        is PreferenceChange.Edit -> {
                            SettingsHeading(R.string.agent_prefs_instructions)
                            Text(stringResource(R.string.agent_prefs_explanation))
                            Text(option.text.ifEmpty { stringResource(R.string.remove) })
                        }
                        is PreferenceChange.Timing -> {
                            SettingsHeading(R.string.agent_prefs_hedge)
                            Text(stringResource(hedgeLabels.getValue(option.next.hedge)))
                            Text(stringResource(R.string.agent_prefs_hedge_help))
                            SettingsHeading(R.string.agent_prefs_busy)
                            Text(stringResource(busyLabels.getValue(option.next.busy)))
                        }
                        is PreferenceChange.Limit -> {
                            SettingsHeading(R.string.bot_deadline_default)
                            Text("${option.next.minutes} " + stringResource(R.string.agent_prefs_minutes))
                            SettingsHeading(R.string.bot_deadline_maximum)
                            Text("${option.next.maximum} " + stringResource(R.string.agent_prefs_minutes))
                            SettingsHeading(R.string.bot_deadline_notify)
                            Text(stringResource(if (option.next.notify) R.string.on else R.string.off))
                        }
                    }
                    is SettingsChange.Open -> OpenWorkReview(change.value)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = confirm) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
