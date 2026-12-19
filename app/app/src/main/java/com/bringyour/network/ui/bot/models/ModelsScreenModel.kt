package com.bringyour.network.ui.bot.models

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.bot.BotRead

/** T4's limits, a settings object rather than constants (QD-702). */
internal data class ModelsScreenSettings(
    // the most globs the models key's allow holds: the core's ModelsKeySettings.AllowMaxCount, past which SetSettings
    // is refused and the old allow stays; the core's default, mirrored here until the sdk answers it (AN-101)
    val allowMaxCount: Int,
) {
    companion object {
        fun default() = ModelsScreenSettings(allowMaxCount = 64)
    }
}

/** An allow list being edited that holds more names than the models key takes. */
internal data class ModelsAllowOver(val count: Int, val maxCount: Int)

/** One part of T4, read on its own. */
internal sealed interface ModelsPart<out T> {
    data object Loading : ModelsPart<Nothing>

    data object Failed : ModelsPart<Nothing>

    data class Ready<T>(val value: T) : ModelsPart<T>
}

/** What the person did that did not take. */
internal enum class ModelsAct { DEFAULT, TEE_ONLY, ALLOW, PULL, REMOVE, PLACEMENT, CACHE_LONGER }

/** T4 as the person sees it. */
internal data class ModelsUi(
    // the sidecar does not run: the host's state, whose words show
    val host: SidecarHostState? = null,
    val catalog: ModelsPart<ModelsCatalog> = ModelsPart.Loading,
    val settings: ModelsPart<ModelsSettings> = ModelsPart.Loading,
    val mode: ModelsMode = ModelsMode.ALL,
    // each local model's pull, by the name pulled
    val pulls: Map<String, ModelPull> = mapOf(),
    // the allow list as the person edits it, by the entries' names; null while not editing
    val allowEdit: Set<String>? = null,
    // the list being edited holds more names than the key takes: Save sends nothing
    val allowOver: ModelsAllowOver? = null,
    // a model whose removal waits for the person's yes
    val confirmRemove: String? = null,
    // a change to the models key is on its way
    val changing: Boolean = false,
    val removing: Set<String> = setOf(),
    val failed: ModelsAct? = null,
)

/**
 * T4's state machine (DESIGN-UI T4), main-thread confined: the catalog by
 * mode, the person's default, its effort, the TEE-only switch and the allow
 * list, and this device's local models pulled with their progress and
 * removed. [post] brings each answer to the main thread; an answer for an
 * earlier target is dropped. Models() tells each change made here, and the
 * screen reads the catalog, the key and the pulls again; a key changed
 * elsewhere shows at the next read.
 */
