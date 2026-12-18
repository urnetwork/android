package com.bringyour.network.ui.bot.intent

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotWorkPair
import com.bringyour.network.ui.bot.botSanitize
import java.text.Normalizer
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject

@Serializable
internal data class Option(val label: String, val description: String, val preview: String = "")

@Serializable
internal data class Question(
    val question: String,
    val header: String,
    val options: List<Option>,
    @SerialName("multi_select") val multiple: Boolean = false,
    val recommended: Int? = null,
) {
    val order: List<Int> get() = options.indices.sortedBy { it != recommended }

    fun valid(): Boolean {
        if (question.isBlank() || header.isBlank() || options.size !in 2..4) return false
        if (recommended != null && recommended !in options.indices) return false
        val labels = mutableSetOf("approve", "other")
        return options.all { option ->
            val label = Normalizer.normalize(option.label, Normalizer.Form.NFKC)
                .replace(Regex("[\\p{Cf}\\uFE00-\\uFE0F]"), "")
                .trim { !it.isLetterOrDigit() }.lowercase()
            label.isNotBlank() && labels.add(label) && option.description.isNotBlank() &&
                botSanitize(option.label) == option.label && option.label.none(Char::isISOControl)
        }
    }
}

@Serializable
internal data class RunQuestion(
    val id: String,
    val agent: String,
    val run: String,
    val questions: List<Question>,
    val working: Boolean = false,
    val tainted: Boolean,
    val attended: Boolean,
    @SerialName("asked_at") val askedAt: String,
    val deadline: String? = null,
) {
    val pair: BotWorkPair get() = BotWorkPair(agent, run)
    val direct: Boolean get() = questions.size == 1 && !questions.single().multiple

    fun valid(expected: BotWorkPair): Boolean = pair == expected && pair.valid() && BotWorkPair(agent, id).valid() &&
        questions.size in 1..4 && questions.all { it.valid() } && runCatching {
            Instant.parse(askedAt)
            deadline?.let { Instant.parse(it) }
        }.isSuccess

    fun response(answers: List<Answer>): String? {
        if (answers.size != questions.size) return null
        for ((index, answer) in answers.withIndex()) {
            val source = questions[index]
            if (answer.question != index) return null
            val other = answer.other
            if (other != null) {
                if (other.isBlank() || other.toByteArray().size > 2 * 1024 || answer.choices.isNotEmpty()) return null
            } else {
                if (answer.choices.isEmpty() || !source.multiple && answer.choices.size != 1) return null
                if (answer.choices.distinct().size != answer.choices.size || answer.choices.any { it !in source.options.indices }) return null
            }
        }
        return SidecarJson.encodeToString(Response(id, answers))
    }

    companion object {
        fun pending(pair: BotWorkPair, raw: String): List<RunQuestion> {
            val rows = SidecarJson.decodeFromString<List<RunQuestion>>(raw)
            require(rows.all { it.valid(pair) } && rows.distinctBy { it.id }.size == rows.size)
            return rows
        }
    }
}

@Serializable
internal data class Answer(val question: Int, val choices: List<Int> = emptyList(), val other: String? = null)

@Serializable
private data class Response(val id: String, val answers: List<Answer>)

@Serializable
internal data class QuestionResolution(
    val id: String,
    val agent: String,
    val run: String,
    val source: String,
    val answers: List<Answer> = emptyList(),
    val why: String = "",
) {
    fun matches(card: RunQuestion): Boolean = card.id == id && agent == card.agent && run == card.run

    fun words(card: RunQuestion): List<String> = if (matches(card)) {
        answers.mapNotNull { answer ->
            val q = card.questions.getOrNull(answer.question) ?: return@mapNotNull null
            val text = answer.other ?: answer.choices.mapNotNull { q.options.getOrNull(it)?.label }.joinToString()
            text.takeIf { it.isNotBlank() }?.let { botSanitize(q.header) + " · " + botSanitize(it) }
        }
    } else emptyList()
}

