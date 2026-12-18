package com.bringyour.network.ui.bot.exits

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground

/**
 * T24's row in T4 (DESIGN-UI T24): where every remote model's calls leave,
 * with what the company would see, and each provider the person gave its
 * own way; a tap opens the sheet for every remote model.
 */
@Composable
internal fun ModelExitsRow(egress: Map<String, String>, enabled: Boolean, onOpen: (String) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val every = modelExitFor(egress, ModelExits.DEFAULT, plan = false)
    Surface(shape = RoundedCornerShape(12.dp), color = MainTintedBackgroundBase, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, enabled = enabled) { onOpen(ModelExits.DEFAULT) }
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(id = R.string.models_exits_row), style = MaterialTheme.typography.titleSmall, color = TextOnBackground)
                Text(modelExitWords(every.exit, locale), style = MaterialTheme.typography.bodySmall, color = TextOnBackground)
                modelExitSeesWords(every.exit)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = TextMuted) }
                if (!every.chosen) {
                    Text(stringResource(id = R.string.models_exits_not_chosen), style = MaterialTheme.typography.labelSmall, color = TextFaint)
                }
                // a provider's own way, where the person gave one
                modelExitOverrides(egress).forEach { (provider, exit) ->
                    Text(
                        provider + " · " + modelExitWords(exit, locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}
