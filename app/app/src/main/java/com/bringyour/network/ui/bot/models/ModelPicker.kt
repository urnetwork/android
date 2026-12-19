package com.bringyour.network.ui.bot.models

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotRead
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

    fun visible(all: Boolean) = rows.filter { row ->
        val member = row.worker
        when {
            all -> true
            !row.session -> row.own || row.id == pick || row.enabled
            member == null || member.taskRefused -> false
            else -> member.attached?.closed == true || (row.disabled.isEmpty() && member.unavailable.isEmpty())
        }
    }

    fun row(id: String) = rows.firstOrNull { it.id == id }

    val best: PickerRow?
        get() = recommendations.firstOrNull()?.let(::row)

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

/** The seven views belong to one host and one verified sign-in. */
internal interface ModelPickerController {
    fun picker(answer: (BotRead<Map<ModelTask, PickerListing>>) -> Unit)
    fun setPick(task: ModelTask, id: String, acknowledged: Boolean, answer: (BotRead<Unit>) -> Unit)
    fun setProgramPick(
        program: ModelPickerProgram,
        task: ModelTask,
        id: String,
        acknowledged: Boolean,
        answer: (BotRead<Unit>) -> Unit,
    ) {
        answer(BotRead.Failed(""))
    }
    fun resetPicks(reviewed: Map<String, String>, answer: (BotRead<Unit>) -> Unit)
}

internal data class ModelPickerUi(
    val task: ModelTask = ModelTask.CHAT,
    val program: ModelPickerProgram? = null,
    val selectionOnly: Boolean = false,
    val lists: Map<ModelTask, PickerListing> = emptyMap(),
    val all: Boolean = false,
    val detail: String? = null,
    val comparison: String? = null,
    val explanation: Boolean = false,
    val settings: Boolean = false,
    val confirm: String? = null,
    val reset: Boolean = false,
    val saving: Boolean = false,
    val failed: Boolean = false,
) {
    val listing get() = lists[task]
    val personal get() = program == null && !selectionOnly
}

/** Each change must still name a visible row on the same member and host. */
internal class ModelPickerModel(private val post: (() -> Unit) -> Unit) {
    var ui by mutableStateOf(ModelPickerUi())
        private set

    private var host: ModelPickerController? = null
    var generation by mutableLongStateOf(0L)
        private set
    private var reading = false
    private var pending = false
    private var visible = false
    private var onProgramSaved: () -> Unit = {}
    private var scopeBinding: Long? = null
    private var onModelChosen: ((String) -> Unit)? = null

    fun target(program: ModelPickerProgram?, choose: ((String) -> Unit)? = null, onSaved: () -> Unit) {
        require(program == null || choose == null)
        onProgramSaved = onSaved
        onModelChosen = choose
        if (program == ui.program && (choose != null) == ui.selectionOnly) return
        generation++
        reading = false
        pending = false
        ui = ModelPickerUi(task = program?.initialTask ?: ModelTask.CHAT, program = program, selectionOnly = choose != null)
        scopeBinding = generation.takeIf { !ui.personal && host != null }
        refresh()
    }

    fun bind(next: ModelPickerController?) {
        if (next === host) return
        generation++
        host = next
        if (scopeBinding == null && !ui.personal && next != null) scopeBinding = generation
        ui = ModelPickerUi(task = ui.program?.initialTask ?: ModelTask.CHAT, program = ui.program, selectionOnly = ui.selectionOnly)
        reading = false
        pending = false
        refresh()
    }

    /** Do not keep a composition alive through its view model. */
    fun detach() {
        onModelChosen = null
        onProgramSaved = {}
    }

    fun show(on: Boolean) {
        if (visible == on) return
        visible = on
        if (on) refresh()
    }

