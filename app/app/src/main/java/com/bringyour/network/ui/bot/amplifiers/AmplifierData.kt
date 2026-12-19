package com.bringyour.network.ui.bot.amplifiers

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotDeadlineCard
import com.bringyour.network.ui.bot.BotHarnessAgent
import com.bringyour.network.ui.bot.models.ModelPickerProgram
import com.bringyour.network.ui.bot.models.PickerListing
import com.bringyour.network.ui.bot.models.PickerRow
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

private fun validId(value: String): Boolean = runCatching { UUID.fromString(value) }.getOrNull()?.let {
    it.toString() == value && (it.mostSignificantBits != 0L || it.leastSignificantBits != 0L)
} == true

/** Read the private vault, including provenance. Only a preference can be edited. */
@Serializable
internal data class MemoryEntry(
    val id: String,
    val run: String,
    val kind: String,
    val text: String,
    val source: String = "",
    val why: String = "",
    val how: String = "",
) {
    override fun toString() = "MemoryEntry"
}

@Serializable
internal data class MemoryPage(
    val vault: String,
    val version: Long,
    val disabled: Boolean,
    val entries: List<MemoryEntry>? = null,
) {
    override fun toString() = "MemoryPage"

    fun request(change: MemoryChange): String = buildJsonObject {
        require(validId(vault) && version >= 0)
        put("vault", vault)
        put("version", version)
        when (change) {
            is MemoryChange.Toggle -> {
                require(change.enable == disabled)
                put("disable", !change.enable)
            }
            MemoryChange.EraseAll -> {
                require(!entries.isNullOrEmpty())
                put("remove_all", true)
            }
            is MemoryChange.Entry -> {
                val note = entries.orEmpty().single { it.id == change.note.id }
                require(note == change.note)
                put("entry", note.id)
                change.edit?.let { text ->
                    require(note.kind == "preference" && text.isNotBlank() && text != note.text)
                    put("text", text)
                }
            }
        }
    }.toString()

    companion object {
        fun read(json: String) = SidecarJson.decodeFromString<MemoryPage>(json).also { page ->
            require(validId(page.vault) && page.version >= 0)
            val items = page.entries.orEmpty()
            require(items.distinctBy { it.id }.size == items.size)
            require(items.all { validId(it.id) && validId(it.run) && it.kind in setOf("success", "repair", "preference") })
        }
    }
}

internal sealed interface MemoryChange {
    class Toggle(val enable: Boolean) : MemoryChange
    class Entry(val note: MemoryEntry, val edit: String? = null) : MemoryChange
    data object EraseAll : MemoryChange
}

@Serializable
internal data class MentorChoices(val default: String = "", val agents: Map<String, String> = emptyMap()) {
    override fun toString() = "MentorChoices"
    fun choice(agent: String) = if (agent.isEmpty()) default else agents[agent].orEmpty()
}

/** The entry agent's saved program pick. Only a newly reviewed catalog row can change it. */
internal class ProgramModels private constructor(
    val worker: String,
    val mentor: String? = null,
    val fallback: String? = null,
) {
    companion object {
        fun read(id: String): ProgramModels? {
            if (id.isEmpty() || id.any(Char::isWhitespace)) return null
            val worker = id.substringBefore('+')
            if (worker == id) return ProgramModels(worker)
            val pair = id.substringAfter('+')
            val other = pair.substringAfter(':', "")
            if (worker.isEmpty() || other.isEmpty() || worker == other || '+' in pair) return null
            return when (pair.substringBefore(':')) {
                "mentor" -> ProgramModels(worker, mentor = other)
                "fallback" -> ProgramModels(worker, fallback = other)
                else -> null
            }
        }
    }
}

