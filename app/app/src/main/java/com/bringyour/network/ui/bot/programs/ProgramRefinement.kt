package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.sdk.Sidecar
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/** One owner choice, fixed while the cost and disclosure are visible. */
internal data class ProgramRefineChoice(
    val programId: String,
    val on: Boolean,
    val model: String,
) {
    override fun toString(): String = "ProgramRefineChoice"
}

/** T14 reads this from the program page or the SDK's response. Never log model or member data. */
@Serializable
internal data class ProgramRefinement(
    val program: String,
    val enabled: Boolean,
    val model: String = "",
    val label: String = "",
    val disclosure: String = "",
    val terms: String = "",
    val cost: String = "",
    val approval: String = "",
    val review: String = "",
) {
    override fun toString(): String = "ProgramRefinement"
}

/** Only a preview can create a confirmation. The model picker resetting its choice drops the preview. */
internal class ProgramRefineReview private constructor(
    val choice: ProgramRefineChoice,
    val shown: ProgramRefinement,
) {
    companion object {
        fun read(choice: ProgramRefineChoice, json: String): ProgramRefineReview {
            val shown = SidecarJson.decodeFromString<ProgramRefinement>(json)
            require(shown.program == choice.programId && shown.review.isNotEmpty())
            if (choice.on) {
                require(choice.model.isNotBlank() && shown.model.isNotBlank() && shown.label.isNotBlank())
                require(shown.label == "local" || shown.disclosure.isNotBlank())
                require(shown.cost.isNotBlank() && shown.approval.isNotBlank())
            } else {
                require(choice.model.isEmpty())
            }
            return ProgramRefineReview(
                choice,
                shown.copy(
                    model = botSanitize(shown.model),
                    label = botSanitize(shown.label),
                    disclosure = botSanitize(shown.disclosure),
                    cost = botSanitize(shown.cost),
                    approval = botSanitize(shown.approval),
                ),
            )
        }
    }
}

/** Bound by the program page to one signed-in owner. Run these calls on its worker thread. */
internal class ProgramRefineController(
    private val verified: () -> Boolean,
    private val request: (ProgramRefineChoice, String) -> String,
) {
    constructor(sidecar: Sidecar, verified: () -> Boolean) : this(verified, { choice, review ->
        sidecar.programs().refine(choice.programId, choice.on, choice.model, review)
    })

    fun preview(choice: ProgramRefineChoice): ProgramRefineReview {
        check(verified())
        val review = ProgramRefineReview.read(choice, request(choice, ""))
        check(verified())
        return review
    }

    fun confirm(current: ProgramRefineChoice, reviewed: ProgramRefineReview): ProgramRefinement {
        check(verified() && current == reviewed.choice)
        val result = SidecarJson.decodeFromString<ProgramRefinement>(request(current, reviewed.shown.review))
        check(verified() && result.program == current.programId && result.enabled == current.on)
        check(!current.on || result.model == reviewed.shown.model && result.label == reviewed.shown.label)
        return result
    }
}
