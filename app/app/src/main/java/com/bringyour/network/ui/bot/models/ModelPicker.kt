package com.bringyour.network.ui.bot.models

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.attached.HarnessOffer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/** The stable task ids from the host, in display order. */
internal enum class ModelTask(val id: String) {
    CHAT("chat"),
    QUICK_FIX("quick_fix"),
    HARD_BUG("hard_bug"),
    BUILD("build"),
    FILES("files"),
    OPS("ops"),
    RESEARCH("research"),
}

@Serializable
internal data class PickerMetrics(
    val success: Double = 0.0,
    @SerialName("nano_usd_per_pass") val nanoUsdPerPass: Double = 0.0,
    @SerialName("minutes_per_pass") val minutesPerPass: Double = 0.0,
)

@Serializable
internal data class PickerTag(
    val display: String = "",
    val status: String = "",
    val detail: String = "",
    val measured: String = "",
    val projected: Boolean = false,
    val recommended: Boolean = false,
    val disabled: Boolean = false,
    val source: String = "",
    @SerialName("price_date") val priceDate: String = "",
    @SerialName("combination_metrics") val combination: PickerMetrics = PickerMetrics(),
    @SerialName("baseline_metrics") val baseline: PickerMetrics = PickerMetrics(),
)

@Serializable
internal data class PickerMember(
    val name: String,
    val label: String,
    val signed: Boolean,
    val harness: String = "",
    val measured: Boolean = false,
    val efforts: List<String>? = null,
    @SerialName("measured_on") val measuredOn: String = "",
    @SerialName("disclosure_line") val disclosure: String = "",
    val names: List<String>? = null,
    val kind: String = "",
    val provider: String = "",
    val attached: HarnessOffer? = null,
    val unavailable: String = "",
    @SerialName("refused_by") val refusedBy: String = "",
) {
    val session get() = kind == "attached" || attached != null || name.startsWith("harness/") || provider.startsWith("harness:")
    val taskRefused get() = refusedBy.isNotEmpty() || unavailable == "model_refused"
}

@Serializable
internal data class PickerSuggestion(
    val combination: String = "",
    val reason: String,
    val tests: String = "",
)

@Serializable
internal data class PickerRow(
    val id: String,
    val name: String,
    val group: String,
    val price: String,
    val privacy: String,
    val local: Boolean,
    val free: Boolean,
    val tag: PickerTag,
    val worker: PickerMember? = null,
    val mentor: PickerMember? = null,
    val own: Boolean = false,
    @SerialName("whole_task") val wholeTask: Boolean = false,
    val disabled: String = "",
    val acknowledge: Boolean = false,
    val why: String = "",
    @SerialName("suggested_mentor") val suggestion: PickerSuggestion? = null,
) {
    /** Keep the qualifier with the number even on a narrow screen. */
    fun badgeText(projected: String): String {
        if (disabled.isNotEmpty()) return disabled
        if (tag.display.isEmpty()) return tag.status
        if (!tag.projected) return tag.display
        return tag.display.removeSuffix(" · projected") + " · " + projected
    }

    val session get() = id.startsWith("attached+") || worker?.session == true || mentor?.session == true

    val enabled: Boolean
        get() {
            val primary = worker ?: return false
            if (session || disabled.isNotEmpty() || tag.disabled) return false
            if (wholeTask) return mentor == null && '+' !in id
            val paired = mentor ?: return '+' !in id
            if (primary.name == paired.name || '+' in primary.name || '+' in paired.name) return false
            return id == "${primary.name}+mentor:${paired.name}" || id == "${primary.name}+fallback:${paired.name}"
        }

    /** A newer settings answer can remove a choice before the next catalog arrives. */
    fun taskAllowed(settings: ModelsSettings): Boolean {
        if (settings.unreadable || settings.readRule != null || settings.teeOnly) return false
        val member = worker ?: return false
        if (member.taskRefused) return false
        return settings.allow?.any { it == "*" || it == "harness:*" || it == member.provider } ?: true
    }

    /** A session is a separate task, never a worker, default, pair or trusted label. */
    fun taskOffer(now: Long): String? {
        val member = worker ?: return null
        val offer = member.attached ?: return null
        if (!wholeTask || member.kind != "attached" || member.signed || member.label != "none" ||
            local || free || own || mentor != null || suggestion != null || acknowledge || tag.recommended || tag.disabled ||
            disabled.isNotBlank() || member.unavailable.isNotBlank() || member.refusedBy.isNotBlank()
        ) return null
        if (member.name != offer.name || !offer.name.startsWith("harness/${offer.binary}/") ||
            member.provider != "harness:${offer.binary}" || member.efforts?.lastOrNull() != offer.effort ||
            offer.path.isBlank() || id != "attached+${offer.id}" || !offer.id.matches(OFFER_ID)
        ) return null
        return offer.id.takeIf { offer.available(now) }
    }

    companion object {
        private val OFFER_ID = Regex("[0-9a-f]{64}")
    }

    val signed: Boolean
        get() = worker?.signed == true && mentor?.signed != false
}

/** The host sorts the rows and applies its own prices, privacy and capability gate. */
@Serializable
internal data class PickerListing(
    val task: String,
    val title: String,
    val baseline: String = "",
    val pick: String = "",
    val recommendations: List<String>,
    val rows: List<PickerRow>,
) {
    /** A refining model is a single canonical id. Preserve the effort from this row. */
    fun singleModels(): PickerListing {
        val singles = rows.filter { row ->
            val member = row.worker
            member != null && !row.session && !row.wholeTask && row.mentor == null && row.id.isNotBlank() && '+' !in row.id &&
                (row.id == member.name || row.id in member.names.orEmpty())
        }
        return copy(
            pick = "",
            recommendations = recommendations.filter { id -> singles.any { it.id == id } },
            rows = singles,
        )
    }

    fun row(id: String) = rows.firstOrNull { it.id == id }

    companion object {
        fun read(json: String, task: ModelTask): PickerListing {
            val listing = SidecarJson.decodeFromString<PickerListing>(json)
            require(listing.task == task.id)
            val ids = listing.rows.map { it.id }.toSet()
            require("" !in ids && ids.size == listing.rows.size)
            require(listing.pick.isEmpty() || listing.pick in ids)
            require(listing.row(listing.pick)?.session != true)
            val offers = listing.rows.mapNotNull { it.worker?.attached?.id }
            require(offers.distinct().size == offers.size)
            require(listing.recommendations.all { id ->
                listing.row(id)?.let { it.enabled && it.tag.recommended && it.signed } == true
            })
            return listing
        }
    }
}

/** A T14 page edits one version of the entry agent. It cannot reset member defaults. */
internal data class ModelPickerProgram(val programId: String, val version: String, val task: String, val id: String) {
    val initialTask get() = ModelTask.entries.firstOrNull { it.id == task } ?: ModelTask.CHAT
}
