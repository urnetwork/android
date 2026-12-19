package com.bringyour.network.ui.bot.programs

import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Only a current verified installation can supply these short-lived controls. */
@Serializable
internal class SkillLive(
    val talk: Boolean,
    @SerialName("talk_session") val session: String? = null,
    @SerialName("talk_review") val review: String? = null,
    val commands: Map<String, String> = emptyMap(),
    @SerialName("price_per_hour") val price: Long? = null,
    @SerialName("setup_step") val step: String? = null,
    val log: String? = null,
    val actions: List<SkillEffect> = emptyList(),
    val budget: SkillBudget? = null,
) {
    fun verify(phase: String, spent: Long) {
        budget?.let { it.verify(spent) }
        require(phase in setOf("ready", "running", "stopped", "failed", "waking", "stopping"))
        if (talk) {
            require(ProgramsJson.validId(requireNotNull(session)))
            SkillReplies.verifiedDigest(requireNotNull(review))
        } else require(session == null && review == null)
        require(price == null || price > 0)
        require(actions.map { it.review }.distinct().size == actions.size)
        actions.forEach { it.verify(phase) }
    }

    override fun toString() = "SkillLive"
}

@Serializable
internal data class SkillEffect(
    val action: String,
    val review: String,
    val branch: String? = null,
    val pull: SkillPull? = null,
) {
    fun verify(phase: String) {
        SkillReplies.verifiedDigest(review)
        branch?.let { SkillReplies.identity(it) }
        if (action == "pull") {
            val proposal = requireNotNull(pull)
            proposal.verify()
            require(branch == null || branch == proposal.branch)
        } else {
            require(pull == null && action in setOf("stop", "retry"))
            if (action == "retry") require(phase == "failed")
        }
    }

    override fun toString() = "SkillEffect"
}

@Serializable
internal data class SkillPull(
    val repository: String,
    val target: String,
    val base: String,
    val branch: String,
    @SerialName("new_head") val head: String,
    val commits: List<String>,
    val files: List<String>,
    val title: String,
    val body: String,
    @SerialName("commit_messages") val messages: List<String> = emptyList(),
) {
    fun verify() {
        require(commits.isNotEmpty() && files.isNotEmpty())
        (listOf(repository, target, base, branch, head, title) + commits + files).forEach { SkillReplies.identity(it) }
        // Never authorize text the renderer would have to change.
        require((messages + body).all { it == botSanitize(it) })
    }

    override fun toString() = "SkillPull"
}

/** Current private UTC accounting. Only the native reader can identify a dedicated billing agent. */
@Serializable
internal data class SkillBudget(
    @SerialName("limit_nano_usd") val limit: Long,
    @SerialName("spent_nano_usd") val spent: Long,
    val period: String,
    @SerialName("billing_agent_id") val agent: String? = null,
) {
    fun verify(reported: Long) {
        require(spent == reported && spent >= 0 && limit > 0)
        require(period.matches(Regex("[0-9]{4}-(0[1-9]|1[0-2])")))
        require(agent == null || ProgramsJson.validId(agent))
    }

    val canRequest: Boolean get() = agent != null && spent >= limit
    override fun toString() = "SkillBudget"
}

@Serializable
internal class SkillRaiseReceipt(
    val outcome: String,
    @SerialName("approval_id") val approval: String? = null,
)
