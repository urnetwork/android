package com.bringyour.network.ui.bot.amplifiers

import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.ReviewUi
import com.bringyour.network.ui.bot.programs.toUi
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMentorSnapshot
import com.bringyour.sdk.SidecarMentorViewController

/** T28: a stronger model beside the agent's own, or the default for them all (sdk, sidecar_mentor_view_controller.go). */
@Immutable
internal data class MentorUi(
    val read: PageRead,
    // "" for the default
    val agent: String = "",
    val worker: String = "",
    // goes with a choice
    val revision: Long = 0,
    // Sdk.SidecarMentorNone for none by choice, "" for one that follows the default
    val mentor: String = "",
    val default: String = "",
    val suggestion: MentorSuggestion? = null,
    // the choice that waits for its disclosure
    val terms: MentorTerms? = null,
    val review: ReviewUi = ReviewUi(),
    // what no check shows of the machines the mentor in force runs on, "" for nothing to say
    val note: String = "",
)

/** A pair the core's signed picker suggests, with its figures; [projected] where nobody measured it. */
@Immutable
internal data class MentorSuggestion(
    val model: String,
    val tag: String,
    val projected: Boolean,
    val reason: String,
    val tests: String,
    val price: String,
    val tierId: String = "",
)

@Immutable
internal data class MentorTerms(val model: String, val price: String, val label: String, val workerLabel: String, val tierId: String = "", val workerTierId: String = "")

internal fun mentorController(controller: SidecarMentorViewController) = object : KitController<SidecarMentorSnapshot, MentorUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarMentorSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarMentorSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarMentorSnapshot, previous: MentorUi?) = MentorUi(
        read = snapshot.read.toPage(),
        agent = snapshot.agent,
        worker = snapshot.worker,
        revision = snapshot.revision,
        mentor = snapshot.mentor,
        default = snapshot.defaultMentor,
        suggestion = snapshot.suggestion?.let { MentorSuggestion(it.model, it.tag, it.projected, it.reason, it.tests, it.price, it.tierId) },
        terms = snapshot.terms?.let { MentorTerms(it.model, it.price, it.label, it.workerLabel, it.tierId, it.workerTierId) },
        review = snapshot.review.toUi(),
        note = snapshot.mentorNote,
    )
}

/** What the mentor's rows ask their controller for. */
internal interface MentorActions {
    fun refresh() = Unit
    fun choose(revision: Long, model: String) = Unit
    fun accept(reviewVersion: Long, key: String, accepted: Boolean) = Unit
    fun save(reviewVersion: Long) = Unit
    fun back() = Unit

    // opens the model list, whose pick comes back as choose
    fun pick() = Unit
}

/** The mentor in force, the one the core suggests, and another or none. */
internal fun KitColumnScope.mentor(ui: MentorUi, actions: MentorActions) {
    group("mentor") {
        val none = stringResource(R.string.none)
        val shown = ui.mentor.ifEmpty { ui.default }
        val acting = ui.review.acting || ui.review.reviewing
        KitRow(
            title = stringResource(R.string.amp_mentor),
            supporting = listOfNotNull(
                stringResource(R.string.amp_mentor_line),
                if (ui.mentor.isEmpty() && ui.agent.isNotEmpty()) stringResource(R.string.programs_follows_default) else null,
                ui.note.ifEmpty { null },
            ).joinToString("\n"),
            end = if (acting) {
                KitEnd.Busy(stringResource(R.string.amp_mentor))
            } else {
                KitEnd.Go(if (shown.isEmpty() || shown == Sdk.SidecarMentorNone) none else untrusted(shown))
            },
            onClick = actions::pick,
        )
        ui.suggestion?.let { suggestion ->
            KitRow(
                title = untrusted(suggestion.model),
                titleLines = KIT_WHOLE,
                pill = tierPill(suggestion.tierId),
                supporting = kitFacts(
                    if (suggestion.projected && suggestion.tag.isNotEmpty()) stringResource(R.string.amp_projected, suggestion.tag) else suggestion.tag,
                    suggestion.reason,
                    suggestion.tests,
                    suggestion.price,
                ),
                end = KitEnd.Act(KitAction(stringResource(R.string.amp_add), enabled = !acting) { actions.choose(ui.revision, suggestion.model) }),
            )
        }
        if (shown.isNotEmpty() && shown != Sdk.SidecarMentorNone) {
            KitRow(
                title = stringResource(R.string.amp_no_mentor),
                enabled = !acting,
                onClick = { actions.choose(ui.revision, Sdk.SidecarMentorNone) },
            )
        }
    }
}
