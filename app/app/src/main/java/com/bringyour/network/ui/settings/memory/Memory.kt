package com.bringyour.network.ui.settings.memory

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotPageViewModel
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.bot.host
import com.bringyour.network.ui.bot.programs.FormField
import com.bringyour.network.ui.bot.programs.ReviewText
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitCount
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMemoryRow
import com.bringyour.sdk.SidecarMemorySnapshot
import com.bringyour.sdk.SidecarMemoryViewController
import kotlinx.serialization.Serializable

/** T30: what is remembered from checked runs (sdk, sidecar_memory_view_controller.go). */
@Immutable
internal data class MemoryUi(
    val read: PageRead,
    val enabled: Boolean = false,
    // Sdk.SidecarMemory* kinds, those with none left out
    val counts: List<Pair<String, Int>> = emptyList(),
    val kindId: String = "",
    val query: String = "",
    val noMatch: Boolean = false,
    // all of it as shown, for erasing all of it
    val revision: String = "",
    val canAct: Boolean = false,
    // no device of the person's has anything yet that could keep a memory
    val noVault: Boolean = false,
    val actId: String = "",
    val actKey: String = "",
    // the last act that was not done: its row, and why
    val failedKey: String = "",
    val failedId: String = "",
    val window: KitWindow<MemoryRow> = KitWindow(emptyList(), KitNewest.First),
) {
    /** The switch is left out until a record made a place for memories, and while it isn't known whether it is on. */
    val hasSwitch: Boolean get() = !noVault && (read.shown.body == KitBody.Content || read.shown.body == KitBody.Empty)
}

/** One remembered thing. A model, a tool or a message wrote its words, so they are untrusted. */
@Immutable
internal data class MemoryRow(
    override val key: String,
    val version: Long,
    val kindId: String,
    val text: String,
    val why: String,
    val how: String,
    val passedCheck: String,
    val ambiguous: Boolean,
    val timeMillis: Long,
    val canChange: Boolean,
) : KitRowValue

internal fun memoryController(controller: SidecarMemoryViewController) = object : KitController<SidecarMemorySnapshot, MemoryUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarMemorySnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarMemorySnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarMemorySnapshot, previous: MemoryUi?): MemoryUi {
        val rows = snapshot.list.rows(previous?.window?.rows, snapshot.rows::get, SidecarMemoryRow::toUi)
        return MemoryUi(
            read = snapshot.read.toPage(),
            enabled = snapshot.enabled,
            counts = listOf(
                Sdk.SidecarMemoryPreference to snapshot.preferenceCount.toInt(),
                Sdk.SidecarMemorySuccess to snapshot.successCount.toInt(),
                Sdk.SidecarMemoryRepair to snapshot.repairCount.toInt(),
            ).filter { it.second != 0 },
            kindId = snapshot.kind,
            query = snapshot.query,
            noMatch = snapshot.noMatch,
            revision = snapshot.revision,
            canAct = snapshot.canAct,
            noVault = snapshot.noVault,
            actId = snapshot.act,
            actKey = snapshot.actKey,
            failedKey = snapshot.failedKey,
            failedId = snapshot.failedReason,
            window = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
        )
    }
}

private fun SidecarMemoryRow.toUi() = MemoryRow(key, version, kind, text, why, how, passedCheck, ambiguous, timeMillis, canChange)

/** T30, opened from Settings and from T31. */
@Serializable
internal data object SettingsMemoryRoute

/** T30 on its own. */
@Composable
internal fun MemoryPage(onBack: () -> Unit, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller("memory", { sidecar, api -> sidecar.openMemoryViewController(api) }, ::memoryController, isLoading = { it.read.isLoading })
    val actions = remember(page) {
        object : MemoryActions {
            override fun refresh() { page.controller?.refresh() }
            override fun older() { page.controller?.loadOlder() }
            override fun newer() { page.controller?.loadNewer() }
            override fun atNewest(atNewest: Boolean) { page.controller?.setAtNewest(atNewest) }
            override fun search(kindId: String, text: String) { page.controller?.search(kindId, text) }
            override fun enabled(on: Boolean) { page.controller?.setEnabled(on) }
            override fun change(key: String, version: Long, text: String) { page.controller?.changePreference(key, version, text) }
            override fun erase(key: String, version: Long) { page.controller?.erase(key, version) }
            override fun eraseAll(revision: String) { page.controller?.eraseAll(revision) }
        }
    }
    MemoryFrame(page.shown(), pages.host(), actions, onBack)
}

