package com.bringyour.network.ui.bot.limit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.models.modelsPrice
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import java.time.ZoneId

/** What T23's cards let the person do. */
internal interface PlanLimitActions {
    fun choose(id: String, choice: PlanLimitChoice)
    fun setAlwaysWait(on: Boolean)
    fun dismissFailure()
}

/** The cards' actions, the state machine's. */
internal fun planLimitActions(model: PlanLimitScreenModel): PlanLimitActions = object : PlanLimitActions {
    override fun choose(id: String, choice: PlanLimitChoice) = model.choose(id, choice)
    override fun setAlwaysWait(on: Boolean) = model.setAlwaysWait(on)
    override fun dismissFailure() = model.dismissFailure()
}

/**
 * T23's cards over ui (DESIGN-UI T23): one a limit waiting, each with the
 * time it resets and its three choices. Nothing shows while the sdk reports
 * no limit, nor while the read is loading or failed: the run's own state says
 * why it stopped.
 */
@Composable
internal fun PlanLimitCards(
    ui: PlanLimitUi,
    actions: PlanLimitActions,
    nowMillis: Long,
    zone: ZoneId,
    modifier: Modifier = Modifier,
) {
    val ready = ui.limits as? PlanLimitPart.Ready ?: return
    if (ready.limits.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ui.failed != null) {
            Row(
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.models_change_failed),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = Amber,
                )
                TextButton(onClick = actions::dismissFailure) { Text(stringResource(id = R.string.close)) }
            }
        }
        ready.limits.forEach { limit ->
            PlanLimitCard(limit, ready.alwaysWait, limit.id in ui.sending, ui.changingAlwaysWait, actions, nowMillis, zone)
        }
    }
}

@Composable
private fun PlanLimitCard(
    limit: PlanLimit,
    alwaysWait: Boolean,
    sending: Boolean,
    changingAlwaysWait: Boolean,
    actions: PlanLimitActions,
    nowMillis: Long,
    zone: ZoneId,
) {
    val locale = LocalConfiguration.current.locales[0]
    Surface(shape = RoundedCornerShape(12.dp), color = MainTintedBackgroundBase, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(id = R.string.plan_limit_title, planLimitName(limit)),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleSmall,
                color = TextOnBackground,
            )
            Text(
                planLimitResetWords(limit.resetAtMillis, nowMillis, zone, locale)
                    ?.let { stringResource(id = R.string.plan_limit_resets, it) }
                    ?: stringResource(id = R.string.plan_limit_resets_unknown),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            Text(stringResource(id = R.string.plan_limit_nothing_yet), style = MaterialTheme.typography.labelSmall, color = TextMuted)
            planLimitChoices(limit).forEach { choice ->
                val label = when (choice) {
                    PlanLimitChoice.Wait -> stringResource(id = R.string.plan_limit_wait)
                    is PlanLimitChoice.Local -> stringResource(id = R.string.plan_limit_local, choice.model)
                    // a paid model shows only with its price
                    is PlanLimitChoice.Paid -> limit.paid?.let { paid ->
                        stringResource(
                            id = R.string.plan_limit_paid,
                            paid.model,
                            modelsPrice(paid.inputNanoUsdPerMillion, locale),
                            modelsPrice(paid.outputNanoUsdPerMillion, locale),
                        )
                    }
                } ?: return@forEach
                OutlinedButton(
                    onClick = { actions.choose(limit.id, choice) },
                    enabled = !sending,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(label)
                }
            }
            // wait may be the standing answer; a paid model never is (§30.9)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(value = alwaysWait, enabled = !changingAlwaysWait, role = Role.Checkbox) { actions.setAlwaysWait(it) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = alwaysWait, onCheckedChange = null, enabled = !changingAlwaysWait)
                Text(stringResource(id = R.string.plan_limit_always_wait), style = MaterialTheme.typography.bodySmall, color = TextOnBackground)
            }
        }
    }
}
