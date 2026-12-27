package com.bringyour.network.ui.bot.intent

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

@Composable
private fun FolderProgress(coverage: FolderCoverage) {
    when (coverage) {
        FolderCoverage.Unavailable -> Text(stringResource(R.string.agent_prefs_index_unavailable))
        FolderCoverage.Indexing -> Text(stringResource(R.string.agent_prefs_indexing))
        is FolderCoverage.Ready -> {
            val numbers = NumberFormat.getIntegerInstance()
            Text(
                stringResource(
                    R.string.agent_prefs_index_totals,
                    numbers.format(coverage.files),
                    numbers.format(coverage.repositories),
                ),
            )
            when (coverage.warning) {
                FolderCoverage.Warning.Periodic -> Text(stringResource(R.string.agent_prefs_index_periodic))
                FolderCoverage.Warning.Cache -> Text(stringResource(R.string.agent_prefs_index_cache))
                null -> Unit
            }
        }
    }
}

@Composable
internal fun OpenWorkDefaults(
    shown: OpenWorkPreferences,
    candidates: List<String>,
    retry: () -> Unit,
    review: (OpenWorkChange) -> Unit,
) {
    SettingsHeading(R.string.agent_prefs_folders)
    Text(stringResource(R.string.agent_prefs_folders_help))
    shown.folders?.let { folders ->
        for (folder in folders) {
            Text(folder)
            FolderProgress(shown.coverage[folder] ?: FolderCoverage.Unavailable)
            TextButton(onClick = { review(OpenWorkChange.Remove(folder)) }) {
                Text(stringResource(R.string.remove))
            }
        }
        if (folders.isNotEmpty()) {
            TextButton(onClick = retry) { Text(stringResource(R.string.refresh)) }
        }
        var choosing by remember { mutableStateOf(false) }
        TextButton(onClick = { choosing = !choosing }, enabled = candidates.isNotEmpty()) {
            Text(stringResource(R.string.agent_prefs_add))
        }
        if (choosing) {
            for (path in candidates) {
                TextButton(onClick = {
                    choosing = false
                    review(OpenWorkChange.Add(path))
                }) { Text(path) }
            }
        }
        if (candidates.isEmpty()) Text(stringResource(R.string.agent_prefs_no_folders))
    } ?: SettingsUnavailable(retry)
    SettingsHeading(R.string.agent_prefs_digest)
    Text(stringResource(R.string.agent_prefs_digest_help))
    shown.digest?.let { DigestDefaults(it, review) } ?: SettingsUnavailable(retry)
    SettingsHeading(R.string.agent_prefs_standing)
    shown.policies?.let { policies ->
        for (policy in policies) {
            PolicyText(policy)
            if (policy.standing) {
                TextButton(onClick = { review(OpenWorkChange.Revoke(policy)) }) {
                    Text(stringResource(R.string.agent_prefs_revoke))
                }
            }
        }
    } ?: SettingsUnavailable(retry)
}

private fun dayName(day: Int) = DayOfWeek.of(if (day == 0) 7 else day)
    .getDisplayName(TextStyle.FULL, Locale.getDefault())

private fun Weekly.display() = dayName(day) + " " +
    LocalTime.of(hour, minute).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

@Composable
private fun DigestDefaults(current: Digest, review: (OpenWorkChange) -> Unit) {
    val active = current.weekly
    var enabled by remember { mutableStateOf(active != null) }
    var day by remember { mutableStateOf(active?.day) }
    var menu by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf(active?.let { LocalTime.of(it.hour, it.minute).toString() }.orEmpty()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(if (enabled) R.string.on else R.string.off), Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = { enabled = it })
    }
    if (enabled) {
        Column {
            TextButton(onClick = { menu = true }) {
                Text(day?.let(::dayName) ?: stringResource(R.string.agent_prefs_day))
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                containerColor = MainTintedBackgroundBase,
                // the light theme's floating hairline
                border = FloatingEdgeBorder,
            ) {
                for (number in 0..6) {
                    DropdownMenuItem(
                        text = { Text(dayName(number)) },
                        onClick = {
                            day = number
                            menu = false
                        },
                    )
                }
            }
        }
        OutlinedTextField(
            value = time,
            onValueChange = { input ->
                if (input.length <= 5 && input.all { it in '0'..'9' || it == ':' }) time = input
            },
            label = { Text(stringResource(R.string.agent_prefs_time)) },
            placeholder = { Text("09:30") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    val parsed = time.takeIf { it.length == 5 }?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    val weekly = if (enabled && parsed != null && day != null) Weekly(checkNotNull(day), parsed.hour, parsed.minute) else null
    TextButton(
        enabled = weekly != active && (!enabled || weekly != null),
        onClick = { review(OpenWorkChange.Schedule(weekly)) },
    ) { Text(stringResource(R.string.save)) }
}

@Composable
private fun PolicyText(policy: FinishPolicy) {
    Text(policy.repository)
    Text(policy.remote + " → " + policy.destination)
    Text("→ " + policy.target)
    Text(stringResource(if (policy.practice == "merge") R.string.agent_prefs_merge else R.string.agent_prefs_pull))
    Text(stringResource(if (policy.standing) R.string.on else R.string.off))
}

@Composable
internal fun OpenWorkReview(change: OpenWorkChange) {
    when (change) {
        is OpenWorkChange.Schedule -> {
            SettingsHeading(R.string.agent_prefs_digest)
            Text(change.next?.display() ?: stringResource(R.string.off))
        }
        is OpenWorkChange.Revoke -> {
            SettingsHeading(R.string.agent_prefs_revoke)
            Text(stringResource(R.string.agent_prefs_standing))
            PolicyText(change.policy)
        }
        is OpenWorkChange.Add -> {
            SettingsHeading(R.string.agent_prefs_add)
            Text(change.path)
            Text(stringResource(R.string.agent_prefs_folders_help))
        }
        is OpenWorkChange.Remove -> {
            SettingsHeading(R.string.remove)
            Text(change.path)
        }
    }
}
