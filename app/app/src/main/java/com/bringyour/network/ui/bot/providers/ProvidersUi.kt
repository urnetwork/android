package com.bringyour.network.ui.bot.providers

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarModelOverrunRow
import com.bringyour.sdk.SidecarModelProviderRow
import com.bringyour.sdk.SidecarModelProvidersSnapshot
import com.bringyour.sdk.SidecarReadState

/*
 * The model providers (DESIGN-UI T60) as the sdk's controller has them, in
 * plain values read once off the main thread. Money is in nano-USD and times in
 * unix millis, 0 for none.
 */

@Immutable
internal data class ProvidersUi(
    val read: KitShown = kitShown("loading", "", false),
    // the person decides for the network, else its admins do
    val canAnswer: Boolean = false,
    // in the order that they need attention
    val rows: List<ProviderUi> = emptyList(),
    val stoppedCount: Int = 0,
    val verifiedHardware: List<String> = emptyList(),
    val open: ProviderUi? = null,
    val overrunsRead: KitShown = kitShown("loading", "", false),
    val overruns: KitWindow<OverrunUi> = KitWindow(emptyList(), KitNewest.First),
    val review: ProviderReviewUi? = null,
    // why the last answer was not taken, "" for none
    val errorId: String = "",
    val notices: List<ProviderNoticeUi> = emptyList(),
)

@Immutable
internal data class ProviderUi(
    val key: String,
    val name: String,
    // a Sdk.SidecarModelProvider* state
    val state: String,
    val question: Boolean = false,
    val canKeep: Boolean = false,
    val canStop: Boolean = false,
    val canResume: Boolean = false,
    // the answer to it is on its way
    val sending: Boolean = false,
    // the person decides, and this device can't tell what a stop would do
    val stopUnknown: Boolean = false,
    val answeredBy: String = "",
    val answerMillis: Long = 0,
    val overrunCount: Long = 0,
    val overrunNanoUsd: Long = 0,
    val sinceAnswerCount: Long = 0,
    val latest: OverrunUi? = null,
    // a Sdk.SidecarModelTier* value
    val tierId: String = "",
)

/** A call that went past its budget. */
@Immutable
internal data class OverrunUi(
    override val key: String,
    val settleMillis: Long,
    val nanoUsd: Long,
    val overrunNanoUsd: Long,
    val leftNanoUsd: Long,
    // "agent_day" and the like, "" when it passed what was set aside for it
    val budget: String,
    val agentName: String,
    val model: String,
    // the model asked for where another served
    val askedModel: String,
) : KitRowValue

@Immutable
internal data class ProviderReviewUi(
    val revision: String,
    val name: String,
    // a Sdk.SidecarModelProviderStop or Resume
    val answer: String,
    // it is not as it was when the review opened
    val changed: Boolean = false,
    val sending: Boolean = false,
    val moves: List<ProviderMoveUi> = emptyList(),
)

/** Where a model's calls go when its provider stops, "" when the model stops too. */
@Immutable
internal data class ProviderMoveUi(val model: String, val destination: String)

/** What to tell the person of outside the page. */
@Immutable
internal data class ProviderNoticeUi(
    // its own, which nobody can guess
    val key: String,
    val name: String,
    val paused: Boolean,
    // it was kept, and did it again
    val again: Boolean,
    val canStop: Boolean,
    val canAnswer: Boolean,
    val overrun: OverrunUi,
)

/** The [snapshot] as plain values: its calls are the changes to [previous]'s. */
internal fun providersUi(snapshot: SidecarModelProvidersSnapshot, previous: ProvidersUi?): ProvidersUi = ProvidersUi(
    read = shown(snapshot.read),
    canAnswer = snapshot.canAnswer,
    rows = sdkValues(snapshot.rows.len(), snapshot.rows::get, ::providerUi),
    stoppedCount = snapshot.stoppedCount.toInt(),
    verifiedHardware = sdkValues(snapshot.verifiedHardware.len(), snapshot.verifiedHardware::get) { it },
    open = snapshot.open?.let(::providerUi),
    overrunsRead = shown(snapshot.overrunsRead),
    overruns = snapshot.window.toWindow(
        snapshot.window.rows(previous?.overruns?.rows, snapshot.overruns::get, ::overrunUi), KitNewest.First, snapshot.version,
    ),
    review = snapshot.review?.let { review ->
        ProviderReviewUi(
            revision = review.revision, name = review.name, answer = review.answer, changed = review.changed, sending = review.sending,
            moves = sdkValues(review.moves.len(), review.moves::get) { ProviderMoveUi(it.model, it.destination) },
        )
    },
    errorId = snapshot.errorId,
    notices = sdkValues(snapshot.notices.len(), snapshot.notices::get) {
        ProviderNoticeUi(it.key, it.name, it.paused, it.again, it.canStop, it.canAnswer, overrunUi(it.overrun))
    },
)

private fun providerUi(row: SidecarModelProviderRow) = ProviderUi(
    key = row.key, name = row.name, state = row.state, question = row.question, canKeep = row.canKeep, canStop = row.canStop,
    canResume = row.canResume, sending = row.sending, stopUnknown = row.stopUnknown, answeredBy = row.answeredBy, answerMillis = row.answerMillis,
    overrunCount = row.overrunCount, overrunNanoUsd = row.overrunNanoUsd, sinceAnswerCount = row.sinceAnswerCount,
    latest = row.latest?.let(::overrunUi),
    tierId = row.tierId,
)

private fun overrunUi(row: SidecarModelOverrunRow) = OverrunUi(
    key = row.key, settleMillis = row.settleMillis, nanoUsd = row.amountNanoUsd, overrunNanoUsd = row.overrunNanoUsd,
    leftNanoUsd = row.leftNanoUsd, budget = row.budget, agentName = row.agentName, model = row.model, askedModel = row.askedModel,
)

private fun shown(read: SidecarReadState): KitShown = kitShown(read.state, read.stale, read.canRetry)