/** What the page asks its controller for. */
internal interface MemoryActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun atNewest(atNewest: Boolean) = Unit
    fun search(kindId: String, text: String) = Unit
    fun enabled(on: Boolean) = Unit
    fun change(key: String, version: Long, text: String) = Unit
    fun erase(key: String, version: Long) = Unit
    fun eraseAll(revision: String) = Unit
}

/** T30 in its frame, drawn from state alone: the switch, then one line for each thing, its details a tap away. */
@Composable
internal fun MemoryFrame(ui: MemoryUi?, host: SidecarHostState, actions: MemoryActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(if (read.errorId == Sdk.SidecarMemoryWaitingForDevice) R.string.plans_waiting_for_copy else R.string.load_failed)
    val words = pageWords(read = read, host = host, empty = stringResource(R.string.amp_nothing_remembered), failed = failed)
    val none = stringResource(R.string.amp_none_found, ui?.query.orEmpty().trim())
    val problem = ui?.failedId?.let { memoryProblem(it) }
    val counts = ui?.counts.orEmpty().map { (kind, count) -> KitCount(kind, kindWord(kind), count) }
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.query.orEmpty())) }
    var open by rememberSaveable { mutableStateOf("") }
    var erasing by rememberSaveable { mutableStateOf("") }
    val held = ui?.counts.orEmpty().sumOf { it.second }
    // one that is set stays to be cleared, however few are left
    val canSearch = ui != null && (12 < held || 0 < held && (ui.query.isNotEmpty() || ui.kindId.isNotEmpty()))
    KitSearchAgain(ui?.query.takeIf { canSearch }, { typed.text }) { actions.search(ui?.kindId.orEmpty(), it) }
    KitScreen(
        title = stringResource(R.string.amp_memory),
        onBack = onBack,
        overflow = if (held == 0 || ui?.canAct != true) emptyList() else {
            // what is shown now is what is erased: the sdk refuses anything remembered since
            listOf(KitAction(stringResource(R.string.amp_erase_all), danger = true) { erasing = ui.revision })
        },
    ) {
        KitWindowList(
            window = ui?.window ?: KitWindow(emptyList(), KitNewest.First),
            failed = failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            onFollowing = actions::atNewest,
            head = {
                if (ui?.hasSwitch == true) {
                    group("enabled") {
                        KitRow(
                            title = stringResource(R.string.amp_memory),
                            supporting = stringResource(R.string.amp_memory_line),
                            end = KitEnd.Switch(ui.enabled, actions::enabled, busy = ui.actId.isNotEmpty()),
                            enabled = ui.canAct,
                        )
                    }
                }
                problem?.let { note(it, key = "problem") }
                if (ui != null && canSearch) {
                    if (1 < counts.size || ui.kindId.isNotEmpty()) {
                        counts(counts, if (ui.kindId.isEmpty()) emptySet() else setOf(ui.kindId)) { kind ->
                            actions.search(if (kind == ui.kindId) "" else kind, typed.text)
                        }
                    }
                    block("search") {
                        KitSearch(
                            value = typed,
                            onChange = {
                                val changed = it.text != typed.text
                                typed = it
                                if (changed) actions.search(ui.kindId, it.text)
                            },
                            label = stringResource(R.string.amp_search),
                        )
                    }
                }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 5) { if (ui?.noMatch == true) note(none, key = "none") }
            },
        ) { row ->
            KitRow(
                title = untrusted(row.text),
                supporting = kitFacts(kindWord(row.kindId), if (row.timeMillis == 0L) null else pageTime(row.timeMillis)),
                supportingLines = 1,
                end = KitEnd.Go(),
                onClick = { open = row.key },
            )
        }
    }
    val row = ui?.window?.rows?.firstOrNull { it.key == open }
    if (row != null) MemorySheet(row, ui, actions) { open = "" }
    if (erasing.isNotEmpty()) {
        KitConfirm(
            title = stringResource(R.string.amp_erase_all_title),
            body = stringResource(R.string.amp_erase_all_body),
            confirm = KitAction(stringResource(R.string.amp_erase_all), danger = true) {
                actions.eraseAll(erasing)
                erasing = ""
            },
            onDismiss = { erasing = "" },
        )
    }
}

