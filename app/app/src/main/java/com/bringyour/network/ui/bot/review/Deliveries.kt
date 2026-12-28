package com.bringyour.network.ui.bot.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.programTime
import com.bringyour.network.ui.bot.programs.strings
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitChip
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSplitRow
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarDeliveriesSnapshot
import com.bringyour.sdk.SidecarDeliveriesViewController
import com.bringyour.sdk.SidecarDelivery
import com.bringyour.sdk.SidecarDeliveryAction
import com.bringyour.sdk.SidecarDeliveryReview

/** T71: what a run wants to send and its reviewer refused (sdk, sidecar_deliveries_view_controller.go). */
@Immutable
internal data class DeliveriesUi(
    val read: PageRead,
    val deliveries: List<Delivery> = emptyList(),
    // a notification is due now; it says nothing of a delivery, and its id rises with each new one
    val noticeId: Long? = null,
    val noticeUntilMillis: Long = 0,
)

/** [revision] goes with the answer: another one is refused. */
@Immutable
internal data class Delivery(
    val key: String,
    val revision: Long,
    val runId: String,
    // null from an older core, whose request is only its text
    val review: DeliveryVerdict?,
    val text: String,
    val expiresAtMillis: Long,
    val canSend: Boolean,
    val canRefuse: Boolean,
    val acting: Boolean,
    // an Sdk.SidecarDeliveryProblem* value
    val problemId: String,
)

/** Why the reviewer refused it, and what waits; a model's and the run's words, so untrusted. */
@Immutable
internal data class DeliveryVerdict(
    // an Sdk.SidecarReviewSeverity* value
    val severityId: String,
    val model: String,
    val reasons: List<DeliveryReason>,
    val actions: List<DeliveryAct>,
    val actionText: String,
    val result: List<String>,
)

@Immutable
internal data class DeliveryReason(val criterion: String, val finding: String, val evidence: String)

@Immutable
internal data class DeliveryAct(
    val kind: String,
    val fields: List<Pair<String, String>>,
    val subject: String,
    val text: List<String>,
    val sections: List<Pair<String, List<String>>>,
)

internal fun deliveriesController(controller: SidecarDeliveriesViewController) = object : KitController<SidecarDeliveriesSnapshot, DeliveriesUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarDeliveriesSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarDeliveriesSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarDeliveriesSnapshot, previous: DeliveriesUi?) = DeliveriesUi(
        read = snapshot.read.toPage(),
        deliveries = sdkValues(snapshot.deliveries.len(), snapshot.deliveries::get, SidecarDelivery::toUi),
        noticeId = if (snapshot.hasNotice) snapshot.noticeId else null,
        noticeUntilMillis = snapshot.noticeUntilMillis,
    )
}

private fun SidecarDelivery.toUi() = Delivery(
    key = key,
    revision = revision,
    runId = runId,
    review = review?.toVerdict(),
    text = text,
    expiresAtMillis = expiresAtMillis,
    canSend = canSend,
    canRefuse = canRefuse,
    acting = acting,
    problemId = problem,
)

internal fun SidecarDeliveryReview.toVerdict() = DeliveryVerdict(
    severityId = severity,
    model = model,
    reasons = sdkValues(reasons.len(), reasons::get) { DeliveryReason(it.criterion, it.finding, it.evidence) },
    actions = sdkValues(actions.len(), actions::get, SidecarDeliveryAction::toUi),
    actionText = actionText,
    result = result?.strings().orEmpty(),
)

private fun SidecarDeliveryAction.toUi() = DeliveryAct(
    kind = kind,
    fields = sdkValues(fields.len(), fields::get) { it.name to it.value },
    subject = subject,
    text = text?.strings().orEmpty(),
    sections = sdkValues(sections.len(), sections::get) { it.title.ifEmpty { it.name } to it.lines.strings() },
)

/** What the card asks its controller for. */
internal interface DeliveriesActions {
    fun send(key: String, revision: Long) = Unit
    fun refuse(key: String, revision: Long) = Unit
    fun openRun(runId: String) = Unit
}

/** Each delivery that waits, on a card of its own in the list that needs the person. */
internal fun KitColumnScope.deliveries(ui: DeliveriesUi, actions: DeliveriesActions) {
    ui.deliveries.forEach { delivery -> block("delivery:" + delivery.key) { DeliveryCard(delivery, actions) } }
}

