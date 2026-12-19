package com.bringyour.network.ui.bot

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Bound to one Sidecar. The controller rechecks this session before each SDK request. */
internal interface BotThreadSource {
    /** A synchronous check of the existing sign-in observation. The worker verifies every read. */
    fun observed(): Boolean
    fun watch(change: (String) -> Unit)
    fun read(complete: (String?) -> Unit)
    fun preview(choice: String, complete: (String?) -> Unit)
    fun apply(verb: String, choice: String, digest: String, complete: (Boolean) -> Unit)
    fun acknowledge(notice: String)
    fun close()
}

internal data class BotThreadState(
    val review: BotThreadReview? = null,
    val showing: Boolean = false,
    val selected: BotThreadRow? = null,
    val choice: BotThreadChoice? = null,
    val preview: BotThreadPreview? = null,
    val busy: Boolean = false,
    val failed: Boolean = false,
)

/** Main-thread model. An old callback cannot transfer a preview across sign-out, a replacement
 * Sidecar, a changed review, navigation away from the sheet or a new choice. */
internal class BotThreadModel {
    var ui by mutableStateOf(BotThreadState())
        private set

    private var source: BotThreadSource? = null
    private var request = 0L

    fun bind(next: BotThreadSource?) {
        request++
        val old = source
        source = next
        ui = BotThreadState()
        old?.close()
        next?.watch { text ->
            if (source === next) {
                val review = runCatching { BotThreadJson.review(text) }.getOrNull()
                val oldCursor = ui.review?.cursor?.substringBefore('.')
                if (review == null || oldCursor != review.cursor.substringBefore('.')) {
                    request++
                    ui = BotThreadState(review = review, showing = ui.showing, failed = review == null)
                } else {
                    ui = ui.copy(review = review)
                }
            }
        }
    }

    fun open() = refresh(null, null)

    /** Keep navigation on the exact member viewed by T14. A stale callback cannot leave
     * Programs or transfer a selection to a new device. The open re-reads the full review. */
    fun problemRoute(leave: () -> Unit): ((String, String) -> Unit)? {
        if (ui.review == null) return null
        val controller = source?.takeIf { it.observed() } ?: return null
        return { program, thread ->
            if (source === controller && controller.observed() && ui.review?.problem(program, thread) != null) {
                openProblem(program, thread)
                leave()
            }
        }
    }

    /** Only the still counted problem of that exact program may be selected from T14. */
    fun openProblem(programId: String, threadId: String) = refresh(programId, threadId)

    /** Capture this owner while T29 is displayed. The initiating run must still be selected. */
    fun workRoute(current: (BotWorkPair) -> Boolean): ((BotWorkPair, String) -> Unit)? {
        if (ui.review == null) return null
        val controller = source?.takeIf { it.observed() } ?: return null
        return { pair, thread ->
            if (source === controller && controller.observed() && current(pair)) {
                openWork(pair, thread)
            }
        }
    }

    /** T29 names the signed-in run and agent plus one work id. The fresh T35
     * lookup grants no action and does not acknowledge unrelated notices. */
    fun openWork(pair: BotWorkPair, threadId: String) = refresh(null, threadId, pair)

    private fun refresh(program: String?, thread: String?, pair: BotWorkPair? = null) {
        val controller = source
        val generation = ++request
        ui = BotThreadState(review = ui.review, showing = true, busy = controller != null, failed = controller == null)
        controller?.read { raw ->
            if (source !== controller || generation != request) return@read
            val review = raw?.let { runCatching { BotThreadJson.review(it) }.getOrNull() }
            if (thread != null && !controller.observed()) {
                ui = BotThreadState(showing = true, failed = true)
                return@read
            }
            val selected = when {
                pair != null && thread != null -> review?.work(pair, thread)
                program != null && thread != null -> review?.problem(program, thread)
                else -> null
            }
            ui = BotThreadState(
                review = review,
                showing = true,
                selected = selected,
                failed = review == null || thread != null && selected == null,
            )
            if (thread == null) review?.digest?.let { controller.acknowledge(it.id) }
        }
    }

