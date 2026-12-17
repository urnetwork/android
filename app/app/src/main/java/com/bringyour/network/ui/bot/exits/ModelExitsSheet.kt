package com.bringyour.network.ui.bot.exits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import java.util.Locale

/** What T24's sheet lets the person do. */
internal interface ModelExitsActions {
    fun open(scope: String)
    fun choose(exit: ModelExit)
    fun retry()
    fun dismiss()
    fun dismissFailure()
}

/** The sheet's actions, the state machine's. */
internal fun modelExitsActions(model: ModelExitsScreenModel): ModelExitsActions = object : ModelExitsActions {
    override fun open(scope: String) = model.open(scope)
    override fun choose(exit: ModelExit) = model.choose(exit)
    override fun retry() = model.retry()
    override fun dismiss() = model.dismiss()
    override fun dismissFailure() = model.dismissFailure()
}

/** The words of exit, in locale: "This device", "URnetwork", "URnetwork in Germany", "office, an exit of your network". */
@Composable
internal fun modelExitWords(exit: ModelExit, locale: Locale): String = when (exit) {
    ModelExit.Device -> stringResource(id = R.string.models_exits_device)
    is ModelExit.Auto -> if (exit.country.isEmpty()) {
        stringResource(id = R.string.models_exits_auto)
    } else {
        stringResource(id = R.string.models_exits_auto_country, modelExitCountryName(exit.country, locale))
    }
    is ModelExit.Exit -> stringResource(id = R.string.models_exits_exit, exit.name)
    is ModelExit.Enclave -> stringResource(id = R.string.models_exits_enclave, exit.name)
    is ModelExit.Unknown -> stringResource(id = R.string.models_exits_unknown)
}

/** What the company would see by exit (§30.8), or nothing for a way this app does not know. */
@Composable
internal fun modelExitSeesWords(exit: ModelExit): String? = when (modelExitSees(exit)) {
    ModelExitSees.DEVICE -> stringResource(id = R.string.models_exits_sees_device)
    ModelExitSees.EXIT -> stringResource(id = R.string.models_exits_sees_exit)
    ModelExitSees.ENCLAVE -> stringResource(id = R.string.models_exits_sees_enclave)
    ModelExitSees.UNKNOWN -> null
}

/** Why the sdk refuses a way, in the app's words where it has them, else the sdk's own. */
@Composable
private fun modelExitRefusalWords(choice: ModelExitChoice): String? = when (choice.refusal) {
    ModelExitRefusal.NONE -> choice.refusalText.takeIf { it.isNotEmpty() }
    ModelExitRefusal.PAGE -> stringResource(id = R.string.models_exits_refused_page)
    ModelExitRefusal.POLICY -> stringResource(id = R.string.models_exits_refused_policy)
    ModelExitRefusal.EGRESS_MODE -> stringResource(id = R.string.models_exits_refused_egress_mode)
    ModelExitRefusal.OTHER -> choice.refusalText.takeIf { it.isNotEmpty() } ?: stringResource(id = R.string.models_exits_refused_policy)
}

/**
 * T24's sheet over ui: for every remote model or one provider, the way now in
 * force with what the company would see, and the ways the sdk lists, each
 * with its reason where it is refused. While the sdk lists none, a coming row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelExitsSheet(
    ui: ModelExitsUi,
    egress: Map<String, String>,
    providers: List<ModelExitProvider>,
    actions: ModelExitsActions,
    choosable: (ModelExitChoice) -> Boolean,
) {
    val scope = ui.scope ?: return
    FoldSafeModalBottomSheet(
        onDismissRequest = actions::dismiss,
        sheetState = rememberFoldSafeSheetState(),
        containerColor = SheetBackground,
    ) {
        ModelExitsSheetContent(ui, scope, egress, providers, actions, choosable)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModelExitsSheetContent(
    ui: ModelExitsUi,
    scope: String,
    egress: Map<String, String>,
    providers: List<ModelExitProvider>,
    actions: ModelExitsActions,
    choosable: (ModelExitChoice) -> Boolean,
) {
    val locale = LocalConfiguration.current.locales[0]
    val provider = providers.firstOrNull { it.provider == scope }
    val current = modelExitFor(egress, scope, plan = provider?.plan == true)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(id = R.string.models_exits_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            color = TextOnBackground,
        )
        // for all models, or one provider
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = scope == ModelExits.DEFAULT,
                onClick = { if (scope != ModelExits.DEFAULT) actions.open(ModelExits.DEFAULT) },
                enabled = !ui.choosing,
                label = { Text(stringResource(id = R.string.models_exits_all)) },
            )
            providers.forEach { shown ->
                FilterChip(
                    selected = scope == shown.provider,
                    onClick = { if (scope != shown.provider) actions.open(shown.provider) },
                    enabled = !ui.choosing,
                    label = { Text(shown.provider) },
                )
            }
        }
        // the way in force now, from the models key
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MainTintedBackgroundBase).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(modelExitWords(current.exit, locale), style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
            modelExitSeesWords(current.exit)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = TextMuted) }
            if (!current.chosen) {
                Text(stringResource(id = R.string.models_exits_not_chosen), style = MaterialTheme.typography.labelSmall, color = TextFaint)
            }
            if (provider?.tee == true) {
                Text(stringResource(id = R.string.models_exits_tee), style = MaterialTheme.typography.labelSmall, color = TextFaint)
            }
        }
        ui.away?.let { away ->
            Text(
                stringResource(id = R.string.models_exits_away, modelExitWords(away, locale)),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = Amber,
            )
        }
        if (ui.failed) {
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
        when (val choices = ui.choices) {
            ModelExitsPart.Loading -> repeat(2) {
                Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(10.dp)).background(MainBorderBase).skeletonShimmer())
            }
            ModelExitsPart.Failed -> {
                Text(stringResource(id = R.string.sidecar_state_unavailable), style = MaterialTheme.typography.bodyMedium)
                URButton(onClick = actions::retry) { style -> Text(stringResource(id = R.string.try_again), style = style) }
            }
            ModelExitsPart.Coming -> ModelExitsComing()
            is ModelExitsPart.Ready -> choices.choices.forEach { choice ->
                ModelExitRow(choice, current, ui, choosable(choice), actions, locale)
            }
        }
    }
}

@Composable
private fun ModelExitRow(
    choice: ModelExitChoice,
    current: ModelExitFor,
    ui: ModelExitsUi,
    choosable: Boolean,
    actions: ModelExitsActions,
    locale: Locale,
) {
    val inForce = choice.exit == current.exit
    val refusal = modelExitRefusalWords(choice)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, if (inForce) BlueMedium else MainBorderBase, RoundedCornerShape(10.dp))
            .then(if (choosable && !inForce) Modifier.clickable(role = Role.Button) { actions.choose(choice.exit) } else Modifier)
            .semantics { if (inForce) selected = true }
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            modelExitWords(choice.exit, locale),
            style = MaterialTheme.typography.bodyMedium,
            color = if (refusal == null && choice.exit != ui.away) TextOnBackground else TextMuted,
        )
        modelExitSeesWords(choice.exit)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = TextMuted) }
        // a refused way is shown with its reason, never hidden
        refusal?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Amber) }
    }
}

@Composable
private fun ModelExitsComing() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MainBorderBase, RoundedCornerShape(10.dp))
            .background(Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(stringResource(id = R.string.coming_soon), style = MaterialTheme.typography.labelSmall, color = Pink)
        Text(stringResource(id = R.string.models_exits_coming), style = MaterialTheme.typography.labelSmall, color = TextFaint)
    }
}
