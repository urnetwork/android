package com.bringyour.network.ui.account.keys

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarProviderKeyModelRow
import com.bringyour.sdk.SidecarProviderKeyModelRowList
import com.bringyour.sdk.SidecarProviderKeyPage
import com.bringyour.sdk.SidecarProviderKeyRow
import com.bringyour.sdk.SidecarProviderKeyStep
import com.bringyour.sdk.SidecarProviderKeysSnapshot
import com.bringyour.sdk.StringList

/*
 * The person's own provider keys as the sdk's controller has them, in plain
 * values read once off the main thread. No key is in them: the controller
 * takes one and never gives it back.
 */

@Immutable
internal data class ProviderKeysUi(
    val read: PageRead = PageRead(kitShown("loading", "", false)),
    val keys: List<ProviderKeyUi> = emptyList(),
    val canAddAddress: Boolean = false,
    // the most addresses, and models of one key
    val addressMaxCount: Long = 0,
    val modelMaxCount: Long = 0,
    val page: ProviderKeyPageUi? = null,
    val step: ProviderKeyStepUi? = null,
    // the last act that was not done, whose key, why (Sdk.SidecarProviderKeyError*), and what the provider said
    val errorKey: String = "",
    val errorId: String = "",
    val providerText: String = "",
    // the key that was just removed, which still works at its provider
    val removedName: String = "",
    val removedKeyPageUrl: String = "",
)

/** A listed provider, connected or not, or an address of the person's own. [state] is a Sdk.SidecarProviderKey* value. */
@Immutable
internal data class ProviderKeyUi(
    val key: String,
    val provider: String,
    val name: String,
    val address: String = "",
    val state: String = "",
    // Sdk.SidecarProviderKeyNotice* values, the most urgent first
    val notices: List<String> = emptyList(),
    // how many of them ask for the person: with one the key has the mark for attention
    val asksCount: Int = 0,
    val revision: String = "",
    val noLimit: Boolean = false,
    val limitNanoUsd: Long = 0,
    // null while it is not known, which is not 0
    val spentNanoUsd: Long? = null,
    val unsettledNanoUsd: Long = 0,
    val unconfirmedNoLimit: Boolean = false,
    val unconfirmedLimitNanoUsd: Long = 0,
    val unconfirmedModelCount: Long = 0,
    val keyPageUrl: String = "",
    val canConnect: Boolean = false,
    val canReplace: Boolean = false,
    val canRemove: Boolean = false,
    val canChoose: Boolean = false,
    val canCheck: Boolean = false,
    // a Sdk.SidecarModelTier* value
    val tierId: String = "",
)

/** What a model costs for a million tokens, and what its fields begin with. */
@Immutable
internal data class KeyModelPrice(
    val inputNanoUsd: Long,
    val outputNanoUsd: Long,
    val inputText: String = "",
    val outputText: String = "",
    // the person entered it, and can change it
    val persons: Boolean = false,
)

@Immutable
internal data class KeyModelUi(
    val key: String,
    val title: String,
    val windowTokenCount: Long = 0,
    val windowAssumed: Boolean = false,
    // null for "price unknown"
    val price: KeyModelPrice? = null,
    val chosen: Boolean = false,
    val canChoose: Boolean = true,
)

/** Another program that may spend from the key. Only the switch of this device is turned here. */
@Immutable
internal data class KeyAppUi(
    val key: String,
    val deviceName: String,
    val here: Boolean,
    val harness: String,
    val name: String,
    val allowed: Boolean,
    val canAllow: Boolean,
)

@Immutable
internal data class KeyUseUi(val nanoUsd: Long, val inputTokens: Long, val outputTokens: Long)

@Immutable
internal data class KeyUsageUi(val key: String, val name: String, val month: KeyUseUi, val allTime: KeyUseUi, val notReported: Long)

@Immutable
internal data class ProviderKeyPageUi(
    val row: ProviderKeyUi,
    val models: List<KeyModelUi> = emptyList(),
    val apps: List<KeyAppUi> = emptyList(),
    val usageRead: PageRead = PageRead(kitShown("loading", "", false)),
    val usage: List<KeyUsageUi> = emptyList(),
)

