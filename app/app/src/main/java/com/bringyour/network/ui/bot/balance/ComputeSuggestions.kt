package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R

internal val LocalSuggestionTab = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** T68 is attached to the running shell only after onboarding. */
@Composable
internal fun ComputeFirstSuggestion(burner: Boolean, used: Boolean, start: () -> Unit) {
    val controller = LocalComputePlans.current ?: return
    val switchTab = LocalSuggestionTab.current
    val stage = controller.suggestion ?: return
    if (used && (stage == ComputeSuggestion.BURNER || stage == ComputeSuggestion.BOT)) {
        LaunchedEffect(stage) { controller.advance(stage, used = true) }
        return
    }
    ComputeSuggestionCard(
        stage,
        activate = {
            when (stage) {
                ComputeSuggestion.COMPUTE -> {
                    controller.open("enclave", "tiers")
                    controller.advance(stage, used = true)
                }
                ComputeSuggestion.BURNER -> if (burner) start() else switchTab(true)
                ComputeSuggestion.BOT -> if (!burner) start() else switchTab(false)
                ComputeSuggestion.DONE -> Unit
            }
        },
        dismiss = { controller.advance(stage, used = false) },
    )
}

@Composable
internal fun ComputeSuggestionCard(stage: ComputeSuggestion, activate: () -> Unit, dismiss: () -> Unit) {
    val words = when (stage) {
        ComputeSuggestion.BURNER -> R.string.compute_tier_burner
        ComputeSuggestion.BOT -> R.string.compute_tier_bot
        ComputeSuggestion.COMPUTE -> R.string.compute_tier_suggest
        ComputeSuggestion.DONE -> return
    }
    Card(Modifier.fillMaxWidth().padding(8.dp)) {
        Column(Modifier.padding(8.dp)) {
            TextButton(onClick = activate) {
                Text(stringResource(words))
            }
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.dismiss))
            }
        }
    }
}