/** One entry agent of one reviewed program version. A new page always needs a new decision. */
internal class ProgramAttempts private constructor(
    val name: String,
    val entry: String,
    val pick: ModelPickerProgram,
    val parallel: Boolean,
    private val trusted: Boolean,
    private val favorite: Boolean,
) {
    val requestedParallel get() = !parallel

    private fun sameProgram(other: ProgramAttempts) =
        name == other.name && entry == other.entry && trusted == other.trusted && favorite == other.favorite &&
            other.pick.copy(version = pick.version) == pick

    // Enabling parallel attempts clears single_attempt.
    fun <T> confirm(
        programId: String,
        verified: () -> Boolean,
        read: (String) -> T,
        setting: (T) -> ProgramAttempts?,
        write: (String, String, Boolean, Boolean) -> Unit,
    ): T {
        require(programId == pick.programId)
        check(verified())
        val before = checkNotNull(setting(read(programId)))
        check(sameProgram(before) && before.pick.version == pick.version && before.parallel == parallel)
        check(verified())
        write(programId, pick.version, !requestedParallel, true)
        check(verified())
        val result = read(programId)
        val after = checkNotNull(setting(result))
        check(sameProgram(after) && after.pick.version != pick.version && after.parallel == requestedParallel)
        check(verified())
        return result
    }

    companion object {
        fun forOwner(
            owner: Boolean,
            name: String?,
            entry: String?,
            pick: ModelPickerProgram?,
            singleAttempt: Boolean?,
            trusted: Boolean?,
            favorite: Boolean?,
        ): ProgramAttempts? {
            if (!owner || pick == null || singleAttempt == null || name.isNullOrBlank() || entry.isNullOrBlank()) return null
            if (trusted == null || favorite == null) return null
            if (!validId(pick.programId) || !validId(pick.version) || ProgramModels.read(pick.id) == null) return null
            return ProgramAttempts(name, entry, pick, !singleAttempt, trusted, favorite)
        }
    }
}

/** A single model or a declared, enabled combination. Never infer consent from a model name. */
internal fun PickerRow.pair(listing: PickerListing): PickerRow? {
    val original = worker ?: return null
    if (!signed || !enabled || mentor != null) return null
    val combination = suggestion?.combination ?: return null
    val models = ProgramModels.read(combination) ?: return null
    val mentorName = models.mentor ?: return null
    if (models.worker != id) return null
    return listing.row(combination)?.takeIf { row ->
        val other = row.mentor ?: return@takeIf false
        row.signed && row.enabled && row.worker?.name == original.name &&
            other.name.isNotBlank() && other.name != original.name &&
            (mentorName == other.name || mentorName in other.names.orEmpty())
    }
}

internal fun PickerRow.testsFor(pair: PickerRow): String? = suggestion?.tests?.takeIf {
    it.isNotBlank() && suggestion.combination == pair.id && ProgramModels.read(pair.id)?.mentor != null &&
        !pair.tag.projected &&
        !pair.tag.disabled && pair.enabled && pair.signed && pair.tag.measured.isNotBlank() &&
        !tag.projected && tag.measured.isNotBlank() && tag.source == pair.tag.source
}

internal class MentorChoice(val agent: String, val model: String, val acknowledge: Boolean)

/** This private decision is consumed by the next NewAgent only. It never rewrites an existing run. */
internal data class NewAgentChoices(val parallel: Boolean = true, val fallback: String = "") {
    override fun toString() = "NewAgentChoices"
}

@Serializable
internal data class Attempt(val index: Int, val status: String, @SerialName("nano_usd") val cost: Long)

/** Meter counters are cumulative. A later snapshot replaces the earlier one. */
@Serializable
internal data class AmplifierMeter(
    val mentorConsults: Int = 0,
    val mentorNanoUsd: Long = 0,
    val attempt: Int = 0,
) {
    companion object {
        fun read(raw: JsonObject?): AmplifierMeter? {
            if (raw == null) return null
            return runCatching { SidecarJson.decodeFromJsonElement<AmplifierMeter>(raw) }.getOrNull()?.takeIf {
                it.mentorConsults >= 0 && it.mentorNanoUsd >= 0 && it.attempt >= 0 &&
                    (it.mentorConsults > 0 || it.attempt > 1)
            }
        }
    }
}

