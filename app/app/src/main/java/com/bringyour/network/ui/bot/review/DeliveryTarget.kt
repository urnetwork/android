package com.bringyour.network.ui.bot.review

import com.bringyour.network.ui.account.team.isTeamMemberId
import com.bringyour.network.ui.bot.botSanitize

/** Kind 31. The action text is for reading only, including any ids it contains. */
internal const val DELIVERY_REVIEW = "delivery_review"

internal fun deliveryTarget(
    kind: String,
    action: String,
    run: String,
    id: String,
    requester: String,
    template: Boolean,
    uses: Long,
    channel: String,
    refused: String,
    text: String,
): String? = run.takeIf {
    kind == "request" && action == DELIVERY_REVIEW && !template && uses == 1L && refused.isEmpty() &&
        (channel == "device" || channel == "presence") && text.isNotBlank() && text == botSanitize(text) &&
        isTeamMemberId(id) && isTeamMemberId(run) && isTeamMemberId(requester)
}