/** Only the authenticated broker's nested event can invalidate a pending read. */
internal data class QuestionSignal(val pair: BotWorkPair, val request: RunQuestion?, val result: QuestionResolution?, val enclave: String?) {
    companion object {
        fun read(agent: String, request: JsonObject?, answer: JsonObject?, enclave: String?): QuestionSignal? = runCatching {
            require((request == null) != (answer == null))
            val row = request?.let { SidecarJson.decodeFromString<RunQuestion>(it.toString()) }
            val result = answer?.let { SidecarJson.decodeFromString<QuestionResolution>(it.toString()) }
            val pair = BotWorkPair(agent, row?.run ?: requireNotNull(result).run)
            require(pair.valid())
            if (row != null) require(row.valid(pair))
            if (result != null) {
                require(result.agent == agent && BotWorkPair(agent, result.id).valid())
                require(result.source in setOf("person", "unattended", "withdrawn", "timeout", "canceled"))
            }
            QuestionSignal(pair, row, result, enclave?.takeIf { it.isNotBlank() })
        }.getOrNull()
    }
}

/** Owned by the admitted Work source and released with it. */
internal interface QuestionSource {
    fun current(): Boolean
    fun release()
    fun pending(done: (List<RunQuestion>?) -> Unit)
    fun answer(card: RunQuestion, response: String, done: (Boolean) -> Unit)
}

internal data class QuestionRow(
    val card: RunQuestion,
    val enclave: String? = null,
    val resolution: QuestionResolution? = null,
    val sending: Boolean = false,
    val failed: Boolean = false,
    val pending: Boolean = false,
)

/** The current native pending list alone enables a choice. An event may retire it before a read completes. */
internal class RunQuestions(
    private val pair: BotWorkPair,
    private val source: QuestionSource,
    private val post: (() -> Unit) -> Unit,
    private val changed: () -> Unit,
) {
    private var closed = false
    private var revision = 0L
    private val known = linkedMapOf<String, QuestionRow>()
    private val settled = mutableSetOf<String>()
    private fun current() = !closed && source.current()

    fun visible(): List<QuestionRow> = if (current()) {
        known.values.filter { it.pending || it.resolution != null || it.sending }
    } else emptyList()

    fun close() {
        closed = true
        source.release()
        known.clear()
        settled.clear()
    }

    fun update(event: QuestionSignal) {
        if (event.pair != pair || !current()) return
        val result = event.result
        if (result != null) {
            settled.add(result.id)
            known[result.id]?.let { row ->
                if (result.matches(row.card)) {
                    known[result.id] = row.copy(resolution = result, pending = false, sending = false, failed = false)
                }
            }
        }
        event.request?.takeIf { it.id !in settled }?.let { row ->
            val prior = known[row.id]
            if (prior == null) known[row.id] = QuestionRow(row, event.enclave)
            else if (prior.card == row && event.enclave != null) known[row.id] = prior.copy(enclave = event.enclave)
        }
        refresh()
    }

    fun refresh() {
        if (!current()) return
        val version = ++revision
        source.pending { reply ->
            post {
                if (!current() || revision != version) return@post
                val offered = reply.orEmpty().filter { it.valid(pair) && it.id !in settled }.associateBy { it.id }
                for ((id, row) in known.toMap()) {
                    if (row.pending && offered[id] != row.card) known[id] = row.copy(pending = false)
                }
                for ((id, card) in offered) {
                    val prior = known[id] ?: QuestionRow(card)
                    if (prior.card == card) known[id] = prior.copy(pending = true)
                }
                changed()
            }
        }
    }

    fun send(row: QuestionRow, answers: List<Answer>) {
        val id = row.card.id
        if (!current() || known[id] != row || row.sending || !row.pending || id in settled) return
        val response = row.card.response(answers) ?: return
        known[id] = row.copy(sending = true, failed = false)
        changed()
        source.answer(row.card, response) { accepted ->
            post {
                if (!current() || id in settled) return@post
                // Retain the immutable question for its answer event. A receipt alone contains no choice.
                if (accepted) settled.add(id)
                known[id] = row.copy(sending = false, pending = false, failed = !accepted)
                changed()
                refresh()
            }
        }
    }
}
