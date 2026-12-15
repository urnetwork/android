package com.bringyour.network.ui.bot.exits

import com.bringyour.network.ui.bot.models.ModelEntry
import com.bringyour.network.ui.bot.models.ModelKind
import java.util.Locale

/*
 * T24, Leaves from (DESIGN-UI T24, DESIGN-COMPUTE §30.8, CO-55): where a
 * remote model's calls leave, read from the person's models key, and what the
 * company would see by each way, as pure functions. The key's spelling is the
 * core's (sidecar/models_egress.go): device, auto, auto:<country>,
 * exit:<name> or enclave:<name>, keyed by a provider or by "default".
 */

/** One way a remote model's calls may leave. */
internal sealed interface ModelExit {
    // this device's own route: its address, or its VPN's exit while the VPN is on (QD-1775)
    data object Device : ModelExit

    // URnetwork, the network choosing the exit; country a lowercase two-letter code, "" for any
    data class Auto(val country: String) : ModelExit

    // an exit of the network, by its name
    data class Exit(val name: String) : ModelExit

    // one of the person's enclaves, by its name
    data class Enclave(val name: String) : ModelExit

    // a spelling this app does not know: shown as such, never chosen
    data class Unknown(val raw: String) : ModelExit
}

/** What the company a call reaches would see, by way (§30.8's table). */
internal enum class ModelExitSees { DEVICE, EXIT, ENCLAVE, UNKNOWN }

/** Why the sdk says this device may not take a way (the core's ModelEgressRefusal). */
internal enum class ModelExitRefusal { NONE, PAGE, POLICY, EGRESS_MODE, OTHER }

/** One way the sdk lists for this device (the core's ModelEgressChoice). */
internal data class ModelExitChoice(
    val exit: ModelExit,
    // the kind of address the company sees: device or network_exit, as the core names it
    val addressKind: String,
    val refusal: ModelExitRefusal,
    // the sdk's own words for a refusal, shown where the app has none of its own
    val refusalText: String,
)

/** The way a scope's calls take, and whether the person chose it or it is the path's default. */
internal data class ModelExitFor(val exit: ModelExit, val chosen: Boolean)

/** A remote provider in the catalog, for the sheet's "one provider" scopes. */
internal data class ModelExitProvider(
    val provider: String,
    // its calls go through the person's own plan, whose default way is this device
    val plan: Boolean,
    // every model of it runs in a TEE, so its calls reach URnetwork's broker, never the provider from the person
    val tee: Boolean,
)

internal object ModelExits {
    // the models key's entry for every remote model (the core's harnessModelsFieldDefault)
    const val DEFAULT = "default"
}

/** The way raw spells, by the core's syntax (models_egress.go's valid); anything else is Unknown. */
internal fun modelExitOf(raw: String): ModelExit {
    when (raw) {
        "device" -> return ModelExit.Device
        "auto" -> return ModelExit.Auto("")
    }
    val separator = raw.indexOf(':')
    if (separator < 0) return ModelExit.Unknown(raw)
    val kind = raw.substring(0, separator)
    val target = raw.substring(separator + 1)
    return when {
        kind == "auto" && target.length == 2 && target.all { it in 'a'..'z' } -> ModelExit.Auto(target)
        kind == "exit" && target.isNotEmpty() && target.none { it == ':' || it.isWhitespace() || it.isISOControl() } ->
            ModelExit.Exit(target)
        kind == "enclave" && target.isNotEmpty() && target.trim() == target && target.none { it == ':' || it.isISOControl() } ->
            ModelExit.Enclave(target)
        else -> ModelExit.Unknown(raw)
    }
}

/** How the models key spells exit; null for an unknown one, which is never sent. */
internal fun modelExitValue(exit: ModelExit): String? = when (exit) {
    ModelExit.Device -> "device"
    is ModelExit.Auto -> if (exit.country.isEmpty()) "auto" else "auto:${exit.country}"
    is ModelExit.Exit -> "exit:${exit.name}"
    is ModelExit.Enclave -> "enclave:${exit.name}"
    is ModelExit.Unknown -> null
}

/**
 * The way scope's calls take off a page (the core's modelEgressOnLeg): the
 * person's choice for the provider, else their choice for every remote model,
 * else the path's own, this device for a plan's calls and URnetwork for a
 * direct one's (§30.8's defaults).
 */
internal fun modelExitFor(egress: Map<String, String>, scope: String, plan: Boolean): ModelExitFor {
    val raw = (if (scope == ModelExits.DEFAULT) null else egress[scope]) ?: egress[ModelExits.DEFAULT]
    if (raw != null) return ModelExitFor(modelExitOf(raw), chosen = true)
    return ModelExitFor(if (plan) ModelExit.Device else ModelExit.Auto(""), chosen = false)
}

/** The providers whose own choice the person may see and make, each once, in the catalog's order. */
internal fun modelExitProviders(entries: List<ModelEntry>): List<ModelExitProvider> =
    entries.filter { it.kind != ModelKind.LOCAL && it.provider.isNotEmpty() && it.provider != ModelExits.DEFAULT }
        .groupBy { it.provider }
        .map { (provider, of) ->
            ModelExitProvider(
                provider = provider,
                plan = of.all { it.kind == ModelKind.PLAN },
                tee = of.all { it.kind == ModelKind.TEE },
            )
        }

/** The providers the person chose a way for, apart from every remote model's, in the key's order. */
internal fun modelExitOverrides(egress: Map<String, String>): List<Pair<String, ModelExit>> =
    egress.filterKeys { it != ModelExits.DEFAULT }.map { (provider, raw) -> provider to modelExitOf(raw) }

/** What the company sees by exit (§30.8). */
internal fun modelExitSees(exit: ModelExit): ModelExitSees = when (exit) {
    ModelExit.Device -> ModelExitSees.DEVICE
    is ModelExit.Auto, is ModelExit.Exit -> ModelExitSees.EXIT
    is ModelExit.Enclave -> ModelExitSees.ENCLAVE
    is ModelExit.Unknown -> ModelExitSees.UNKNOWN
}

/** The refusal code's meaning; "" for a way this device may take. */
internal fun modelExitRefusalOf(code: String): ModelExitRefusal = when (code) {
    "" -> ModelExitRefusal.NONE
    "page" -> ModelExitRefusal.PAGE
    "policy" -> ModelExitRefusal.POLICY
    "egress_mode" -> ModelExitRefusal.EGRESS_MODE
    else -> ModelExitRefusal.OTHER
}

/**
 * Whether the person may take choice: one the sdk offers without a refusal,
 * spelled as this app knows, and not the way a run just found away.
 */
internal fun modelExitChoosable(choice: ModelExitChoice, away: ModelExit?): Boolean =
    choice.refusal == ModelExitRefusal.NONE && choice.refusalText.isEmpty() &&
        choice.exit !is ModelExit.Unknown && choice.exit != away

/** A country's name in locale, from its two-letter code; the code itself where the locale knows no name. */
internal fun modelExitCountryName(code: String, locale: Locale): String {
    val region = code.uppercase(Locale.ROOT)
    val name = runCatching { Locale.Builder().setRegion(region).build().getDisplayCountry(locale) }.getOrNull()
    return name?.takeIf { it.isNotEmpty() && it != region } ?: region
}
