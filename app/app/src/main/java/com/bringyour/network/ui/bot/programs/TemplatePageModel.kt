package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

/** A single page under the same member and observation as the Programs list. */
internal interface TemplateController {
    fun openTemplateSession(): TemplateSession
    fun onTemplateWorker(block: () -> Unit)
}

/** Only the current member's Programs controller may open this proposal. */
internal interface TemplateReviewerHost {
    @Composable
    fun Reviewer(
        draftKey: String,
        currentKey: String?,
        available: List<String>,
        confirmed: (model: String, quote: String) -> Unit,
    )
}

/** The person must see the exact submitted diff. The review state never survives a host change. */
internal sealed interface TemplatePage {
    data object Busy : TemplatePage
    data object Failed : TemplatePage
    class Gallery(val cards: List<TemplateCard>) : TemplatePage
    class Choice(
        val card: TemplateCard,
        val selection: TemplateSelection,
        val upgrade: TemplateUpgrade?,
    ) : TemplatePage
    class DraftSettings(val choice: Choice, val upgrade: TemplateUpgrade) : TemplatePage
    class Review(val choice: Choice, val plan: TemplatePreview) : TemplatePage {
        // A second reading of the same digest must still dismiss an old review.
        val draftKey: String = UUID.randomUUID().toString()
    }
    class Checks(val result: TemplateResults) : TemplatePage
    class Report(val result: TemplateReport) : TemplatePage
    class Result(val receipt: TemplateReceipt) : TemplatePage
}

/**
 * Runs on the main thread. One call is in flight at a time. Each call pins the session it
 * was made for, including the member's enrollment, and every back action drops that session.
 */
internal class TemplatePageModel(private val post: (() -> Unit) -> Unit) {
    var page by mutableStateOf<TemplatePage?>(null)
        private set

    private var controller: TemplateController? = null
    val reviewer: TemplateReviewerHost? get() = controller as? TemplateReviewerHost
    private var current: TemplateSession? = null

    fun bind(next: TemplateController?) {
        if (next !== controller) {
            close()
            controller = next
        }
    }

    private fun request(action: (TemplateSession) -> TemplatePage) {
        val session = current ?: return
        val owner = controller ?: return
        page = TemplatePage.Busy
        owner.onTemplateWorker {
            val result = try {
                action(session)
            } catch (_: Exception) {
                TemplatePage.Failed
            }
            post {
                if (session === current && owner === controller) page = result
            }
        }
    }

    fun open(upgrade: TemplateUpgrade? = null) {
        if (page != null) return
        val owner = controller ?: return
        current = owner.openTemplateSession()
        request { session ->
            val cards = session.list()
            if (upgrade == null) {
                TemplatePage.Gallery(cards)
            } else {
                val card = cards.single { it.id == upgrade.template && it.version == upgrade.version }
                val selection = if (upgrade.draftChange) {
                    TemplateSelection(
                        card.id, "", draftChange = true, programId = upgrade.programId, entryId = upgrade.entryId,
                    )
                } else {
                    TemplateSelection(card.id, upgrade.repository, update = true, entryId = upgrade.entryId)
                }
                val choice = TemplatePage.Choice(card, selection, upgrade)
                if (upgrade.draftChange) TemplatePage.DraftSettings(choice, upgrade)
                else TemplatePage.Review(choice, session.preview(card, selection, upgrade))
            }
        }
    }

    /** Open a private sheet in a new session for the member currently reading T14. */
    fun checks(id: String) {
        if (page != null) return
        current = controller?.openTemplateSession() ?: return
        request { TemplatePage.Checks(it.checks(id)) }
    }

    fun report(id: String) {
        if (page != null) return
        current = controller?.openTemplateSession() ?: return
        request { TemplatePage.Report(it.report(id)) }
    }

    /** The displayed object is also the one-shot button identity. */
    fun mark(shown: TemplatePage.Checks, row: TemplateCheckResult, finding: TemplateFinding) {
        if (page !== shown || !finding.canMark) return
        request { TemplatePage.Checks(it.change(shown.result, row, finding)) }
    }

    fun resume(shown: TemplatePage.Checks, row: TemplateCheckResult) {
        if (page !== shown || !row.canResume) return
        request { TemplatePage.Checks(it.change(shown.result, row, null)) }
    }

    fun choose(card: TemplateCard) {
        val gallery = page as? TemplatePage.Gallery ?: return
        if (gallery.cards.none { it === card }) return
        page = TemplatePage.Choice(card, TemplateSelection(card.id, ""), null)
    }

    fun preview(choice: TemplatePage.Choice, repository: String, trigger: String, zone: String) {
        if (choice !== page) return
        if (choice.upgrade != null && repository != choice.upgrade.repository) return
        val selected = choice.selection.copy(repository = repository, trigger = trigger, zone = zone)
        request { session ->
            val selectedChoice = TemplatePage.Choice(choice.card, selected, choice.upgrade)
            val plan = session.preview(choice.card, selected, choice.upgrade)
            TemplatePage.Review(selectedChoice, plan)
        }
    }

    /** Picking a model always consumes the old preview. A late result cannot change a newer page. */
    fun drafts(review: TemplatePage.Review, model: String?) {
        if (page !== review || review.plan.template != "evals") return
        reviewAgain(review.choice, review.choice.selection.copy(draftModel = model))
    }

    fun drafts(settings: TemplatePage.DraftSettings, model: String?) {
        if (page !== settings || !settings.upgrade.draftChange) return
        reviewAgain(settings.choice, settings.choice.selection.copy(draftModel = model))
    }

    fun changeReviewer(review: TemplatePage.Review, model: String, quote: String) {
        if (page !== review || review.plan.proposal || review.plan.draftChange) return
        reviewAgain(review.choice, review.choice.selection.copy(reviewerModel = model, reviewerQuote = quote))
    }

    private fun reviewAgain(choice: TemplatePage.Choice, selected: TemplateSelection) {
        current?.discard()
        request { session ->
            val next = TemplatePage.Choice(choice.card, selected, choice.upgrade)
            TemplatePage.Review(next, session.preview(choice.card, selected, choice.upgrade))
        }
    }

    fun edit(review: TemplatePage.Review) {
        if (page !== review || review.plan.draftChange) return
        current?.discard()
        page = review.choice
    }

    fun confirm(review: TemplatePage.Review) {
        if (page !== review || !review.plan.canInstall || review.plan.proposal) return
        request { session -> TemplatePage.Result(session.confirm(review.plan)) }
    }

    fun retry(result: TemplatePage.Result) {
        if (page !== result || !result.receipt.draftChange || result.receipt.pending == null) return
        request { session -> TemplatePage.Result(session.retry(result.receipt)) }
    }

    fun close() {
        current?.close()
        current = null
        page = null
    }
}
