package com.bringyour.network.ui.bot.models

import com.bringyour.network.ui.bot.BotRead

/*
 * T4's seam over the sdk's Models() (DESIGN-UI T4, DESIGN-COMPUTE §6.3-§6.5,
 * §15.3, §16.4): the catalog, the person's models key and this device's
 * pulls, in the app's own types, so the state machine and its tests load
 * nothing of the sdk.
 */

/**
 * The catalog's modes (§6.3): on this device, in a TEE, direct to a provider
 * without one, or through the person's own ChatGPT or Grok plan (§30.7).
 */
internal enum class ModelKind { LOCAL, TEE, DIRECT, PLAN, OTHER }

/** How far a local model's file is on this device. */
internal enum class ModelFileState { WHOLE, PART, ABSENT }

/** A decode rate the release measured on a reference device. */
internal data class ModelDecodeRate(val device: String, val accelerator: String, val tokensPerSecond: Double)

/** A local model's file. */
internal data class ModelLocal(
    // 0 where this device has no engine to say which file it would load
    val byteCount: Long,
    val state: ModelFileState,
    val minMemoryByteCount: Long,
    val decodeRates: List<ModelDecodeRate>,
)

/** A remote model's prices per million tokens, in nano-USD, and its TEE's caveat. */
internal data class ModelPrices(
    val inputNanoUsdPerMillion: Long,
    val outputNanoUsdPerMillion: Long,
    val cachedInputNanoUsdPerMillion: Long,
    // §4.5: the provider's serving code is not measured
    val servingCodeUnmeasured: Boolean,
)

/** One model as the catalog lists it. */
internal data class ModelEntry(
    // the canonical name at the default effort, and every name it answers, one an effort
    val name: String,
    val names: List<String>,
    val alias: String,
    val provider: String,
    val kind: ModelKind,
    // none, AP, A1, A2 or local
    val label: String,
    val efforts: List<String>,
    val defaultEffort: String,
    val contextWindow: Long,
    // why this device may not use it, "" where it may
    val unavailable: String,
    // the provider's disclosure line from the signed policy, "" for none
    val disclosureLine: String,
    val local: ModelLocal?,
    val remote: ModelPrices?,
    // a signed source vouches for its name and label
    val signed: Boolean,
    val holderLine: String = "",
    val sellerEligible: Boolean = false,
)

/** Models().Catalog. */
internal data class ModelsCatalog(
    val entries: List<ModelEntry>,
    // the local model §6.5 recommends for this device, "" for none
    val recommended: String,
    // why the list holds no local model, or no remote one, "" where it does not say
    val localUnavailable: String,
    val remoteUnavailable: String,
    val cacheShares: List<ModelCacheShare> = emptyList(),
)

/** Input measured on this device over the router's 30-day window. */
internal data class ModelCacheShare(val model: String, val input: Long, val cached: Long, val writes: Long)

/** The person's models key (§16.4). */
internal data class ModelsSettings(
    // the default canonical name, "" for none
    val defaultModel: String,
    // the globs every model must match one of: null for every model, empty for none
    val allow: List<String>?,
    val teeOnly: Boolean,
    // the key does not read: every model is refused under allow
    val unreadable: Boolean,
    // where remote calls leave (§30.8, T24): the person's explicit choices, by "default" or a provider, each device,
    // auto, auto:<country>, exit:<name> or enclave:<name>; none where the path's own default holds
    val egress: Map<String, String> = mapOf(),
    // An older daemon cannot answer a placement or cache change.
    val placement: Boolean = false,
    val residency: ModelResidency = ModelResidency(),
    val networkResidency: ModelResidency? = null,
    val anySeller: Set<String> = emptySet(),
    val cacheLonger: String = "",
    val cacheLongerLine: String = "",
    // The current host's verified restriction. Omission on an older host grants no access.
    val readRule: ModelsReadRule? = null,
)

internal enum class ModelsReadRule { PERSONAL, TEAM }

/** A change to the models key, the person's own act. */
internal sealed interface ModelsChange {
    data class Default(val name: String) : ModelsChange

    data class TeeOnly(val on: Boolean) : ModelsChange

    data class Residency(val rule: ModelResidency) : ModelsChange

    data class Seller(val name: String, val on: Boolean) : ModelsChange

    data class CacheLonger(val mode: String) : ModelsChange

    // the globs allowed; ["*"] allows every model
    data class Allow(val globs: List<String>) : ModelsChange

    // where one provider's calls, or every remote model's ("default"), leave (§30.8, T24)
    data class Egress(val provider: String, val choice: String) : ModelsChange
}

internal enum class ModelPullState { RUNNING, DONE, FAILED }

/** One pull's status (CO-49): the file in hand by bytes, and its error's code where it failed. */
internal data class ModelPull(
    val name: String,
    val state: ModelPullState,
    val doneByteCount: Long,
    val byteCount: Long,
    // engine or model: which file is in hand
    val phase: String,
    // download_corrupt, download_unavailable, download_no_space, model_refused, canceled or pull_failed; "" for none
    val errorCode: String,
)

/** Told when the models' state changed here: a pull's news or end, a Remove, a SetSettings. */
internal interface ModelsListener {
    fun onModelsChanged()
}

/** Models() for T4. Each call answers once, on a worker thread. */
internal interface ModelsController {
    fun catalog(answer: (BotRead<ModelsCatalog>) -> Unit)

    fun settings(answer: (BotRead<ModelsSettings>) -> Unit)

    /** The pulls this Models() follows, and those that ended since. */
    fun pulls(answer: (BotRead<List<ModelPull>>) -> Unit)

    /** Pulls a local model: onStatus hears each status until it ends; answer says whether it started. */
    fun pull(name: String, onStatus: (ModelPull) -> Unit, answer: (BotRead<Unit>) -> Unit)

    fun remove(name: String, answer: (BotRead<Unit>) -> Unit)

    fun setSettings(change: ModelsChange, answer: (BotRead<Unit>) -> Unit)

    fun close()
}
