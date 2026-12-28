package com.bringyour.network.ui.bot.programs

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAsked
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.storageWords
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.disclosureWords
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/**
 * What the person accepts before the act, each on a card of its own: the
 * whole text first, and its switch under it. A text that could not be read
 * has no switch, since nobody can accept what they were not shown.
 */
internal fun KitColumnScope.reviewAsks(
    review: ReviewUi,
    onRetry: () -> Unit,
    onAccept: (version: Long, key: String, accepted: Boolean) -> Unit,
) {
    for (ask in review.asks) {
        group("ask:" + ask.key) { ReviewAskCard(ask, enabled = !review.acting) { onAccept(review.version, ask.key, it) } }
    }
    if (review.textsUnread) {
        block("asks-unread") {
            KitMessage(
                stringResource(R.string.review_text_unread),
                action = KitAction(stringResource(R.string.retry), onClick = onRetry),
                inCard = true,
            )
        }
    }
}

@Composable
private fun ReviewAskCard(ask: ReviewAsk, enabled: Boolean, onAccept: (Boolean) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val title = stringResource(
        when (ask.kindId) {
            Sdk.SidecarReviewAskReviewer -> R.string.delivery_review_title
            Sdk.SidecarReviewAskDrafts -> R.string.templates_drafts
            Sdk.SidecarReviewAskEditor -> R.string.programs_propose
            Sdk.SidecarReviewAskFinish -> R.string.programs_allow_finish
            Sdk.SidecarReviewAskMentor -> R.string.amp_mentor
            else -> R.string.bot_run_models_title
        },
    )
    val agents = ask.agents.map(::untrusted).takeIf { it.isNotEmpty() }?.let { ListFormatter.getInstance(locale).format(it) }
    if (ask.disclosure == null) SentenceRow(title, agents) else DisclosureCardText(kitFacts(title, agents).orEmpty(), ask.disclosure)
    if (!ask.unread) KitRow(title = stringResource(R.string.programs_accept), end = KitEnd.Switch(ask.accepted, onAccept), enabled = enabled)
}

/** A disclosure whole on one card, in the policy's words and order, and last which edition it is. */
@Composable
internal fun DisclosureCardText(title: String, text: DisclosureUi) {
    val words = disclosureWords(text)
    Column(
        Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
    ) {
        KitText(title, KitType.detail, TextMuted)
        listOf(text.summary, text.labelText, text.asksText).filter { it.isNotEmpty() }.forEach { ReviewText(it) }
        if (text.exposed.isNotEmpty()) {
            KitText(words.exposed, KitType.detail, TextMuted)
            text.exposed.forEach { ReviewText(it) }
        }
        if (text.privateLines.isNotEmpty()) {
            KitText(words.privateTitle, KitType.detail, TextMuted)
            text.privateLines.forEach { ReviewText(it) }
        }
        KitText(words.edition, KitType.detail, TextMuted)
    }
}

/**
 * A sentence, or a name that must be seen to its end, on a card of rows. A
 * row's title is cut at one line: what a person agrees to never is.
 */
@Composable
internal fun SentenceRow(text: String, supporting: String? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .heightIn(min = KitSpace.row)
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
        verticalArrangement = Arrangement.Center,
    ) {
        ReviewText(text)
        if (!supporting.isNullOrEmpty()) KitNote(supporting)
    }
}

@Composable
internal fun ReviewText(text: String, modifier: Modifier = Modifier) {
    KitText(text, KitType.body, TextPrimary, modifier)
}

/** An act that waits for an approval on another device, over what was reviewed. */
internal fun KitColumnScope.reviewPending(review: ReviewUi) {
    if (review.stageId != Sdk.SidecarReviewStagePending) return
    block("pending") {
        KitAttention(
            title = stringResource(R.string.bot_run_approval_title),
            body = stringResource(R.string.bot_run_approval_elsewhere),
            actions = emptyList(),
        )
    }
}

/**
 * The column of such a page. What [asked] names was written by another: its
 * act waits for the end of the page, once there is only the act left to do.
 */
@Composable
internal fun ReviewColumn(asked: KitAsked<LazyListState>?, review: ReviewUi, content: KitColumnScope.() -> Unit) {
    if (asked == null) KitColumn(content = content) else KitAskedPage(asked, asks = review.stageId == Sdk.SidecarReviewStageReview, content = content)
}

/** A page of one act while there is no controller for it: its outline until there is, or why there is none. */
@Composable
internal fun AwayFrame(title: String, host: SidecarHostState, onBack: () -> Unit) {
    val read = pageReadOf(host)
    val words = pageWords(read, host, empty = "", failed = stringResource(R.string.load_failed))
    KitScreen(title = title, onBack = onBack) {
        KitColumn { read(read.shown, words, onRetry = {}, skeletonRows = 5) {} }
    }
}

/**
 * The foot of a page that is reviewed first: why the last step didn't go
 * through, then the one button. It reviews the form, then does the act, once
 * what it accepts was [read].
 */
@Composable
internal fun ReviewFoot(review: ReviewUi, act: String, onReview: () -> Unit, onAct: (version: Long) -> Unit, read: Boolean = true) {
    if (review.problemId == Sdk.SidecarReviewProblemNotYet) return NotYetNote()
    reviewProblemWords(review.problemId, review.problemDeviceName)?.let { KitNote(it, Modifier.padding(bottom = KitSpace.s)) }
    val reviewed = review.stageId == Sdk.SidecarReviewStageReview
    if (review.stageId == Sdk.SidecarReviewStagePending || review.stageId == Sdk.SidecarReviewStageDone) return
    KitButton(
        KitAction(
            if (reviewed) act else stringResource(R.string.bot_thr_review),
            enabled = if (reviewed) review.canAct && read else review.canReview,
        ) { if (reviewed) onAct(review.version) else onReview() },
        KitWeight.Primary,
        fill = true,
        busy = review.reviewing || review.acting,
    )
}

/** What stands in place of an act that nobody can do yet: no button and no price beside it (D-UI-131). */
@Composable
internal fun NotYetNote() = KitNote(stringResource(R.string.not_available_yet))

/** Why a review or its act stopped; null for nothing. [deviceName] is the device that a move of the storage waits for. */
@Composable
internal fun reviewProblemWords(problemId: String, deviceName: String = ""): String? = when (problemId) {
    "" -> null
    Sdk.SidecarReviewProblemRefused -> stringResource(R.string.review_refused)
    Sdk.SidecarReviewProblemExpired -> stringResource(R.string.review_expired)
    Sdk.SidecarReviewProblemOffline -> stringResource(R.string.load_failed)
    Sdk.SidecarReviewProblemUnavailable -> stringResource(R.string.sidecar_state_unavailable)
    Sdk.SidecarReviewProblemNotYet -> stringResource(R.string.not_available_yet)
    Sdk.SidecarReviewProblemNotAllowed -> stringResource(R.string.models_not_allowed)
    else -> storageWords(problemId, deviceName) ?: stringResource(R.string.connected_apps_unconfirmed)
}