    fun refresh() {
        val target = host ?: return
        if (!visible) return
        if (!ui.personal && scopeBinding != generation) {
            ui = ui.copy(failed = true)
            return
        }
        if (reading || ui.saving) {
            pending = true
            return
        }
        val requested = generation
        reading = true
        pending = false
        target.picker { answer ->
            post {
                if (requested != generation) return@post
                reading = false
                if (answer is BotRead.Ok && answer.value.keys.containsAll(ModelTask.entries)) {
                    val program = ui.program
                    val views = when {
                        ui.selectionOnly -> answer.value.mapValues { it.value.singleModels() }
                        program == null -> answer.value
                        else -> answer.value.mapValues { (task, list) ->
                            val rows = list.rows.filter { it.worker != null && !it.session }
                            val selected = program.id.takeIf { id -> task == program.initialTask && rows.any { it.id == id } }.orEmpty()
                            list.copy(pick = selected, rows = rows)
                        }
                    }
                    val changed = ui.lists != views
                    ui = ui.copy(
                        lists = views,
                        confirm = if (changed) null else ui.confirm,
                        reset = !changed && ui.reset,
                        failed = false,
                    )
                } else {
                    ui = ModelPickerUi(task = ui.task, program = ui.program, selectionOnly = ui.selectionOnly, failed = true)
                }
                if (pending) refresh()
            }
        }
    }

    /** Only explicit choices in the personal picker affect the next session. */
    fun task(task: ModelTask, save: ((ModelTask) -> Unit)? = null) {
        if (ui.saving) return
        ui = ui.copy(task = task, settings = false, detail = null, comparison = null, confirm = null, reset = false)
        if (ui.personal) save?.invoke(task)
    }

    fun all() {
        ui = ui.copy(all = !ui.all, detail = null, confirm = null)
    }

    fun details(id: String) {
        ui = ui.copy(detail = id.takeUnless { ui.detail == it })
    }

    fun compare(id: String?) {
        ui = ui.copy(comparison = id)
    }

    fun explain(show: Boolean) {
        ui = ui.copy(explanation = show)
    }

    fun settings(show: Boolean) {
        if (ui.personal) ui = ui.copy(settings = show)
    }

    /** T4 can open an independent account review. No model preference changes. */
    fun googlePlans(shown: PickerListing, at: Long, open: () -> Unit) {
        if (!visible || host == null || generation != at || reading || pending || ui.saving) return
        if (!ui.personal || ui.listing !== shown || !ui.all || ui.failed || ui.confirm != null) return
        open()
    }

    fun cancel() {
        ui = ui.copy(confirm = null, reset = false)
    }

    /** Only the row on the visible personal picker may open a new, independently checked review. */
    fun openTask(row: PickerRow, settings: ModelsSettings, now: Long, onAttachedTask: (String) -> Unit) {
        if (!ui.personal || !visible || reading || pending || ui.saving || host == null) return
        if (ui.listing?.row(row.id) !== row || !row.taskAllowed(settings)) return
        val id = row.taskOffer(now) ?: return
        onAttachedTask(id)
    }

    fun pick(row: PickerRow) {
        if (!row.enabled || row !in ui.listing?.visible(ui.all).orEmpty() || ui.saving || reading || !visible) return
        if (row.acknowledge && ui.confirm != row.id) {
            ui = ui.copy(confirm = row.id)
            return
        }
        if (ui.selectionOnly) {
            val choose = onModelChosen ?: return
            if (scopeBinding != generation || host == null) return
            onModelChosen = null
            ui = ui.copy(confirm = null, lists = emptyMap())
            choose(row.id)
            return
        }
        val task = ui.task
        val program = ui.program
        save { controller, answer ->
            if (program == null) {
                controller.setPick(task, row.id, row.acknowledge, answer)
            } else {
                controller.setProgramPick(program, task, row.id, row.acknowledge, answer)
            }
        }
    }

    fun reset() {
        if (!ui.personal || !visible || ui.saving || reading || ui.lists.isEmpty()) return
        if (!ui.reset) {
            ui = ui.copy(reset = true)
            return
        }
        val reviewed = ui.lists.entries.associate { (task, view) -> task.id to view.best?.id.orEmpty() }
        save { controller, answer -> controller.resetPicks(reviewed, answer) }
    }

    private fun save(send: (ModelPickerController, (BotRead<Unit>) -> Unit) -> Unit) {
        val target = host ?: return
        val requested = generation
        ui = ui.copy(saving = true, failed = false, confirm = null, reset = false)
        send(target) { result ->
            post {
                if (generation != requested) return@post
                ui = ui.copy(saving = false, failed = result is BotRead.Failed)
                if (ui.program != null && result is BotRead.Ok) {
                    ui = ui.copy(lists = emptyMap())
                    onProgramSaved()
                } else if (result is BotRead.Ok || pending) {
                    refresh()
                }
            }
        }
    }
}
