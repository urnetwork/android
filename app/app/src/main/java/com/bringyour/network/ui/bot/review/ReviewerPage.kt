package com.bringyour.network.ui.bot.review

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.ReviewFoot
import com.bringyour.network.ui.bot.programs.ReviewUi
import com.bringyour.network.ui.bot.programs.SentenceRow
import com.bringyour.network.ui.bot.programs.reviewAsks
import com.bringyour.network.ui.bot.programs.reviewProblemWords
import com.bringyour.network.ui.bot.programs.toUi
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitPillLine
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarReviewerSnapshot
import com.bringyour.sdk.SidecarReviewerViewController

/** T69: whether another model reviews what is sent, and which (sdk, sidecar_reviewer_view_controller.go). */
@Immutable
internal data class ReviewerUi(
    val read: PageRead,
    // null for an agent that follows the default
    val choice: ReviewerChoice? = null,
    val terms: ReviewerQuote? = null,
    val review: ReviewUi = ReviewUi(),
    // a template's choice, once it is accepted
    val acceptedModel: String = "",
    val acceptedQuote: String = "",
)

/** [model] is "auto" or a model's name. */
@Immutable
internal data class ReviewerChoice(val on: Boolean, val model: String)

@Immutable
internal data class ReviewerQuote(val choice: ReviewerChoice, val summary: String, val checkNanoUsd: Long, val label: String, val tierId: String = "")

internal fun reviewerController(controller: SidecarReviewerViewController) = object : KitController<SidecarReviewerSnapshot, ReviewerUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarReviewerSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarReviewerSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarReviewerSnapshot, previous: ReviewerUi?) = ReviewerUi(
        read = snapshot.read.toPage(),
        choice = snapshot.choice?.let { ReviewerChoice(it.on, it.model) },
        terms = snapshot.terms?.let {
            ReviewerQuote(ReviewerChoice(it.choice.on, it.choice.model), it.summary, it.checkNanoUsd, it.label, it.tierId)
        },
        review = snapshot.review.toUi(),
        acceptedModel = snapshot.acceptedModel,
        acceptedQuote = snapshot.acceptedQuote,
    )
}

/** What the page asks its controller for. */
internal interface ReviewerActions {
    fun refresh() = Unit
    fun choose(model: String) = Unit
    fun accept(reviewVersion: Long, key: String, accepted: Boolean) = Unit
    fun save(reviewVersion: Long) = Unit
    fun back() = Unit

    // opens the model list, whose pick comes back as choose
    fun pick() = Unit
}

internal const val REVIEWER_AUTO = "auto"
internal const val REVIEWER_NONE = "none"

/** T69 in its frame, drawn from state alone: on or off, who, and before a change its price and disclosure whole. */
@Composable
internal fun ReviewerFrame(ui: ReviewerUi?, host: SidecarHostState, actions: ReviewerActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.load_failed)
    val words = pageWords(read = read, host = host, empty = failed, failed = failed)
    val scope = stringResource(R.string.delivery_review_scope)
    val terms = ui?.terms
    val problem = ui?.review?.takeIf { terms == null }?.let { reviewProblemWords(it.problemId, it.problemDeviceName) }
    KitScreen(
        title = stringResource(R.string.programs_reviewer),
        onBack = if (terms == null) onBack else actions::back,
        foot = if (ui == null || terms == null) null else ({
            ReviewFoot(ui.review, stringResource(R.string.save), onReview = { actions.choose(terms.choice.model) }, onAct = actions::save)
        }),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (ui == null) return@read
                // the choice that is reviewed stands in for the one in force until it is saved or left
                val choice = terms?.choice ?: ui.choice
                group("choice") {
                    val on = choice?.on == true
                    KitRow(
                        title = stringResource(R.string.delivery_review_title),
                        supporting = if (choice == null) stringResource(R.string.programs_follows_default) else null,
                        end = if (ui.review.reviewing) {
                            KitEnd.Busy(stringResource(R.string.delivery_review_title))
                        } else {
                            KitEnd.Switch(on) { actions.choose(if (it) REVIEWER_AUTO else REVIEWER_NONE) }
                        },
                        enabled = !ui.review.acting,
                    )
                    if (on) {
                        KitRow(
                            title = stringResource(R.string.programs_reviewer),
                            end = KitEnd.Go(
                                if (choice.model == REVIEWER_AUTO) stringResource(R.string.dev_ip_family_auto) else untrusted(choice.model),
                            ),
                            enabled = !ui.review.reviewing && !ui.review.acting,
                            onClick = actions::pick,
                        )
                    }
                }
                note(scope, key = "scope")
                problem?.let { note(it, key = "problem") }
                if (terms != null) {
                    group("terms") { QuoteRows(terms) }
                    reviewAsks(ui.review, actions::refresh, actions::accept)
                }
            }
        }
    }
}

/** The core's words for the choice, and the most a check costs beside what a run holds for two. */
@Composable
private fun QuoteRows(terms: ReviewerQuote) {
    val locale = LocalConfiguration.current.locales[0]
    SentenceRow(terms.summary, terms.label.takeIf { terms.tierId.isEmpty() })
    tierPill(terms.tierId)?.let { KitPillLine(null, it, Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.s)) }
    if (terms.checkNanoUsd != 0L) {
        KitRow(
            title = stringResource(R.string.delivery_review_check),
            supporting = stringResource(R.string.programs_review_hold, kitMoney(terms.checkNanoUsd * 2, KitMoney.Exact, locale)),
            end = KitEnd.Value(kitMoney(terms.checkNanoUsd, KitMoney.Exact, locale)),
        )
    }
}
