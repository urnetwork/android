package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Programs()'s JSON text in the app's types (ProgramsController): List's
 * sidecar.ProgramListView, and the status object sidecar.ProgramStatus that
 * a row carries and Subscribe sends. A field the sdk leaves out stays null,
 * never zero: the status is checked field by field when it is drawn
 * (programRowStatusInput).
 */
internal object ProgramsJson {
    /** List's filter: every part, each row with its program's status. */
    const val LIST_WITH_STATUS = """{"status":true}"""

    /** Subscribe's program id for every program. */
    const val EVERY_PROGRAM = ""

    // the list's sources (sidecar.ProgramListUnavailable): a failed one, as against one still unbuilt
    private const val SOURCE_UNAVAILABLE = "unavailable"

    @Serializable
    private data class Place(
        val kind: String? = null,
        val name: String? = null,
        val running: Int? = null,
    )

    @Serializable
    private data class Schedule(
        @SerialName("next_run") val nextRun: String? = null,
        val paused: Boolean? = null,
    )

    @Serializable
    private data class Row(
        val id: String? = null,
        val name: String? = null,
        val favorite: Boolean? = null,
        val kind: String? = null,
        val source: String? = null,
        val parent: String? = null,
        val trusted: Boolean? = null,
        @SerialName("template_origin") val templateOrigin: String? = null,
        @SerialName("problem_count") val problemCount: Int? = null,
        @SerialName("agents_running") val agentsRunning: Int? = null,
        @SerialName("agents_total") val agentsTotal: Int? = null,
        val places: List<Place>? = null,
        @SerialName("spend_today_nano_usd") val spendTodayNanoUsd: Long? = null,
        val schedule: Schedule? = null,
        val status: JsonElement? = null,
    )

    @Serializable
    private data class Unavailable(val source: String? = null, val reason: String? = null)

    @Serializable
    private data class External(
        val name: String? = null,
        val harness: String? = null,
        val model: String? = null,
        val running: Boolean? = null,
        val place: Place? = null,
    )

    @Serializable
    private data class View(
        val external: List<External>? = null,
        val running: List<Row>? = null,
        val scheduled: List<Row>? = null,
        val favorites: List<Row>? = null,
        val recent: List<Row>? = null,
        val all: List<Row>? = null,
        val unavailable: List<Unavailable>? = null,
    )

    /**
     * List's answer, or AddListener's change, with each program once in the
     * first section that holds it. [withStatus]: the list was asked for each
     * row's status, so a row without one had none read.
     */
    fun list(listJson: String, withStatus: Boolean): ProgramsList {
        val view = SidecarJson.decodeFromString<View>(listJson)
        val seen = mutableSetOf<String>()
        val statuses = mutableMapOf<String, ProgramStatusRead>()
        val sections = listOf(
            ProgramsSection.RUNNING to view.running,
            ProgramsSection.SCHEDULED to view.scheduled,
            ProgramsSection.FAVORITES to view.favorites,
            ProgramsSection.RECENT to view.recent,
            ProgramsSection.OTHER to view.all,
        ).mapNotNull { (section, rows) ->
            val taken = rows.orEmpty().mapNotNull { row ->
                val program = rowOf(row) ?: return@mapNotNull null
                if (!seen.add(program.programId)) return@mapNotNull null
                if (withStatus) {
                    statuses[program.programId] = row.status?.let { status(it) }
                        ?.takeIf { it.programId == program.programId }
                        ?.let { ProgramStatusRead.Known(it) }
                        ?: ProgramStatusRead.Unavailable
                }
                program
            }
            taken.takeIf { it.isNotEmpty() }?.let { ProgramsListSection(section, it) }
        }
        return ProgramsList(
            sections = sections,
            partial = view.unavailable.orEmpty().any { it.reason == SOURCE_UNAVAILABLE },
            statuses = statuses,
            external = view.external.orEmpty().mapNotNull { agent ->
                val name = agent.name?.takeIf { it.isNotBlank() && botSanitize(it) == it } ?: return@mapNotNull null
                ExternalAgent(
                    name, agent.harness?.let(::botSanitize), agent.model?.let(::botSanitize),
                    agent.running ?: return@mapNotNull null, agent.place?.let(::place),
                )
            }.distinctBy { it.name },
        )
    }

