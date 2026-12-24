package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.toUi
import com.bringyour.sdk.SidecarReview
import com.bringyour.sdk.StringList

/**
 * Where an act that is reviewed first stands (sdk, sidecar_review.go): a
 * schedule, a share, an import, a template, a skill, a mentor, a reviewer.
 * [version] goes with every step after the review, so what is confirmed is
 * what was shown.
 */
@Immutable
internal data class ReviewUi(
    val version: Long = 0,
    // an Sdk.SidecarReviewStage* and a SidecarReviewProblem* value
    val stageId: String = "",
    val problemId: String = "",
    // the device that the move of the storage waits for, where that is the problem
    val problemDeviceName: String = "",
    val reviewing: Boolean = false,
    val acting: Boolean = false,
    val canReview: Boolean = false,
    val canAct: Boolean = false,
    val asks: List<ReviewAsk> = emptyList(),
    val textsUnread: Boolean = false,
)

/** Something the person accepts by itself before the act, with the whole text of it. */
@Immutable
internal data class ReviewAsk(
    val key: String,
    // an Sdk.SidecarReviewAsk* value
    val kindId: String,
    // untrusted
    val agents: List<String> = emptyList(),
    // null for one with no disclosure, and while its text could not be read
    val disclosure: DisclosureUi? = null,
    val unread: Boolean = false,
    val accepted: Boolean = false,
)

internal fun SidecarReview.toUi() = ReviewUi(
    version = version,
    stageId = stage,
    problemId = problem,
    problemDeviceName = problemDeviceName,
    reviewing = reviewing,
    acting = acting,
    canReview = canReview,
    canAct = canAct,
    asks = sdkValues(asks.len(), asks::get) {
        ReviewAsk(it.key, it.kind, it.agents.strings(), it.disclosure?.toUi(), it.unread, it.accepted)
    },
    textsUnread = textsUnread,
)

internal fun StringList.strings(): List<String> = sdkValues(len(), this::get) { it }
