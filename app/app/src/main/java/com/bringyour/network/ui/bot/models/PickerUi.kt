package com.bringyour.network.ui.bot.models

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarModelCombination
import com.bringyour.sdk.SidecarModelFigures
import com.bringyour.sdk.SidecarModelMemberList
import com.bringyour.sdk.SidecarModelPickerSnapshot
import com.bringyour.sdk.SidecarModelRow
import com.bringyour.sdk.SidecarModelRowList
import com.bringyour.sdk.SidecarModelTag
import com.bringyour.sdk.StringList

/*
 * The model picker (DESIGN-UI T4, T47 and T48) as the sdk's controller has it,
 * in plain values read once off the main thread. Money is in nano-USD, -1 for
 * none. A name, a price line and a reason are the catalog's own words.
 */

@Immutable
internal data class PickerUi(
    val read: PageRead = PageRead(kitShown("loading", "", false)),
    val use: String = "",
    // a Sdk.SidecarModelTask* value
    val task: String = "",
    val showAll: Boolean = false,
    val query: String = "",
    // what the tags compare with
    val baseline: String = "",
    val recommended: List<ModelRowUi> = emptyList(),
    val rows: List<ModelRowUi> = emptyList(),
    val more: KitMore = KitMore.End,
    val totalCount: Int = 0,
    // the rows that Show all would add
    val hiddenCount: Int = 0,
    val searches: List<ModelSearchUi> = emptyList(),
    val sources: List<ModelSourceUi> = emptyList(),
    val canConnectGoogle: Boolean = false,
    // how many tiers are off, whose models are not in the list
    val tiersOffCount: Int = 0,
    val rulesUnreadable: Boolean = false,
    val confirm: ModelReviewUi? = null,
    val combination: CombinationUi? = null,
    // done with, for a program or a caller, and the model the caller asked for
    val saved: Boolean = false,
    val chosen: String = "",
    val errorAct: String = "",
    val errorId: String = "",
    // a Sdk.SidecarModelLocalNone* value, "" where the phone can run a model itself
    val localNoneId: String = "",
    // null for a person who has a model: it stands in the place of the list
    val noModel: NoModelUi? = null,
) {
    /** The pick is saved, or the caller's model chosen: the page has nothing left to ask. */
    val isDone: Boolean get() = saved || chosen.isNotEmpty()
}

@Immutable
internal data class ModelRowUi(
    val key: String,
    // the row as it is shown, which a pick names
    val revision: String,
    // a Sdk.SidecarModelGroup* value
    val group: String,
    val name: String,
    // a Sdk.SidecarModelTier* value, the lower one of a pair
    val tierId: String = "",
    // the catalog's name of each model the row stands for, a line each under the title
    val fullNames: List<String> = emptyList(),
    val price: String = "",
    val privacy: String = "",
    val holder: String = "",
    // the slug of a provider or of a key, and its name
    val provider: String = "",
    val providerName: String = "",
    val label: String = "",
    val labelSigned: Boolean = true,
    val inputNanoUsd: Long = -1,
    val outputNanoUsd: Long = -1,
    val local: Boolean = false,
    val free: Boolean = false,
    // a Sdk.SidecarModelWhy* value, "" for a row that is not recommended
    val whyId: String = "",
    val rank: Int = 0,
    val picked: Boolean = false,
    val efforts: List<String> = emptyList(),
    val disclosures: List<String> = emptyList(),
    val tag: ModelTagUi = ModelTagUi(),
    val tagOpen: Boolean = false,
    val canPick: Boolean = true,
    // why not, and a Sdk.SidecarModelFix* value for what helps
    val reason: String = "",
    val fix: String = "",
    val onDevice: ModelFileUi? = null,
    val session: ModelSessionUi? = null,
    val sellerEligible: Boolean = false,
    val anySeller: Boolean = false,
    // null while no run could change its seller
    val sellers: ModelSellersUi? = null,
)

/** The lowest offer among the [count] verified sellers of a model, in nano-dollars for a million tokens. */
@Immutable
internal data class ModelSellersUi(val count: Int, val inputNanoUsd: Long, val outputNanoUsd: Long)

