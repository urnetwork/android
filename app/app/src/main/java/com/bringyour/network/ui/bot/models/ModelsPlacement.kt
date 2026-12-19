package com.bringyour.network.ui.bot.models

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import java.util.Locale

/** T49. Only a person's settings screen supplies these actions. No inferred choice or automated edit. */
@Composable
internal fun ModelsPlacement(
    catalog: ModelsCatalog,
    settings: ModelsSettings,
    changing: Boolean,
    actions: ModelsActions,
    locale: Locale,
) {
    if (settings.placement && !settings.unreadable) {
        ResidencyOptions(settings, !changing, actions, locale)
        val names = catalog.entries.filter { it.signed && it.kind == ModelKind.TEE && it.sellerEligible }
            .flatMap { it.names }.toSet()
        // A saved choice can always be withdrawn, even after the offer disappears.
        val choices = names + settings.anySeller
        if (choices.isNotEmpty()) {
            PlacementCard(R.string.models_any_seller) {
                choices.forEach { name ->
                    val selected = name in settings.anySeller
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(botSanitize(name), modifier = Modifier.weight(1f), color = TextOnBackground)
                        URSwitch(checked = selected, enabled = !changing) { actions.setSeller(name, !selected) }
                    }
                }
            }
        }
    }
    if (settings.canChooseCache) {
        PlacementCard(R.string.models_cache_longer) {
            PlacementNote(settings.cacheLongerLine)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to R.string.auto, "off" to R.string.off).forEach { (mode, label) ->
                    FilterChip(
                        selected = settings.cacheLonger == mode,
                        onClick = { actions.setCacheLonger(mode) },
                        enabled = !changing,
                        label = { Text(stringResource(label)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlacementCard(title: Int, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = MainTintedBackgroundBase, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = TextOnBackground)
            content()
        }
    }
}

@Composable
private fun PlacementNote(line: String) {
    Text(line, style = MaterialTheme.typography.bodySmall, color = TextMuted)
}

@Composable
private fun ruleWords(rule: String): String = stringResource(
    when (rule) {
        "anywhere" -> R.string.models_residency_anywhere
        "custodian" -> R.string.models_residency_custodian
        "allow" -> R.string.hotspot_proxy_allow
        else -> R.string.bot_run_deny
    },
)

/** T62. A draft stays in this view until Save. The signed network floor is a read-only, separate restriction. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResidencyOptions(settings: ModelsSettings, enabled: Boolean, actions: ModelsActions, locale: Locale) {
    val current = settings.residency
    var rule by remember(current) { mutableStateOf(current.rule) }
    var text by remember(current) { mutableStateOf(current.places.joinToString(", ")) }
    PlacementCard(R.string.models_residency) {
        settings.networkResidency?.let { network ->
            val floor = listOf(stringResource(R.string.account_team), ruleWords(network.rule)) + network.places
            PlacementNote(floor.joinToString(" · "))
        }
        PlacementNote(stringResource(R.string.models_residency_line))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("anywhere", "custodian", "allow", "deny").forEach { value ->
                FilterChip(
                    selected = rule == value,
                    onClick = { rule = value },
                    enabled = enabled,
                    label = { Text(ruleWords(value)) },
                )
            }
        }
        val choice = if (rule == "allow" || rule == "deny") {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.country)) },
                enabled = enabled,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val home = locale.country.takeIf { ModelResidency.list(rule, it) != null }
                setOfNotNull(ModelResidency.BLOC, "US", home).forEach { value ->
                    val places = text.split(',').map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotEmpty() }
                    FilterChip(
                        selected = value in places,
                        onClick = {
                            text = (if (value in places) places - value else places + value).joinToString(", ")
                        },
                        enabled = enabled,
                        label = { Text(if (value == home) stringResource(R.string.models_residency_home) + " · " + value else value) },
                    )
                }
            }
            ModelResidency.list(rule, text)
        } else {
            ModelResidency(rule)
        }
        TextButton(
            onClick = { choice?.let(actions::setResidency) },
            enabled = enabled && choice != null && choice != current,
        ) {
            Text(stringResource(R.string.save))
        }
    }
}