/** What is asked or shown on the way of an act: [kind] is a Sdk.SidecarProviderKeyStep* value. */
@Immutable
internal data class ProviderKeyStepUi(
    val revision: String = "",
    val kind: String = "",
    val act: String = "",
    val provider: String = "",
    // "" for an address that has no name yet
    val name: String = "",
    val address: String = "",
    val host: String = "",
    val changed: Boolean = false,
    val text: String = "",
    val exposed: List<String> = emptyList(),
    val private: List<String> = emptyList(),
    val keyPageUrl: String = "",
    val needsWorkspace: Boolean = false,
    val keyAgain: Boolean = false,
    // a Sdk.SidecarProviderKeyList* value
    val listState: String = "",
    val models: List<KeyModelUi> = emptyList(),
    val modelCount: Long = 0,
    val moreModels: Boolean = false,
    val chosenCount: Long = 0,
    val unpricedCount: Long = 0,
    val noLimit: Boolean = false,
    val limitText: String = "",
    val canSave: Boolean = false,
    val unchecked: Boolean = false,
    val open: Boolean = false,
    val errorId: String = "",
    val otherName: String = "",
    val providerText: String = "",
)

internal fun providerKeysUi(snapshot: SidecarProviderKeysSnapshot): ProviderKeysUi = ProviderKeysUi(
    read = snapshot.read.toPage(),
    keys = sdkValues(snapshot.keys.len(), snapshot.keys::get, ::keyUi),
    canAddAddress = snapshot.canAddAddress,
    addressMaxCount = snapshot.addressMaxCount,
    modelMaxCount = snapshot.modelMaxCount,
    page = snapshot.page?.let(::pageUi),
    step = snapshot.step?.let(::stepUi),
    errorKey = snapshot.errorKey,
    errorId = snapshot.errorId,
    providerText = snapshot.providerText,
    removedName = snapshot.removedName,
    removedKeyPageUrl = snapshot.removedKeyPageUrl,
)

private fun strings(list: StringList): List<String> = sdkValues(list.len(), list::get) { it }

private fun keyUi(row: SidecarProviderKeyRow) = ProviderKeyUi(
    key = row.key, provider = row.provider, name = row.name, address = row.address, state = row.state, notices = strings(row.notices), asksCount = row.asksCount.toInt(),
    revision = row.revision, noLimit = row.noLimit, limitNanoUsd = row.limitNanoUsd, spentNanoUsd = if (row.spentKnown) row.spentNanoUsd else null,
    unsettledNanoUsd = row.unsettledNanoUsd, unconfirmedNoLimit = row.unconfirmedNoLimit, unconfirmedLimitNanoUsd = row.unconfirmedLimitNanoUsd,
    unconfirmedModelCount = row.unconfirmedModelCount, keyPageUrl = row.keyPageUrl, canConnect = row.canConnect, canReplace = row.canReplace,
    canRemove = row.canRemove, canChoose = row.canChoose, canCheck = row.canCheck,
    tierId = row.tierId,
)

private fun modelsUi(rows: SidecarProviderKeyModelRowList): List<KeyModelUi> = sdkValues(rows.len(), rows::get, ::modelUi)

private fun modelUi(row: SidecarProviderKeyModelRow) = KeyModelUi(
    key = row.key, title = row.title, windowTokenCount = row.windowTokenCount, windowAssumed = row.windowAssumed,
    price = if (row.priceKnown) KeyModelPrice(row.inputNanoUsd, row.outputNanoUsd, row.inputText, row.outputText, row.priceIsPersons) else null,
    chosen = row.chosen, canChoose = row.canChoose,
)

private fun pageUi(page: SidecarProviderKeyPage) = ProviderKeyPageUi(
    row = keyUi(page.row),
    models = modelsUi(page.models),
    apps = sdkValues(page.apps.len(), page.apps::get) { KeyAppUi(it.key, it.deviceName, it.here, it.harness, it.name, it.allowed, it.canAllow) },
    usageRead = page.usageRead.toPage(),
    usage = sdkValues(page.usage.len(), page.usage::get) {
        KeyUsageUi(
            it.key, it.name,
            month = KeyUseUi(it.monthNanoUsd, it.monthInputTokens, it.monthOutputTokens),
            allTime = KeyUseUi(it.allTimeNanoUsd, it.allTimeInputTokens, it.allTimeOutputTokens),
            notReported = it.notReportedCallCount,
        )
    },
)

private fun stepUi(step: SidecarProviderKeyStep) = ProviderKeyStepUi(
    revision = step.revision, kind = step.kind, act = step.act, provider = step.provider, name = step.name, address = step.address, host = step.host,
    changed = step.changed, text = step.text, exposed = strings(step.exposedLines), private = strings(step.privateLines), keyPageUrl = step.keyPageUrl,
    needsWorkspace = step.needsWorkspace, keyAgain = step.keyAgain, listState = step.listState, models = modelsUi(step.models),
    modelCount = step.modelCount, moreModels = step.moreModels, chosenCount = step.chosenCount, unpricedCount = step.unpricedCount,
    noLimit = step.noLimit, limitText = step.limitText, canSave = step.canSave, unchecked = step.unchecked, open = step.open, errorId = step.errorId,
    otherName = step.otherName, providerText = step.providerText,
)