/** What a tag says; [state] is a Sdk.SidecarModelTag* value. */
@Immutable
internal data class ModelTagUi(val state: String = "", val text: String = "", val detail: String = "", val measured: String = "")

/** The file of a model of this device; [state] is a Sdk.SidecarModelFile* value, [percent] -1 while the size isn't known. */
@Immutable
internal data class ModelFileUi(
    val state: String,
    val byteCount: Long = 0,
    val percent: Int = -1,
    val errorId: String = "",
    val memoryByteCount: Long = 0,
    val tokensPerSecond: Long = 0,
    val rateDevice: String = "",
)

/** A harness the person left open, which takes a whole task; [offerId] opens its review, "" while it can't take one. */
@Immutable
internal data class ModelSessionUi(
    val offerId: String,
    val state: String,
    val harness: String,
    val device: String,
    val effort: String,
    val permission: String,
    val path: String,
)

@Immutable
internal data class ModelSearchUi(val key: String, val providerName: String, val label: String, val usdPerSearch: String, val disclosure: String, val tierId: String = "")

/** Where tags come from; one that [opens] is an address of ur.io, any other is only shown. */
@Immutable
internal data class ModelSourceUi(val source: String, val priceDate: String, val opens: Boolean)

/** A model of a combination, with what the person is told of the company that runs it. */
@Immutable
internal data class ModelMemberUi(
    val name: String,
    // the catalog's, to copy, "" for a session
    val fullName: String,
    val providerName: String,
    val label: String,
    val labelSigned: Boolean,
    val disclosure: String,
    // "strong", "weak" or ""
    val harness: String,
    val harnessMeasured: Boolean,
    val harnessMeasuredOn: String,
    val tierId: String = "",
)

/** The question of a pick, whose companies the person is told of first. */
@Immutable
internal data class ModelReviewUi(
    val revision: String,
    // it changed while it was shown
    val changed: Boolean,
    val name: String,
    val price: String,
    val privacy: String,
    val members: List<ModelMemberUi>,
    val tierId: String = "",
)

/** T48. */
@Immutable
internal data class CombinationUi(
    val row: ModelRowUi,
    val members: List<ModelMemberUi>,
    val cells: List<ModelCellUi>,
    val figures: ModelFiguresUi?,
    val reference: ModelFiguresUi?,
    val source: String,
    val priceDate: String,
    val alternates: List<ModelAlternateUi>,
)

/** A combination's tag for one type of task, beside this device's own model. */
@Immutable
internal data class ModelCellUi(
    val task: String,
    val state: String,
    // it is no choice for the type
    val absent: Boolean,
    val tag: ModelTagUi?,
    val ownName: String,
    val ownTag: ModelTagUi?,
)

@Immutable
internal data class ModelFiguresUi(val success: Double, val nanoUsdPerTask: Long, val minutesPerTask: Double)

@Immutable
internal data class ModelAlternateUi(
    val key: String,
    val name: String,
    val fullNames: List<String>,
    val providerName: String,
    val price: String,
    val disclosure: String,
    val on: Boolean,
    val tierId: String = "",
)