/** What waits, to whom, why it was refused and until when; then Don't send and Send anyway. */
@Composable
internal fun DeliveryCard(delivery: Delivery, actions: DeliveriesActions) {
    val locale = LocalConfiguration.current.locales[0]
    var whole by rememberSaveable(delivery.key) { mutableStateOf(false) }
    val review = delivery.review
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        // what waits and why, before the buttons that decide it
        if (review == null) KitCode(untrusted(delivery.text), words = true) else KitGroup { VerdictText(review) }
        KitAttention(
            title = stringResource(R.string.delivery_review_failed),
            body = kitFacts(
                review?.actions?.firstOrNull()?.let { kitFacts(untrusted(it.kind), untrusted(it.subject)) },
                if (delivery.expiresAtMillis == 0L) null else stringResource(R.string.delivery_dropped_at, programTime(delivery.expiresAtMillis, locale)),
            ),
            actions = listOf(
                KitAction(stringResource(R.string.delivery_review_dont_send), enabled = delivery.canRefuse && !delivery.acting) {
                    actions.refuse(delivery.key, delivery.revision)
                },
                KitAction(stringResource(R.string.delivery_review_send_anyway), enabled = delivery.canSend && !delivery.acting, agrees = true) {
                    actions.send(delivery.key, delivery.revision)
                },
                KitAction(stringResource(R.string.delivery_review_open), enabled = delivery.runId.isNotEmpty()) { actions.openRun(delivery.runId) },
                KitAction(stringResource(R.string.delivery_request)) { whole = true },
            ),
        )
        deliveryProblem(delivery.problemId)?.let { KitNote(it) }
    }
    if (whole) KitSheet(title = stringResource(R.string.delivery_request), onDismiss = { whole = false }) { KitCode(untrusted(delivery.text), words = true) }
}

/** The reviewer's reasons with their evidence, then what it would send, every value of it. */
@Composable
internal fun VerdictText(review: DeliveryVerdict) {
    Column(Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        severityWord(review.severityId)?.let { KitChip(it, if (review.severityId == Sdk.SidecarReviewSeverityMinor) KitTone.Caution else KitTone.Danger) }
        review.reasons.forEach { reason ->
            Text(untrusted(reason.finding), style = KitType.body, color = TextPrimary)
            Labelled(stringResource(R.string.delivery_review_criterion), reason.criterion)
            Labelled(stringResource(R.string.delivery_review_evidence), reason.evidence)
        }
        if (review.actionText.isNotEmpty()) {
            KitCode(untrusted(review.actionText), words = true)
        } else {
            review.actions.forEach { ActionText(it) }
        }
        if (review.model.isNotEmpty()) KitNote(stringResource(R.string.programs_reviewer) + " " + untrusted(review.model))
    }
}

@Composable
private fun ActionText(act: DeliveryAct) {
    act.fields.forEach { (name, value) -> Labelled(fieldWord(name), value) }
    if (act.subject.isNotEmpty()) Text(untrusted(act.subject), style = KitType.body, color = TextPrimary)
    act.text.forEach { Text(untrusted(it), style = KitType.body, color = TextPrimary) }
    act.sections.forEach { (title, lines) ->
        Text(untrusted(title), style = KitType.detail, color = TextMuted)
        lines.forEach { Text(untrusted(it), style = KitType.body, color = TextPrimary) }
    }
}

/** A quiet label with its untrusted value whole beside it, or under it where it doesn't fit; nothing where there is no value. */
@Composable
private fun Labelled(label: String, value: String) {
    if (value.isBlank()) return
    KitSplitRow(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        start = { Text(label, style = KitType.detail, color = TextMuted) },
        end = { Text(untrusted(value), style = KitType.detail, color = TextPrimary) },
    )
}

/** The app's word for a value the core names; one the app has no word for keeps the core's. */
@Composable
private fun fieldWord(name: String): String = when (name) {
    "recipients" -> stringResource(R.string.programs_recipients)
    else -> untrusted(name)
}

@Composable
internal fun severityWord(severityId: String): String? = when (severityId) {
    Sdk.SidecarReviewSeverityMinor -> stringResource(R.string.delivery_review_minor)
    Sdk.SidecarReviewSeverityMajor -> stringResource(R.string.delivery_review_major)
    Sdk.SidecarReviewSeverityBlocker -> stringResource(R.string.delivery_review_blocker)
    else -> null
}

@Composable
private fun deliveryProblem(problemId: String): String? = when (problemId) {
    "" -> null
    Sdk.SidecarDeliveryProblemChanged -> stringResource(R.string.delivery_changed)
    Sdk.SidecarDeliveryProblemOffline -> stringResource(R.string.load_failed)
    else -> stringResource(R.string.connected_apps_unconfirmed)
}