@Serializable
internal data class LeftOpen(
    val id: String,
    val kind: String,
    val title: String,
    val next: String = "",
    val why: String = "",
    val untrusted: Boolean = false,
    val unverified: Boolean = false,
) {
    override fun toString() = "LeftOpen"
    val canPreview get() = kind == "work" && !unverified && id.matches(Regex("[0-9a-f]{32}"))
}

@Serializable
internal data class RunCheck(
    val check: String,
    val checkDetail: String = "",
    val attempts: List<Attempt> = emptyList(),
    val leftOpen: List<LeftOpen> = emptyList(),
    val remembered: List<MemoryEntry> = emptyList(),
    @kotlinx.serialization.Transient val lastAttempt: Int = 0,
) {
    override fun toString() = "RunCheck"
    val retry get() = check == "failed" && (lastAttempt >= 3 || attempts.count { it.status == "failed" } >= 3)

    companion object {
        fun read(event: JsonObject): RunCheck? = runCatching {
            SidecarJson.decodeFromJsonElement<RunCheck>(event).also { result ->
                require(result.check in setOf("passed", "failed", "none"))
                require(result.attempts.all { it.index > 0 && it.cost >= 0 })
                require(result.attempts.distinctBy { it.index }.size == result.attempts.size)
                require(result.leftOpen.distinctBy { it.id }.size == result.leftOpen.size)
            }
        }.getOrNull()

        fun firstPass(card: BotDeadlineCard): RunCheck? {
            val ready = card.ready ?: return null
            val result = card.results.singleOrNull {
                it.index == 0L && it.stage == "delivered" && it.delivered == ready
            } ?: return null
            return RunCheck(result.check, result.detail)
        }
    }
}

internal data class AmplifierScope(
    val agent: String = "",
    val worker: String = "",
    val task: String = "",
    val memoryOnly: Boolean = false,
    val sessionAgent: String? = null,
) {
    override fun toString() = "AmplifierScope"

    fun currentAgent(rows: List<BotHarnessAgent>): BotHarnessAgent? {
        if (agent.isBlank()) return null
        val row = rows.singleOrNull { it.name == agent || it.agent == sessionAgent } ?: return null
        return row.takeIf {
            it.name == agent && it.model == worker && (sessionAgent == null || it.agent == sessionAgent)
        }
    }

    companion object {
        /** An empty agent selects the member default. A selected session must first resolve its own name. */
        fun forRun(id: String?, name: String?, worker: String, task: String): AmplifierScope? {
            if (id == null) return if (name == null) AmplifierScope(worker = worker, task = task) else null
            if (id.isBlank() || name.isNullOrBlank()) return null
            return AmplifierScope(name, worker, task, sessionAgent = id)
        }
    }
}

internal class AmplifierPage(
    val scope: AmplifierScope,
    val memory: MemoryPage?,
    val mentors: MentorChoices?,
    val listing: PickerListing?,
    val deadline: BotDeadlineCard?,
    val current: () -> Boolean,
) {
    val worker = listing?.singleModels()?.rows?.singleOrNull { it.id == scope.worker && it.enabled && it.signed }
    val configured = mentors?.choice(scope.agent)?.takeUnless { it.isBlank() || it == "none" }
    val recommended = worker?.let { it.pair(requireNotNull(listing)) }

    fun candidate(name: String): PickerRow? = listing?.singleModels()?.rows?.singleOrNull {
        it.id == name && it.signed && it.enabled && it.worker?.name != worker?.worker?.name
    }

    fun check(choice: MentorChoice) {
        require(scope.agent == choice.agent && mentors != null)
        if (choice.model == "none") {
            require(!choice.acknowledge)
            return
        }
        val selected = requireNotNull(candidate(choice.model))
        val target = requireNotNull(selected.worker)
        if (scope.agent.isEmpty()) {
            require(!choice.acknowledge)
        } else {
            val label = requireNotNull(worker?.worker).label
            require(label.isNotBlank() && target.label.isNotBlank())
            require(choice.acknowledge == (label != target.label))
        }
    }
}
