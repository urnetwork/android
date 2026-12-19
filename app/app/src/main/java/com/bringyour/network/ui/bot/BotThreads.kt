package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/** Values decoded from the authenticated thread view. A failed or incomplete read never supplies a count. */
@Serializable
internal data class BotThreadReview(
    val cursor: String,
    val questions: Int,
    val work: Int,
    val problems: Int,
    val amber: Boolean,
    val groups: List<BotThreadGroup>,
    val digest: BotThreadDigest? = null,
) {
    val total get() = questions + work + problems
    val rows get() = groups.orEmpty().flatMap { it.rows }

    fun work(pair: BotWorkPair, threadId: String): BotThreadRow? =
        rows.singleOrNull {
            pair.valid() && it.id == threadId && it.id.any { ch -> ch != '0' } &&
                it.sourceRunId == pair.run && it.sourceAgentId == pair.agent &&
                it.kind == "work" && it.open && it.actionable
        }

    fun problem(programId: String, threadId: String): BotThreadRow? =
        rows.singleOrNull {
            programId.isNotBlank() && it.id == threadId && it.message == programId &&
                it.kind == "problem" && it.open && it.problemRunIds.isNotEmpty()
        }
}

@Serializable
internal data class BotThreadDigest(val id: String, val new: List<String> = emptyList(), val amber: List<String> = emptyList())

@Serializable
internal data class BotThreadGroup(
    val kind: String,
    val name: String,
    val rows: List<BotThreadRow>,
    val backlog: String = "",
)

@Serializable
internal data class BotThreadRow(
    val id: String,
    val revision: String,
    val kind: String,
    val what: String,
    val state: String,
    val title: String,
    val source: String,
    val waitsOn: String,
    val amber: Boolean,
    val ageMillis: Long,
    val why: String = "",
    val next: String = "",
    val device: String = "",
    val repository: String = "",
    val branch: String = "",
    val worktree: String = "",
    val paths: List<String> = emptyList(),
    val message: String = "",
    val default: String = "",
    val untrusted: Boolean = false,
    val unverified: Boolean = false,
    val closed: String = "",
    val restoreUntilMillis: Long = 0L,
    val question: BotThreadCard? = null,
    val problemRunIds: List<String> = emptyList(),
    val sourceRunId: String = "",
    val sourceAgentId: String = "",
) {
    val open get() = state in setOf("open", "gone unmerged", "finishing")
    val actionable get() = !unverified && state != "finishing" && what !in setOf("redacted", "editor draft", "unreadable")
    val canRecommend get() = default.isNotBlank() || question?.questions?.all { it.recommended != null && it.recommended in it.options.indices } == true
}

@Serializable
internal data class BotThreadCard(val questions: List<BotThreadQuestion>)

@Serializable
internal data class BotThreadQuestion(
    val question: String,
    val options: List<BotThreadOption>,
    val recommended: Int? = null,
    @SerialName("multi_select") val multi: Boolean = false,
)

@Serializable
internal data class BotThreadOption(val label: String, val description: String, val preview: String = "")

@Serializable
internal data class BotThreadAnswer(
    val question: Int,
    val choices: List<Int>? = null,
    val other: String? = null,
)

/** The person supplies a selection. The SDK resolves its identity, scope, authority and actual effects anew. */
@Serializable
internal data class BotThreadChoice(
    val verb: String,
    val id: String? = null,
    val closePull: Boolean = false,
    val all: Boolean = false,
    val repository: String? = null,
    val backlog: String? = null,
    val practice: String? = null,
    val always: Boolean = false,
    val recommended: Boolean = false,
    val answer: String? = null,
    val answers: List<BotThreadAnswer>? = null,
) {
    fun wire(): String = SidecarJson.encodeToString(this)
}

@Serializable
internal data class BotThreadPlan(val items: List<BotThreadStep>)

@Serializable
internal data class BotThreadStep(
    val repository: String,
    val destination: String,
    val remote: String,
    val target: String,
    val practice: String,
)

@Serializable
internal data class BotThreadPreview(
    val title: String,
    val lines: List<String>? = null,
    val digest: String = "",
    val members: List<BotThreadPreview> = emptyList(),
    val untrusted: Boolean = false,
    val closePullAvailable: Boolean = false,
    val blocked: String = "",
    val need: String = "",
    val plan: BotThreadPlan? = null,
    val question: BotThreadCard? = null,
) {
    val canConfirm get() = digest.matches(Regex("[0-9a-f]{64}")) && blocked.isEmpty() && need.isEmpty()
}

internal object BotThreadJson {
    private val idPattern = Regex("[0-9a-f]{32}")

    fun review(text: String): BotThreadReview = SidecarJson.decodeFromString<BotThreadReview>(text).also { review ->
        require(Regex("[0-9a-f]{64}").matches(review.cursor.substringBefore('.')))
        require(review.cursor.substringAfter('.', "") == review.digest?.id.orEmpty())
        require(review.digest?.let { it.id.isNotBlank() } != false)
        val rows = review.rows
        val counted = rows.filter { it.open }
        require(rows.map { it.id }.distinct().size == rows.size)
        require(rows.all { row ->
            idPattern.matches(row.id) && idPattern.matches(row.revision) &&
                row.kind in setOf("question", "work", "problem") &&
                (row.open || row.state == "finished" || row.state == "dropped") &&
                (!row.amber || row.open && row.waitsOn == "person") &&
                row.problemRunIds.distinct().size == row.problemRunIds.size &&
                row.problemRunIds.all(idPattern::matches) && row.ageMillis >= 0 &&
                (row.question == null || row.question.questions.isNotEmpty())
        })
        require(counted.count { it.kind == "work" } == review.work)
        require(counted.count { it.kind == "question" } == review.questions)
        require(counted.count { it.kind == "problem" } == review.problems)
        require(counted.any { it.amber } == review.amber)
    }

    fun preview(text: String): BotThreadPreview = SidecarJson.decodeFromString(text)
}

/** DESIGN-UI size tiers. Fold by the authenticated review's position, never by a display name. */
internal data class BotThreadSection(val index: Int, val group: BotThreadGroup, val canFold: Boolean, val folded: Boolean)
internal data class BotThreadListing(val large: Boolean, val filtered: Boolean, val groups: List<BotThreadSection>)

internal fun BotThreadReview.listing(
    compact: Boolean,
    selected: Int? = null,
    query: String = "",
    expanded: Set<Int> = emptySet(),
): BotThreadListing {
    val count = groups.sumOf { it.rows.size }
    val large = count > 100
    val text = query.trim()
    val filtered = large && (selected != null || text.isNotEmpty())
    val sections = groups.mapIndexedNotNull { index, group ->
        if (filtered && selected != null && index != selected) return@mapIndexedNotNull null
        val matches = if (!filtered || group.name.contains(text, ignoreCase = true)) {
            group
        } else {
            group.copy(rows = group.rows.filter { row ->
                listOf(row.title, row.why, row.next, row.device, row.repository, row.branch, row.source, row.worktree)
                    .any { it.contains(text, ignoreCase = true) }
            })
        }
        if (matches.rows.isEmpty()) return@mapIndexedNotNull null
        val fold = !filtered && compact && count > 12 && group.kind != "waiting"
        BotThreadSection(index, matches, fold, fold && index !in expanded)
    }
    return BotThreadListing(large, filtered, sections)
}
