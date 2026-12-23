package com.bringyour.network.ui.bot.models

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.sdk.Sdk
import java.text.Collator
import java.util.Locale

/** What a type of task runs on: "Gemma 4 E4B · Local · free · Default". */
@Composable
internal fun modelPickWords(pick: ModelPickUi): String {
    if (pick.uses == Sdk.SidecarModelUsesNone) return stringResource(R.string.models_allow_none)
    return kitFacts(
        pick.worker,
        pick.mentor,
        if (pick.local) stringResource(R.string.picker_free) else null,
        if (pick.uses == Sdk.SidecarModelUsesPick) null else stringResource(R.string.models_default),
        if (pick.unavailable) stringResource(R.string.picker_group_gone) else null,
    ).orEmpty()
}

internal fun modelResidencyRuleWords(rule: String): Int = when (rule) {
    Sdk.SidecarModelResidencyCustodian -> R.string.models_residency_custodian
    Sdk.SidecarModelResidencyAllow -> R.string.hotspot_proxy_allow
    Sdk.SidecarModelResidencyDeny -> R.string.bot_run_deny
    else -> R.string.models_residency_anywhere
}

internal fun modelPlaceName(place: String, locale: Locale): String =
    if (place == Sdk.SidecarModelPlaceEurope) place else Locale.Builder().setRegion(place).build().getDisplayCountry(locale).ifEmpty { place }

/** The places whose name or code has every word of [query], the bloc first and the others by name. */
internal fun modelPlaces(places: List<String>, query: String, locale: Locale): List<Pair<String, String>> {
    val words = query.lowercase(locale).split(' ').filter { it.isNotEmpty() }
    return places.map { it to modelPlaceName(it, locale) }
        .filter { (place, name) -> words.all { it in name.lowercase(locale) || it in place.lowercase(Locale.ROOT) } }
        .sortedWith(compareBy<Pair<String, String>> { it.first != Sdk.SidecarModelPlaceEurope }.thenBy(Collator.getInstance(locale)) { it.second })
}

/** "Allow · Germany, France", or the rule alone. */
@Composable
internal fun modelResidencyWords(residency: ModelResidencyUi, locale: Locale): String =
    kitFacts(stringResource(modelResidencyRuleWords(residency.rule)), residency.places.joinToString(", ") { modelPlaceName(it, locale) }.ifEmpty { null }).orEmpty()

/** The words of a way: "This device", "URnetwork in Germany", "office, an exit of your network". */
@Composable
internal fun modelExitWords(kind: String, target: String, locale: Locale): String = when (kind) {
    Sdk.SidecarModelExitDevice -> stringResource(R.string.models_exits_device)
    Sdk.SidecarModelExitAuto ->
        if (target.isEmpty()) stringResource(R.string.models_exits_auto) else stringResource(R.string.models_exits_auto_country, modelPlaceName(target, locale))
    Sdk.SidecarModelExitNamed -> stringResource(R.string.models_exits_exit, target)
    Sdk.SidecarModelExitEnclave -> stringResource(R.string.models_exits_enclave, target)
    else -> stringResource(R.string.models_exits_unknown)
}

/** What the company would see, 0 for a way this app doesn't know. */
internal fun modelExitSeesWords(kind: String): Int = when (kind) {
    Sdk.SidecarModelExitDevice -> R.string.models_exits_sees_device
    Sdk.SidecarModelExitAuto, Sdk.SidecarModelExitNamed -> R.string.models_exits_sees_exit
    Sdk.SidecarModelExitEnclave -> R.string.models_exits_sees_enclave
    else -> 0
}

/** Why a way can't be chosen, in the app's words where it has them, else the core's own. */
@Composable
internal fun modelExitRefusalWords(row: ModelExitRowUi, locale: Locale): String? = when {
    row.away -> stringResource(R.string.models_exits_away, modelExitWords(row.kind, row.target, locale))
    row.canChoose || row.chosen -> null
    row.refusedBy == "page" -> stringResource(R.string.models_exits_refused_page)
    row.refusedBy == "policy" -> stringResource(R.string.models_exits_refused_policy)
    row.refusedBy == "egress_mode" -> stringResource(R.string.models_exits_refused_egress_mode)
    else -> row.refusal.ifEmpty { stringResource(R.string.models_exits_refused_policy) }
}
