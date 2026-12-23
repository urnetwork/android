package com.bringyour.network.ui.bot.models

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarModelAllowPage
import com.bringyour.sdk.SidecarModelExit
import com.bringyour.sdk.SidecarModelExitsPage
import com.bringyour.sdk.SidecarModelResetReview
import com.bringyour.sdk.SidecarModelResidency
import com.bringyour.sdk.SidecarModelSettingsSnapshot

/*
 * Settings > Models (DESIGN-UI T49), where models may run (T62) and how their
 * calls leave (T24) as the sdk's controller has them, in plain values read
 * once off the main thread.
 */

@Immutable
internal data class ModelSettingsUi(
    val read: PageRead = PageRead(kitShown("loading", "", false)),
    val canChange: Boolean = false,
    val unreadable: Boolean = false,
    val unreadableReason: String = "",
    val picks: List<ModelPickUi> = emptyList(),
    val default: ModelDefaultUi = ModelDefaultUi(),
    val teeOnly: Boolean = false,
    val teamTeeOnly: Boolean = false,
    val cache: ModelCacheUi? = null,
    val allowsEvery: Boolean = true,
    val allowedCount: Int = 0,
    val modelCount: Int = 0,
    val allow: ModelAllowUi? = null,
    // as it is chosen on the page, null where it can't be changed here
    val residency: ModelResidencyUi? = null,
    val residencySaved: ModelResidencyUi? = null,
    val residencyChanged: Boolean = false,
    val canSaveResidency: Boolean = false,
    val teamResidency: ModelResidencyUi? = null,
    // the companies whose models any rule but anywhere turns off
    val unnamedHolders: List<String> = emptyList(),
    val noTeeProviders: List<String> = emptyList(),
    val exits: List<ModelExitUi> = emptyList(),
    val exitsPage: ModelExitsUi? = null,
    val reset: ModelResetUi? = null,
    val errorAct: String = "",
    val errorId: String = "",
)

/** What a type of task runs on. [uses] is a Sdk.SidecarModelUses* value. */
@Immutable
internal data class ModelPickUi(
    val task: String,
    val uses: String,
    val worker: String,
    val mentor: String,
    val local: Boolean,
    val unavailable: Boolean,
)

@Immutable
internal data class ModelDefaultUi(
    val uses: String = "",
    val key: String = "",
    val name: String = "",
    val local: Boolean = false,
    val effort: String = "",
    val efforts: List<String> = emptyList(),
    val unavailable: Boolean = false,
)

/** [mode] is a Sdk.SidecarModelCache* value; [line] is the core's own. */
@Immutable
internal data class ModelCacheUi(val mode: String, val line: String, val shares: List<Pair<String, Long>>)

@Immutable
internal data class ModelResidencyUi(val rule: String, val places: List<String>)

@Immutable
internal data class ModelAllowUi(
    val query: String,
    val rows: List<ModelAllowRowUi>,
    val more: KitMore,
    val totalCount: Int,
    val nameCount: Int,
    val nameMaxCount: Int,
    val canSave: Boolean,
    val saving: Boolean,
)

@Immutable
internal data class ModelAllowRowUi(
    val key: String,
    val name: String,
    val providerName: String,
    val label: String,
    val local: Boolean,
    val allowed: Boolean,
    val nameCount: Int,
)

/** How calls leave, for every company with "" as [provider], or for one. */
@Immutable
internal data class ModelExitUi(
    val provider: String,
    val providerName: String,
    val tee: Boolean,
    val kind: String,
    val target: String,
    val own: Boolean,
)

@Immutable
internal data class ModelExitsUi(val read: PageRead, val now: ModelExitUi?, val rows: List<ModelExitRowUi>)

@Immutable
internal data class ModelExitRowUi(
    val key: String,
    val kind: String,
    val target: String,
    val chosen: Boolean,
    val away: Boolean,
    val canChoose: Boolean,
    val refusedBy: String,
    val refusal: String,
)

@Immutable
internal data class ModelResetUi(val read: PageRead, val rows: List<ModelResetRowUi>, val revision: String, val changed: Boolean, val saving: Boolean)