    /** Subscribe's status text; null where it names no program. */
    fun status(statusJson: String): ProgramStatusReport? =
        status(SidecarJson.parseToJsonElement(statusJson))

    fun status(element: JsonElement): ProgramStatusReport? {
        val status = element as? JsonObject ?: return null
        val programId = status.text("program")?.takeIf(::validId) ?: return null
        val run = status["run"]
        return ProgramStatusReport(
            programId = programId,
            version = status.intOf("v"),
            run = status.text("run")?.takeIf(::validId),
            // "run": null is the sdk's word that no run was seen; a run that is no id reads as left out
            runStated = run == JsonNull || status.text("run")?.let(::validId) == true,
            runsRunning = status.intOf("runs_running"),
            busy = status.text("busy"),
            lastActiveMillis = status.text("last_active")?.let(::millisOf),
            needsYou = status.intOf("needs_you"),
            progress = (status["progress"] as? JsonObject)?.let(::progress),
        )
    }

    fun progress(progress: JsonObject): ProgramStatusProgressReport = ProgramStatusProgressReport(
        kind = progress.text("kind"),
        goal = progress.text("goal")?.let(::botSanitize),
        done = progress.longOf("done"),
        failed = progress.longOf("failed"),
        skipped = progress.longOf("skipped"),
        open = progress.longOf("open"),
        total = progress.longOf("total"),
        fraction = (progress["fraction"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull,
        unit = progress.text("unit")?.let(::botSanitize),
        done24h = progress.longOf("done_24h"),
        timeLeftSeconds = progress.longOf("time_left_s"),
        ended = progress.text("ended"),
    )

    fun row(element: JsonElement): ProgramRow =
        requireNotNull(rowOf(SidecarJson.decodeFromJsonElement<Row>(element)))

    private fun rowOf(row: Row): ProgramRow? {
        val programId = row.id?.takeIf(::validId) ?: return null
        val name = row.name?.let(::botSanitize)?.takeIf { it.isNotBlank() } ?: return null
        val running = row.agentsRunning?.takeIf { it >= 0 } ?: return null
        val total = row.agentsTotal?.takeIf { it >= running } ?: return null
        val schedule = row.schedule
        return ProgramRow(
            programId = programId,
            name = name,
            favorite = row.favorite == true,
            kind = row.kind,
            source = (row.source ?: row.parent?.takeIf(::validId))?.let(::botSanitize),
            templateOrigin = row.templateOrigin?.takeIf { row.kind == "template" && it.isNotBlank() && botSanitize(it) == it },
            trusted = row.trusted == true,
            problemCount = row.problemCount?.coerceAtLeast(0) ?: 0,
            agentsRunning = running,
            agentsTotal = total,
            places = row.places.orEmpty().mapNotNull(::place),
            spendTodayNanoUsd = row.spendTodayNanoUsd?.takeIf { it >= 0 },
            // a schedule with no next run carries Go's zero time
            nextRunMillis = schedule?.nextRun?.let(::millisOf)?.takeIf { it > 0 },
            schedulePaused = schedule?.paused == true,
        )
    }

    private fun place(place: Place): ProgramPlace? {
        val kind = when (place.kind) {
            "this_device" -> ProgramPlaceKind.THIS_DEVICE
            "device" -> ProgramPlaceKind.DEVICE
            "enclave" -> ProgramPlaceKind.ENCLAVE
            else -> return null
        }
        val running = place.running?.takeIf { it > 0 } ?: return null
        return ProgramPlace(kind, place.name?.let(::botSanitize).orEmpty(), running)
    }

    // named apart from Java's keywords: kapt's stubs of this object are Java
    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.intOf(key: String): Int? = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

    private fun JsonObject.longOf(key: String): Long? = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull

    // a canonical id, never the zero one
    fun validId(value: String): Boolean = runCatching { UUID.fromString(value) }.getOrNull()?.let { id ->
        id.toString() == value && (id.mostSignificantBits != 0L || id.leastSignificantBits != 0L)
    } == true

    fun millisOf(time: String): Long? =
        runCatching { OffsetDateTime.parse(time).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(time).toEpochMilli() }.getOrNull()
}