/**
 * All of one thing: a preference can be changed, checked evidence only erased.
 * The sheet stays until a change is kept, so that a refused one loses nothing.
 */
@Composable
private fun MemorySheet(row: MemoryRow, ui: MemoryUi, actions: MemoryActions, onDone: () -> Unit) {
    var typed by rememberSaveable(row.key) { mutableStateOf(row.text) }
    // the text that the person began from, or last saw beside their own
    var from by rememberSaveable(row.key) { mutableStateOf(row.text) }
    // what they asked to save, null before that
    var asked by rememberSaveable(row.key) { mutableStateOf<String?>(null) }
    val saving = asked != null && ui.actKey == row.key
    val failedId = if (asked != null && !saving && ui.failedKey == row.key) ui.failedId else ""
    // their own words stay, and they see what they would write over
    val elsewhere = !saving && row.text != from && typed != from && keptText(typed) != row.text
    val problemId = if (failedId.isEmpty() && elsewhere) Sdk.SidecarMemoryChanged else failedId
    val canAct = ui.canAct && !saving
    LaunchedEffect(row, asked, saving) {
        // the act's end alone says nothing: why it failed comes after it
        if (!saving && row.text == asked?.let(::keptText)) {
            onDone()
        } else if (row.text != from && typed == from) {
            typed = row.text
            from = row.text
        }
    }
    KitSheet(
        title = kindWord(row.kindId),
        onDismiss = onDone,
        foot = {
            if (row.canChange && typed != row.text && keptText(typed) != row.text) {
                KitButton(
                    KitAction(stringResource(R.string.save), enabled = canAct && keptText(typed).isNotEmpty()) {
                        asked = typed
                        from = row.text
                        actions.change(row.key, row.version, typed)
                    },
                    KitWeight.Primary,
                    fill = true,
                    busy = saving,
                )
            } else {
                KitButton(
                    KitAction(stringResource(R.string.amp_erase), danger = true, enabled = canAct) {
                        actions.erase(row.key, row.version)
                        onDone()
                    },
                    KitWeight.Secondary,
                    fill = true,
                )
            }
        },
    ) {
        KitNote(stringResource(R.string.bot_run_untrusted_text))
        if (row.canChange) FormField(stringResource(R.string.amp_preference), typed, { typed = it }, maxLines = 8) else ReviewText(untrusted(row.text))
        memoryProblem(problemId)?.let { KitNote(it) }
        if (problemId == Sdk.SidecarMemoryChanged) ReviewText(untrusted(row.text))
        listOf(row.why, row.how, row.passedCheck).filter { it.isNotEmpty() }.forEach { ReviewText(untrusted(it)) }
        if (row.ambiguous) KitNote(stringResource(R.string.amp_ambiguous))
    }
}

/** [text] as the sdk keeps it: without the marks and controls that don't show, and without the blanks around it. */
internal fun keptText(text: String): String = text.filterNot { it != '\n' && it != '\t' && (it.isISOControl() || it in DIRECTION_MARKS) }.trim()

private const val DIRECTION_MARKS = "\u061c\u200e\u200f\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069"

@Composable
private fun kindWord(kindId: String): String = when (kindId) {
    Sdk.SidecarMemoryPreference -> stringResource(R.string.amp_preference)
    Sdk.SidecarMemorySuccess -> stringResource(R.string.amp_worked)
    Sdk.SidecarMemoryRepair -> stringResource(R.string.amp_repair)
    else -> stringResource(R.string.plan_other)
}

@Composable
private fun memoryProblem(problemId: String): String? = when (problemId) {
    "" -> null
    Sdk.SidecarMemoryChanged -> stringResource(R.string.amp_memory_changed)
    Sdk.SidecarMemoryNotAllowed -> stringResource(R.string.models_not_allowed)
    Sdk.SidecarMemoryOffline -> stringResource(R.string.load_failed)
    Sdk.SidecarMemoryTextInvalid -> stringResource(R.string.amp_text_invalid)
    else -> stringResource(R.string.connected_apps_unconfirmed)
}