    fun select(row: BotThreadRow) {
        if (!ui.showing || ui.busy || ui.review?.rows?.none { it === row } != false) return
        request++
        ui = BotThreadState(review = ui.review, showing = true, selected = row)
    }

    /** Read the owner again before handing a private decision to its native screen. No thread
     * text, answer or path is forwarded. An editor must still resolve the exact current draft card. */
    fun openOwned(row: BotThreadRow, privacy: (() -> Unit)?, editor: ((String) -> Unit)?) {
        val controller = source ?: return
        if (!ui.showing || ui.busy || ui.selected !== row || !row.open || row.unverified) return
        if (row.what == "redacted" && privacy == null || row.what == "editor draft" && editor == null) return
        if (row.what !in setOf("redacted", "editor draft")) return
        val generation = ++request
        ui = ui.copy(busy = true)
        controller.read { raw ->
            if (source !== controller || generation != request) return@read
            val review = raw?.let { runCatching { BotThreadJson.review(it) }.getOrNull() }
            val matched = review?.rows?.singleOrNull {
                it.id == row.id && it.revision == row.revision && it.what == row.what && !it.unverified
            }
            val valid = matched != null && when (matched.what) {
                "redacted" -> matched.open && matched.kind == "question"
                "editor draft" -> matched.kind == "work" && matched.open && matched.paths == row.paths &&
                    matched.device == row.device && Regex("[0-9a-f]{32}").matches(matched.device) &&
                    !matched.paths.singleOrNull().isNullOrBlank()
                else -> false
            }
            ui = BotThreadState(review = review, showing = true, failed = !valid)
            if (valid) {
                if (row.what == "redacted") privacy?.invoke() else editor?.invoke(row.id)
            }
        }
    }

    fun back() {
        request++
        ui = when {
            ui.preview != null -> BotThreadState(review = ui.review, showing = true, selected = ui.selected)
            ui.selected != null -> BotThreadState(review = ui.review, showing = true)
            else -> BotThreadState(review = ui.review)
        }
    }

    private fun current(choice: BotThreadChoice): Boolean {
        val review = ui.review ?: return false
        if (!ui.showing || ui.busy) return false
        if (choice.id != null) {
            val selected = ui.selected ?: return false
            val row = review.rows.singleOrNull { it.id == choice.id } ?: return false
            if (row.id != selected.id || row.revision != selected.revision || !row.actionable ||
                row.sourceRunId != selected.sourceRunId || row.sourceAgentId != selected.sourceAgentId
            ) return false
            return when (choice.verb) {
                "restore" -> row.state == "dropped" && row.restoreUntilMillis > 0L
                "finish" -> row.open
                "drop" -> row.open && row.question == null
                else -> false
            }
        }
        if (choice.backlog != null) {
            return choice.verb == "drop" && !choice.all && choice.backlog.isNotEmpty() &&
                review.groups.orEmpty().any { it.kind == "backlog" && it.backlog == choice.backlog }
        }
        return choice.verb == "finish" && choice.all && review.rows.any {
            it.open && it.kind == "work" && (choice.repository == null || it.repository == choice.repository)
        }
    }

    fun preview(choice: BotThreadChoice) {
        val controller = source ?: return
        if (!current(choice)) return
        val generation = ++request
        ui = ui.copy(choice = choice, busy = true, preview = null, failed = false)
        controller.preview(choice.wire()) { raw ->
            if (source !== controller || generation != request) return@preview
            val sheet = raw?.let { runCatching { BotThreadJson.preview(it) }.getOrNull() }
            ui = ui.copy(busy = false, preview = sheet, failed = sheet == null)
        }
    }

    fun confirm(displayed: BotThreadPreview) {
        val controller = source ?: return
        val choice = ui.choice ?: return
        if (ui.preview !== displayed || !displayed.canConfirm || !current(choice)) return
        val generation = ++request
        ui = ui.copy(busy = true, preview = null, choice = null)
        controller.apply(choice.verb, choice.wire(), displayed.digest) { accepted ->
            if (source === controller && generation == request) {
                if (accepted) open() else ui = BotThreadState(showing = true, failed = true)
            }
        }
    }
}