internal class ModelsScreenModel(
    private val post: (() -> Unit) -> Unit,
    private val settings: ModelsScreenSettings,
) {
    val picker = ModelPickerModel(post)
    var ui by mutableStateOf(ModelsUi())
        private set

    private var controller: ModelsController? = null
    private var visible = false
    private var generation = 0L
    private val reading = mutableSetOf<Read>()
    private val readAgain = mutableSetOf<Read>()
    // the pulls this screen started, whose every status it hears itself
    private val following = mutableSetOf<String>()

    private enum class Read { CATALOG, SETTINGS, PULLS }

    /**
     * The listener Models() tells, at each pull's news as at each change: the
     * pulls and the key are read again, and the catalog once a pull ended.
     */
    val listener = object : ModelsListener {
        override fun onModelsChanged() = post {
            if (visible) {
                read(Read.PULLS)
                read(Read.SETTINGS)
                picker.refresh()
            }
        }
    }

    fun setTarget(host: SidecarHostState, next: ModelsController?) {
        picker.bind(if (sidecarSurfaceRuns(host)) next as? ModelPickerController else null)
        val changed = next !== controller
        if (changed) {
            generation += 1
            reading.clear()
            readAgain.clear()
            following.clear()
            controller = next
            ui = ModelsUi(mode = ui.mode)
        }
        if (!sidecarSurfaceRuns(host) || next == null) {
            ui = if (sidecarSurfaceForgets(host) || !sidecarSurfaceShows(host)) {
                ModelsUi(host = host, mode = ui.mode)
            } else {
                ui.copy(host = host)
            }
            return
        }
        val wasHost = ui.host != null
        ui = ui.copy(host = null)
        if (visible && (changed || wasHost)) readAll()
    }

    fun setVisible(next: Boolean) {
        if (visible == next) return
        visible = next
        picker.show(next)
        if (next) readAll()
    }

    fun retry() {
        if (ui.catalog is ModelsPart.Failed) read(Read.CATALOG)
        if (ui.settings is ModelsPart.Failed) read(Read.SETTINGS)
    }

    fun setMode(mode: ModelsMode) {
        ui = ui.copy(mode = mode)
    }

    fun dismissFailure() {
        ui = ui.copy(failed = null)
    }

    /** Makes entry the default at its default effort: one this device may use, allowed, and here where it is local. */
    fun choose(name: String) {
        val entry = entryOf(name) ?: return
        if (!choosable(entry)) return
        change(ModelsChange.Default(entry.name), ModelsAct.DEFAULT)
    }

    /** The default model's effort: the default becomes its name at effort. */
    fun setEffort(effort: String) {
        val settings = readySettings() ?: return
        val entry = entryOf(settings.defaultModel) ?: return
        val name = modelsEffortName(entry, effort) ?: return
        if (name != settings.defaultModel) change(ModelsChange.Default(name), ModelsAct.DEFAULT)
    }

    fun setTeeOnly(on: Boolean) {
        val settings = readySettings() ?: return
        if (settings.teeOnly != on) change(ModelsChange.TeeOnly(on), ModelsAct.TEE_ONLY)
    }

    fun setResidency(rule: ModelResidency) {
        val settings = readySettings() ?: return
        if (settings.placement && !settings.unreadable && settings.residency != rule) {
            change(ModelsChange.Residency(rule), ModelsAct.PLACEMENT)
        }
    }

    fun setSeller(name: String, on: Boolean) {
        val settings = readySettings() ?: return
        if (!settings.placement || settings.unreadable || (name in settings.anySeller) == on) return
        if (on) {
            val entry = entryOf(name) ?: return
            if (!entry.signed || entry.kind != ModelKind.TEE || !entry.sellerEligible || name !in entry.names || !choosable(entry)) return
        }
        change(ModelsChange.Seller(name, on), ModelsAct.PLACEMENT)
    }

    fun setCacheLonger(mode: String) {
        val settings = readySettings() ?: return
        if (settings.canChooseCache && mode in setOf("auto", "off") && mode != settings.cacheLonger) {
            change(ModelsChange.CacheLonger(mode), ModelsAct.CACHE_LONGER)
        }
    }

    /** Opens the allow list for editing, each model it allows now chosen. */
    fun editAllow() {
        val catalog = readyCatalog() ?: return
        val key = readySettings() ?: return
        if (ui.changing) return
        ui = withAllowEdit(catalog.entries.filter { modelsAllowed(it, key.allow) }.map { it.name }.toSet())
    }

    fun toggleAllow(name: String) {
        val editing = ui.allowEdit ?: return
        if (ui.changing || entryOf(name) == null) return
        ui = withAllowEdit(if (name in editing) editing - name else editing + name)
    }

    fun cancelAllow() {
        if (!ui.changing) ui = withAllowEdit(null)
    }

    /**
     * Saves the models chosen: each one's every name, so each effort of it
     * runs. A list past the key's bound is not sent, since the core would
     * refuse it whole and keep the old one: the person chooses fewer, or
     * allows every model.
     */
    fun saveAllow() {
        val editing = ui.allowEdit ?: return
        val catalog = readyCatalog() ?: return
        val globs = modelsAllowOf(catalog.entries, editing)
        if (settings.allowMaxCount < globs.size) return
        change(ModelsChange.Allow(globs), ModelsAct.ALLOW)
    }

    /** Allows every model, those the catalog lists later included. */
    fun allowEvery() {
        if (ui.allowEdit == null && modelsAllowEvery(readySettings()?.allow)) return
        change(ModelsChange.Allow(listOf(ALLOW_EVERY)), ModelsAct.ALLOW)
    }

    /** Pulls a local model this device lacks, or finishes one in part. */
    fun pull(name: String) {
        val opened = controller ?: return
        val entry = entryOf(name) ?: return
        val local = entry.local ?: return
        if (local.state == ModelFileState.WHOLE || ui.pulls[name]?.state == ModelPullState.RUNNING) return
        val asked = generation
        following += name
        ui = ui.copy(
            pulls = ui.pulls + (name to ModelPull(name, ModelPullState.RUNNING, 0, local.byteCount, "", "")),
            failed = null,
        )
        opened.pull(
            name,
            onStatus = { status ->
                post {
                    if (asked == generation && status.name == name) {
                        ui = ui.copy(pulls = ui.pulls + (name to status))
                        if (status.state != ModelPullState.RUNNING) {
                            following -= name
                            read(Read.CATALOG)
                        }
                    }
                }
            },
        ) { answer ->
            post {
                if (asked == generation && answer is BotRead.Failed) {
                    following -= name
                    ui = ui.copy(pulls = ui.pulls - name, failed = ModelsAct.PULL)
                }
            }
        }
    }

    /** Asks the person before a local model's files go. */
    fun askRemove(name: String) {
        val entry = entryOf(name) ?: return
        val local = entry.local ?: return
        if (local.state == ModelFileState.ABSENT || ui.pulls[name]?.state == ModelPullState.RUNNING) return
        ui = ui.copy(confirmRemove = name)
    }

    fun cancelRemove() {
        ui = ui.copy(confirmRemove = null)
    }

    fun confirmRemove() {
        val opened = controller ?: return
        val name = ui.confirmRemove ?: return
        if (name in ui.removing) return
        val asked = generation
        ui = ui.copy(confirmRemove = null, removing = ui.removing + name, failed = null)
        opened.remove(name) { answer ->
            post {
                if (asked != generation) return@post
                ui = ui.copy(
                    removing = ui.removing - name,
                    pulls = if (answer is BotRead.Ok) ui.pulls - name else ui.pulls,
                    failed = if (answer is BotRead.Failed) ModelsAct.REMOVE else ui.failed,
                )
                read(Read.CATALOG)
            }
        }
    }

    fun close() {
        picker.bind(null)
        generation += 1
        controller = null
        reading.clear()
        readAgain.clear()
        following.clear()
    }

    /** Whether the person may make entry the default now. */
    fun choosable(entry: ModelEntry): Boolean {
        val settings = readySettings() ?: return false
        return entry.unavailable.isEmpty() && !settings.unreadable && modelsAllowed(entry, settings.allow) &&
            (!settings.teeOnly || modelsTeeOnlyAllows(entry)) &&
            (entry.kind != ModelKind.LOCAL || entry.local?.state == ModelFileState.WHOLE)
    }

    private fun change(change: ModelsChange, act: ModelsAct) {
        val opened = controller ?: return
        if (ui.changing) return
        val asked = generation
        ui = ui.copy(changing = true, failed = null)
        opened.setSettings(change) { answer ->
            post {
                if (asked != generation) return@post
                if (act == ModelsAct.ALLOW && answer is BotRead.Ok) ui = withAllowEdit(null)
                ui = ui.copy(changing = false, failed = if (answer is BotRead.Failed) act else null)
                read(Read.SETTINGS)
            }
        }
    }

    /** The ui with the allow list being edited set, and whether it holds more names than the key takes. */
    private fun withAllowEdit(editing: Set<String>?): ModelsUi {
        val catalog = readyCatalog()
        val count = if (editing != null && catalog != null) modelsAllowOf(catalog.entries, editing).size else 0
        return ui.copy(
            allowEdit = editing,
            allowOver = if (settings.allowMaxCount < count) ModelsAllowOver(count, settings.allowMaxCount) else null,
        )
    }

    private fun entryOf(name: String): ModelEntry? = readyCatalog()?.let { modelsEntryOf(it.entries, name) }

    private fun readyCatalog(): ModelsCatalog? = (ui.catalog as? ModelsPart.Ready)?.value

    private fun readySettings(): ModelsSettings? = (ui.settings as? ModelsPart.Ready)?.value

    private fun readAll() = Read.entries.forEach(::read)

    private fun read(kind: Read) {
        val opened = controller ?: return
        if (ui.host != null) return
        if (!reading.add(kind)) {
            // a change during the read: read once more after it
            readAgain.add(kind)
            return
        }
        val asked = generation
        ui = when (kind) {
            Read.CATALOG -> ui.copy(catalog = ui.catalog.reloading())
            Read.SETTINGS -> ui.copy(settings = ui.settings.reloading())
            Read.PULLS -> ui
        }
        fun <T> deliver(answer: BotRead<T>, apply: (BotRead<T>) -> Unit) {
            post {
                if (asked != generation) return@post
                reading.remove(kind)
                apply(answer)
                if (readAgain.remove(kind)) read(kind)
            }
        }
        when (kind) {
            Read.CATALOG -> opened.catalog { answer ->
                deliver(answer) {
                    ui = ui.copy(catalog = it.part())
                    // the names a model allows by may have changed under the list being edited
                    if (ui.allowEdit != null) ui = withAllowEdit(ui.allowEdit)
                }
            }
            Read.SETTINGS -> opened.settings { answer ->
                deliver(answer) {
                    val settings = it.part()
                    ui = ui.copy(settings = settings)
                }
            }
            Read.PULLS -> opened.pulls { answer ->
                deliver(answer) {
                    if (it is BotRead.Ok) {
                        // a pull this screen follows keeps its newest status; one it does not, Pulls' own
                        val listed = it.value.associateBy(ModelPull::name)
                        val ended = ui.pulls.any { (name, pull) ->
                            pull.state == ModelPullState.RUNNING && name !in following && listed[name]?.state != ModelPullState.RUNNING
                        }
                        ui = ui.copy(
                            pulls = listed + ui.pulls.filter { (name, pull) -> pull.state == ModelPullState.RUNNING && name in following },
                        )
                        // a pull another screen started ended: the catalog says whether its file is whole
                        if (ended) read(Read.CATALOG)
                    }
                }
            }
        }
    }

    private companion object {
        // the glob that matches every canonical name: allow's every model, those listed later included
        const val ALLOW_EVERY = "*"
    }
}

private fun <T> ModelsPart<T>.reloading(): ModelsPart<T> = if (this is ModelsPart.Failed) ModelsPart.Loading else this

private fun <T> BotRead<T>.part(): ModelsPart<T> = when (this) {
    is BotRead.Ok -> ModelsPart.Ready(value)
    is BotRead.Failed -> ModelsPart.Failed
}
