package com.bringyour.network.ui.bot.intent

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotDeadlineCard
import com.bringyour.network.ui.bot.BotWorkUi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/** The native projection excludes commands and launch instructions. Every string is inert agent text. */
@Serializable
internal data class PlanIntent(
    val goal: String,
    val ask: String = "",
    val done: String = "",
    val asks: List<Ask> = emptyList(),
    @SerialName("first_pass") val first: List<String> = emptyList(),
    val estimate: Long = 0,
    val later: List<Next> = emptyList(),
    val also: List<Next> = emptyList(),
    val unclear: List<Issue> = emptyList(),
) {
    @Serializable
    data class Ask(val text: String, val answered: String = "")

    @Serializable
    data class Next(val text: String, val why: String = "", val kind: String)

    @Serializable
    data class Issue(val text: String, val default: String = "", val question: String = "")

    companion object {
        fun read(card: JsonObject): PlanIntent? = runCatching {
            val intent = SidecarJson.decodeFromJsonElement<PlanIntent>(card)
            require(intent.goal.isNotBlank() && intent.estimate in 0..Long.MAX_VALUE / 60_000)
            require((intent.later + intent.also).all { it.kind in setOf("do", "offer") && it.text.isNotBlank() })
            require(intent.unclear.all { it.text.isNotBlank() && it.default.isBlank() != it.question.isBlank() })
            intent
        }.getOrNull()
    }
}

internal fun BotDeadlineCard.confirmedIntent(work: BotWorkUi): PlanIntent? {
    val current = (work as? BotWorkUi.Current)?.snapshot ?: return null
    val report = current.work ?: return null
    return intent?.takeIf {
        current.pair == pair && workRevision > 0L && current.revision == workRevision.toULong() &&
            current.revision == report.revision && it.goal == report.goal
    }
}
