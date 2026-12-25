package com.bringyour.network.ui.bot.programs

import com.bringyour.network.ui.bot.BotDeadlineAction
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.amplifiers.ProgramAttempts
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Only actions advertised by the version read on this device may be confirmed. */
internal enum class ProgramAction(val wire: String) {
    SHOW(""), DEADLINE("run"), TRUST("trust"), FAVORITE("favorite"), STOP("stop"), RUN("run"), EXPORT("export"),
    SHARE("share"), IMPORT("import"), SCHEDULE("schedule"), UNSCHEDULE("schedule"), REVOKE("share"),
    ATTEMPTS("single_attempt"),
}

internal class ProgramRequest(
    val action: ProgramAction,
    val programId: String?,
    val review: ProgramReview? = null,
    val options: JsonObject = JsonObject(emptyMap()),
    val file: String? = null,
    val shareId: String? = null,
    val favorite: Boolean? = null,
    val deadline: BotDeadlineAction? = null,
    val step: EditorStep? = null,
    val editor: ProgramEditor? = null,
    val due: Instant? = null,
    val attempts: ProgramAttempts? = null,
)

/** An explicit manual deadline is separate from the program's inputs and its stored schedule. */
internal fun Instant.validProgramDeadline(now: Long): Boolean =
    this > Instant.ofEpochMilli(now) && this <= Instant.parse("9999-12-31T23:59:59Z") &&
        atOffset(ZoneOffset.UTC).year in 1..9999

internal fun ProgramRequest.start(
    now: Long,
    run: (String, String) -> String,
    runBy: (String, String, String) -> String,
): String {
    require(action == ProgramAction.RUN)
    val id = requireNotNull(programId)
    val inputs = options.toString()
    if (due == null) return run(id, inputs)
    require(due.validProgramDeadline(now))
    return runBy(id, inputs, due.toString())
}

internal sealed interface ProgramAnswer {
    class Detail(val page: ProgramDetail) : ProgramAnswer
    class Reviewed(val review: ProgramReview) : ProgramAnswer
    class Pack(val archive: SkillArchive) : ProgramAnswer
    class Edited(val editor: ProgramEditor) : ProgramAnswer
    class Pending(val review: ProgramReview) : ProgramAnswer
    class Completed(val programId: String, val shareLink: String? = null) : ProgramAnswer
}

internal interface ProgramCommands {
    val refinement: ProgramRefineController?
    fun request(request: ProgramRequest, answer: (BotRead<ProgramAnswer>) -> Unit)
}

internal data class ProgramSelection(
    val id: String?,
    val action: ProgramAction,
    val page: ProgramDetail? = null,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val review: ProgramReview? = null,
    val pending: Boolean = false,
    val shareId: String? = null,
    val shared: String? = null,
    val editor: ProgramEditor? = null,
) {
    /** Whether this is an import's share, whose page shows what the sharer types; any other program has its own words. */
    val takesDescription get() = action == ProgramAction.SHARE && editor == null && page?.row?.kind == "import"

    override fun toString() = "ProgramSelection"
}

/** The most characters of a share's description, as sidecar's ProgramSettings.DescriptionMaxCharCount has it. */
internal data class ProgramShareSettings(val descriptionCharCount: Int = 2_000)

/**
 * Only one selected page or review per sign-in. A response, system file picker result or
 * confirmation belongs to the exact state rendered to the person, even across a host change.
 */