/** The [snapshot] as plain values: its rows are the changes to [previous]'s. */
internal fun pickerUi(snapshot: SidecarModelPickerSnapshot, previous: PickerUi?): PickerUi {
    val list = snapshot.list
    return PickerUi(
        read = snapshot.read.toPage(), use = snapshot.use, task = snapshot.task, showAll = snapshot.showAll, query = snapshot.query,
        baseline = snapshot.baseline, recommended = modelRows(snapshot.recommended),
        rows = list.rows(previous?.rows, snapshot.rows::get, ::modelRow), more = kitMore(list.hasOlder, list.older),
        totalCount = list.totalCount.toInt(), hiddenCount = snapshot.hiddenCount.toInt(),
        searches = sdkValues(snapshot.search.len(), snapshot.search::get) {
            ModelSearchUi(it.key, it.providerName, it.label, it.usdPerSearch, it.disclosure, it.tierId)
        },
        sources = sdkValues(snapshot.sources.len(), snapshot.sources::get) { ModelSourceUi(it.source, it.priceDate, it.opens) },
        canConnectGoogle = snapshot.canConnectGoogle, tiersOffCount = snapshot.tiersOffCount.toInt(),
        rulesUnreadable = snapshot.settingsUnreadable,
        confirm = snapshot.confirm?.let {
            ModelReviewUi(it.revision, it.changed, it.name, it.price, it.privacy, modelMembers(it.members), it.tierId)
        },
        combination = snapshot.combination?.let(::combinationUi),
        saved = snapshot.saved, chosen = snapshot.chosen, errorAct = snapshot.errorAct, errorId = snapshot.errorId,
        localNoneId = snapshot.localNoneId, noModel = noModelUi(snapshot.noModel),
    )
}

private fun modelRows(rows: SidecarModelRowList): List<ModelRowUi> = sdkValues(rows.len(), rows::get, ::modelRow)

internal fun modelStrings(list: StringList): List<String> = sdkValues(list.len(), list::get) { it }

private fun modelRow(row: SidecarModelRow) = ModelRowUi(
    key = row.key, revision = row.revision, group = row.group, name = row.name, tierId = row.tierId, fullNames = modelStrings(row.fullNames),
    price = row.price, privacy = row.privacy,
    holder = row.holder, provider = row.provider, providerName = row.providerName, label = row.label, labelSigned = row.labelSigned,
    inputNanoUsd = row.inputNanoUsdPerMillion, outputNanoUsd = row.outputNanoUsdPerMillion, local = row.local, free = row.free,
    whyId = row.whyId, rank = row.rank.toInt(), picked = row.picked, efforts = modelStrings(row.efforts),
    disclosures = modelStrings(row.disclosures), tag = modelTag(row.tag), tagOpen = row.tagOpen, canPick = row.canPick,
    reason = row.reason, fix = row.fix,
    onDevice = row.onDevice?.let {
        ModelFileUi(
            it.state, it.byteCount, it.percent.toInt(), it.errorId, it.minMemoryByteCount, it.tokensPerSecond, it.rateDevice,
        )
    },
    session = row.session?.let { ModelSessionUi(it.offerId, it.state, it.harness, it.device, it.effort, it.permission, it.path) },
    sellerEligible = row.sellerEligible, anySeller = row.anySeller,
    sellers = row.sellers?.let {
        ModelSellersUi(it.count.toInt(), it.fromInputNanoUsdPerMillion, it.fromOutputNanoUsdPerMillion)
    },
)

private fun modelTag(tag: SidecarModelTag) = ModelTagUi(tag.state, tag.text, tag.detail, tag.measured)

private fun modelMembers(members: SidecarModelMemberList): List<ModelMemberUi> = sdkValues(members.len(), members::get) {
    ModelMemberUi(it.name, it.fullName, it.providerName, it.label, it.labelSigned, it.disclosure, it.harness, it.harnessMeasured, it.harnessMeasuredOn, it.tierId)
}

private fun combinationUi(combination: SidecarModelCombination) = CombinationUi(
    row = modelRow(combination.row), members = modelMembers(combination.members),
    cells = sdkValues(combination.cells.len(), combination.cells::get) {
        ModelCellUi(it.task, it.state, it.absent, it.tag?.let(::modelTag), it.ownName, it.ownTag?.let(::modelTag))
    },
    figures = combination.figures?.let(::modelFigures), reference = combination.reference?.let(::modelFigures),
    source = combination.source, priceDate = combination.priceDate,
    alternates = sdkValues(combination.alternates.len(), combination.alternates::get) {
        ModelAlternateUi(it.key, it.name, modelStrings(it.fullNames), it.providerName, it.price, it.disclosure, it.on, it.tierId)
    },
)

private fun modelFigures(figures: SidecarModelFigures) = ModelFiguresUi(figures.success, figures.nanoUsdPerTask, figures.minutesPerTask)