@Immutable
internal data class ModelResetRowUi(
    val task: String,
    val name: String,
    val price: String,
    val privacy: String,
    val local: Boolean,
    val free: Boolean,
    val disclosures: List<String>,
)

internal fun modelSettingsUi(snapshot: SidecarModelSettingsSnapshot, previous: ModelSettingsUi?): ModelSettingsUi {
    val default = snapshot.defaultModel
    return ModelSettingsUi(
        read = snapshot.read.toPage(),
        canChange = snapshot.canChange,
        unreadable = snapshot.unreadable,
        unreadableReason = snapshot.unreadableReason,
        picks = sdkValues(snapshot.picks.len(), snapshot.picks::get) {
            ModelPickUi(it.task, it.uses, it.worker, it.mentor, it.local, it.unavailable)
        },
        default = if (default == null) {
            ModelDefaultUi()
        } else {
            ModelDefaultUi(default.uses, default.key, default.name, default.local, default.effort, modelStrings(default.efforts), default.unavailable)
        },
        teeOnly = snapshot.teeOnly,
        teamTeeOnly = snapshot.teamTeeOnly,
        cache = if (snapshot.canSetCache) {
            ModelCacheUi(snapshot.cacheLonger, snapshot.cacheLine, sdkValues(snapshot.cacheRows.len(), snapshot.cacheRows::get) { it.name to it.cachedBasisPoints })
        } else {
            null
        },
        allowsEvery = snapshot.allowsEvery,
        allowedCount = snapshot.allowedCount.toInt(),
        modelCount = snapshot.modelCount.toInt(),
        allow = snapshot.allow?.let { allowUi(it, previous?.allow) },
        residency = snapshot.residency?.let(::residencyUi),
        residencySaved = snapshot.residencySaved?.let(::residencyUi),
        residencyChanged = snapshot.residencyChanged,
        canSaveResidency = snapshot.canSaveResidency,
        teamResidency = snapshot.teamResidency?.let(::residencyUi),
        unnamedHolders = modelStrings(snapshot.unnamedHolders),
        noTeeProviders = modelStrings(snapshot.noTeeProviders),
        exits = sdkValues(snapshot.exits.len(), snapshot.exits::get, ::exitUi),
        exitsPage = snapshot.exitsPage?.let(::exitsUi),
        reset = snapshot.reset?.let(::resetUi),
        errorAct = snapshot.errorAct,
        errorId = snapshot.errorId,
    )
}

private fun residencyUi(residency: SidecarModelResidency) = ModelResidencyUi(residency.rule, modelStrings(residency.places))

private fun allowUi(page: SidecarModelAllowPage, previous: ModelAllowUi?) = ModelAllowUi(
    query = page.query,
    rows = page.list.rows(previous?.rows, page.rows::get) {
        ModelAllowRowUi(it.key, it.name, it.providerName, it.label, it.local, it.allowed, it.nameCount.toInt())
    },
    more = kitMore(page.list.hasOlder, page.list.older),
    totalCount = page.list.totalCount.toInt(),
    nameCount = page.nameCount.toInt(),
    nameMaxCount = page.nameMaxCount.toInt(),
    canSave = page.canSave,
    saving = page.saving,
)

private fun exitUi(exit: SidecarModelExit) = ModelExitUi(exit.provider, exit.providerName, exit.tee, exit.kind, exit.target, exit.own)

private fun exitsUi(page: SidecarModelExitsPage) = ModelExitsUi(
    read = page.read.toPage(),
    now = page.now?.let(::exitUi),
    rows = sdkValues(page.rows.len(), page.rows::get) {
        ModelExitRowUi(it.key, it.kind, it.target, it.chosen, it.away, it.canChoose, it.refusedBy, it.refusal)
    },
)

private fun resetUi(review: SidecarModelResetReview) = ModelResetUi(
    read = review.read.toPage(),
    rows = sdkValues(review.rows.len(), review.rows::get) {
        ModelResetRowUi(it.task, it.name, it.price, it.privacy, it.local, it.free, modelStrings(it.disclosures))
    },
    revision = review.revision,
    changed = review.changed,
    saving = review.saving,
)