internal class ProgramActions(
    private val post: (() -> Unit) -> Unit,
    private val changed: () -> Unit,
    private val reload: () -> Unit,
    private val clock: () -> Long,
    private val receive: ((SkillArchive) -> Unit)? = null,
) {
    private var commands: ProgramCommands? = null
    private var active = false
    private var listening: ProgramSelection? = null
    private var changedAgain = false
    var selection: ProgramSelection? = null
        private set

    val refinement: ProgramRefineController?
        get() = commands?.refinement?.takeIf { active }

    fun bind(current: ProgramCommands?, showing: Boolean) {
        if (current !== commands) {
            selection = null
            listening = null
            changedAgain = false
        }
        commands = current
        active = showing
    }

    fun open(row: ProgramRow, action: ProgramAction = ProgramAction.SHOW) {
        if (!active || selection != null || action == ProgramAction.IMPORT || action == ProgramAction.ATTEMPTS || commands == null) return
        load(row.programId, action)
    }

    fun importFile() {
        if (!active || selection != null) return
        replace(ProgramSelection(null, ProgramAction.IMPORT))
    }

    fun select(shown: ProgramSelection, action: ProgramAction, shareId: String? = null) {
        val page = shown.page ?: return
        if (!active || shown !== selection || shown.busy || shown.action != ProgramAction.SHOW) return
        if (!allowed(page, action) || action == ProgramAction.REVOKE && page.shares.none { it.id == shareId }) return
        replace(ProgramSelection(shown.id, action, page, shareId = shareId))
    }

    fun back(shown: ProgramSelection) {
        if (shown !== selection || shown.busy && shown.action != ProgramAction.SHOW) return
        if (shown.editor?.target != null) {
            load(requireNotNull(shown.editor.target), ProgramAction.SHOW)
        } else if (shown.page != null && shown.action != ProgramAction.SHOW) {
            replace(ProgramSelection(shown.id, ProgramAction.SHOW, shown.page))
        } else {
            replace(null)
        }
    }

    // A live event can invalidate a card but never supplies data for an action.
    // Coalesce refreshes and leave a reviewed choice alone until the person acts.
    fun live(id: String? = null) {
        val shown = selection ?: return
        val current = commands ?: return
        val program = shown.id ?: return
        if (!active || shown.page == null || shown.busy || shown.action != ProgramAction.SHOW) return
        if (id != null && id != program) return
        if (listening === shown) {
            changedAgain = true
            return
        }
        listening = shown
        changedAgain = false
        current.request(ProgramRequest(ProgramAction.SHOW, program)) { answer ->
            post {
                if (listening !== shown) return@post
                listening = null
                if (commands !== current || selection !== shown || !active) return@post
                val page = ((answer as? BotRead.Ok)?.value as? ProgramAnswer.Detail)?.page
                if (page?.row?.programId == program) {
                    replace(shown.copy(page = page, failed = false))
                } else {
                    replace(shown.copy(page = null, failed = true))
                }
                if (changedAgain) live(program)
            }
        }
    }

    fun refresh(shown: ProgramSelection) {
        if (active && shown === selection && !shown.busy && shown.id != null) load(shown.id, ProgramAction.SHOW)
    }

    fun previewDraftSettings(shown: ProgramSelection, open: (TemplateUpgrade) -> Unit) {
        if (!active || shown !== selection || shown === listening || shown.busy || shown.failed) return
        if (shown.action != ProgramAction.SHOW) return
        val page = shown.page ?: return
        val offer = page.templateDrafts ?: return
        if (!page.owner || shown.id != page.row.programId || offer.programId != shown.id) return
        open(offer)
    }

    fun previewTemplate(shown: ProgramSelection, open: OpenTemplateUpdate) {
        if (!active || shown !== selection || shown === listening || shown.busy || shown.failed) return
        if (shown.action != ProgramAction.SHOW) return
        val page = shown.page ?: return
        val update = page.templateUpdate ?: return
        if (!page.owner || shown.id != page.row.programId) return
        open(page.row.programId, update.entryId, update.template, update.repository, update.version, update.proposal)
    }

    fun failed(shown: ProgramSelection) {
        if (shown === selection && !shown.busy) replace(shown.copy(failed = true, review = null, pending = false, editor = null))
    }

    private fun allowed(page: ProgramDetail, action: ProgramAction): Boolean =
        action == ProgramAction.SHOW || action.wire in page.actions && when (action) {
            ProgramAction.DEADLINE -> page.deadline != null
            ProgramAction.TRUST -> !page.row.trusted
            ProgramAction.SCHEDULE -> page.row.trusted
            ProgramAction.UNSCHEDULE -> page.schedule != null
            ProgramAction.STOP -> page.row.agentsRunning > 0
            ProgramAction.IMPORT, ProgramAction.ATTEMPTS -> false
            else -> true
        }

    /** Only the confirmation for this still-current page can submit the reviewed switch. */
    fun confirmAttempts(shown: ProgramSelection, reviewed: ProgramAttempts) {
        if (!active || shown !== selection || shown === listening || shown.busy || shown.failed) return
        if (shown.action != ProgramAction.SHOW || shown.id != reviewed.pick.programId) return
        val page = shown.page ?: return
        if (!page.owner || page.attempts !== reviewed || page.pick != reviewed.pick) return
        ask(shown, ProgramRequest(ProgramAction.ATTEMPTS, shown.id, attempts = reviewed))
    }

    fun deadline(shown: ProgramSelection, action: BotDeadlineAction) {
        if (shown !== selection || !active || shown.busy || shown.action != ProgramAction.SHOW) return
        val card = shown.page?.deadline ?: return
        if (card.pair != action.pair || card.revision != action.revision || !allowed(shown.page, ProgramAction.DEADLINE)) return
        ask(shown, ProgramRequest(ProgramAction.DEADLINE, shown.id, deadline = action))
    }

    fun editor(shown: ProgramSelection, step: EditorStep, changes: JsonObject = JsonObject(emptyMap())) {
        val page = shown.page ?: return
        if (shown !== selection || !active || shown.busy || shown.review != null || !allowed(page, shown.action)) return
        if (shown.action !in setOf(ProgramAction.EXPORT, ProgramAction.SHARE)) return
        val editor = shown.editor
        val options = runCatching {
            if (editor == null) {
                require(step == EditorStep.REVIEW && !changes.words("goal").isNullOrBlank())
                changes
            } else {
                editor.next(step, changes, clock())
            }
        }.getOrElse {
            failed(shown)
            return
        }
        ask(shown, ProgramRequest(shown.action, shown.id, options = options, step = step, editor = editor))
    }

    /** [description] is what the person says of an import they share whole, which has no description of its own. */
    fun archive(shown: ProgramSelection, history: Boolean, citations: Set<String>, description: String = "") {
        val current = shown.editor
        val said = description.trim()
        val options = runCatching {
            require(said.isEmpty() || !history && shown.takesDescription)
            val whole = mapOf("history" to JsonPrimitive(history))
            current?.archive(citations, clock())
                ?: JsonObject(if (said.isEmpty()) whole else whole + ("description" to JsonPrimitive(said)))
        }.getOrElse {
            failed(shown)
            return
        }
        submit(shown, options)
    }

    fun reviewBinary(shown: ProgramSelection, selected: Set<String>) {
        if (shown !== selection || !active || shown.busy || shown.pending) return
        val review = shown.review ?: return
        val id = shown.editor?.target ?: shown.id
        if (!review.matches(shown.action, id, clock())) {
            failed(shown)
            return
        }
        val options = review.withBinary(selected) ?: return
        ask(shown.copy(review = null), ProgramRequest(shown.action, id, options = options))
    }

    private fun reviewerPage(shown: ProgramSelection): Boolean {
        val page = shown.page ?: return false
        return active && shown === selection && !shown.pending && !shown.busy && !shown.failed &&
            shown.action in setOf(ProgramAction.SHOW, ProgramAction.SCHEDULE) &&
            page.owner && page.row.trusted && page.deliveryReviewer != null && page.row.programId == shown.id
    }

    fun deliveryCommands(shown: ProgramSelection): ProgramCommands? {
        if (!reviewerPage(shown) || shown.review?.matches(shown.action, shown.id, clock()) == false) return null
        return commands
    }

    // A completed edit invalidates the old sheet even if its timer expired while saving.
    fun deliveryChanged(shown: ProgramSelection) {
        if (!reviewerPage(shown)) return
        reload()
        load(requireNotNull(shown.id), ProgramAction.SHOW)
    }

    fun reviewTiming(shown: ProgramSelection, wait: Boolean) {
        val review = shown.review ?: return
        val id = shown.id ?: return
        if (!active || shown !== selection || shown.busy || shown.pending || shown.action != ProgramAction.SCHEDULE ||
            !review.matches(ProgramAction.SCHEDULE, id, clock()) || shown.page?.owner != true || !shown.page.row.trusted
        ) return
        val options = review.timing(wait) ?: return
        ask(shown.copy(review = null), ProgramRequest(ProgramAction.SCHEDULE, id, options = options))
    }

    fun canStartBy(due: Instant): Boolean = due.validProgramDeadline(clock())

    fun submit(
        shown: ProgramSelection,
        options: JsonObject = JsonObject(emptyMap()),
        file: String? = null,
        due: Instant? = null,
    ) {
        if (shown !== selection || shown.busy || !active || shown.action == ProgramAction.SHOW) return
        val action = shown.action
        val page = shown.page
        if (due != null && (action != ProgramAction.RUN || page?.manualDeadline != true || !canStartBy(due))) return
        if (action != ProgramAction.IMPORT && (page == null || !allowed(page, action))) return
        val review = shown.review
        val target = shown.editor?.target ?: shown.id
        if (review != null && !review.matches(action, target, clock())) {
            failed(shown)
            return
        }
        if ((action == ProgramAction.EXPORT && review != null || action == ProgramAction.IMPORT && review == null) &&
            file == null) return
        val request = ProgramRequest(
            action, target, review, options, file, shown.shareId,
            favorite = if (action == ProgramAction.FAVORITE) !requireNotNull(page).row.favorite else null,
            due = due,
        )
        ask(shown, request)
    }

    private fun load(id: String, action: ProgramAction, shared: String? = null) {
        ask(ProgramSelection(id, action, shared = shared), ProgramRequest(ProgramAction.SHOW, id))
    }

    private fun ask(shown: ProgramSelection, request: ProgramRequest) {
        val current = commands ?: return
        val waiting = shown.copy(busy = true, failed = false)
        replace(waiting)
        current.request(request) { answer ->
            post {
                if (commands !== current || selection !== waiting) return@post
                val result = (answer as? BotRead.Ok)?.value
                when (result) {
                    is ProgramAnswer.Detail -> {
                        val page = result.page
                        if (page.row.programId != shown.id) {
                            replace(shown.copy(failed = true))
                        } else if (allowed(page, shown.action)) {
                            replace(shown.copy(page = page))
                            if (request.action == ProgramAction.ATTEMPTS) reload()
                        } else {
                            replace(ProgramSelection(shown.id, ProgramAction.SHOW, page, failed = true))
                        }
                    }
                    is ProgramAnswer.Edited -> {
                        if (result.editor.accepted) reload()
                        replace(shown.copy(editor = result.editor, failed = false))
                    }
                    is ProgramAnswer.Pack -> {
                        if (receive == null || !active || request.action != ProgramAction.IMPORT || request.review != null) {
                            replace(shown.copy(failed = true))
                        } else {
                            replace(null)
                            receive(result.archive)
                        }
                    }
                    is ProgramAnswer.Reviewed -> replace(shown.copy(review = result.review, failed = false))
                    is ProgramAnswer.Pending -> replace(shown.copy(review = result.review, pending = true, failed = false))
                    is ProgramAnswer.Completed -> {
                        reload()
                        load(result.programId, ProgramAction.SHOW, result.shareLink)
                    }
                    null -> {
                        // The SDK may have consumed the review. No automatic retry or stale confirmation.
                        if (request.action == ProgramAction.DEADLINE) {
                            load(requireNotNull(request.programId), ProgramAction.SHOW)
                        } else if (request.action == ProgramAction.ATTEMPTS) {
                            replace(ProgramSelection(shown.id, ProgramAction.SHOW, failed = true))
                        } else {
                            replace(shown.copy(failed = true, review = null, pending = false, editor = null))
                        }
                        reload()
                    }
                }
            }
        }
    }

    private fun replace(next: ProgramSelection?) {
        selection = next
        changed()
    }
}
