package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Release data shared by the gallery and its install review. */
@Serializable
internal class TemplateCard(
    val id: String,
    val version: String,
    val sha256: String,
    val name: String,
    val summary: String,
    val languages: List<String>,
    val installs: List<String>,
    val trigger: String,
    val task: String,
) {
    override fun toString() = "TemplateCard"
}

/** An installed version selected on T14. The same entry must still be current at install. */
internal class TemplateUpgrade(
    val programId: String,
    val entryId: String,
    val template: String,
    val repository: String,
    val version: String,
    val proposal: Boolean,
) {
    override fun toString() = "TemplateUpgrade"
}

/** No network, runner, service credential or tool command can be supplied by this request. */
@Serializable
internal data class TemplateSelection(
    val template: String,
    val repository: String,
    val trigger: String = "",
    val zone: String = "",
    val update: Boolean = false,
    @SerialName("entry_id") val entryId: String? = null,
    @SerialName("preview_sha256") val digest: String? = null,
) {
    override fun toString() = "TemplateSelection"
}

/** All before and after text remains private to the current review. */
@Serializable
internal class TemplateChange(
    val path: String,
    val action: String,
    val before: String = "",
    val after: String,
) {
    override fun toString() = "TemplateChange"
}

/** A detector-selected check from the signed release. */
@Serializable
internal class TemplateCheck(
    val tool: String,
    val language: String,
    val licence: String,
    val version: String,
    val command: List<String>,
    val reader: String,
    val config: List<String>? = null,
    val whole: Boolean,
    val seconds: Int,
    val holds: Boolean,
) {
    override fun toString() = "TemplateCheck"
}

/** The named runner, full plan and budgets are fixed by the SDK, never recalculated by the app. */
@Serializable
internal class TemplatePreview(
    val template: String,
    val name: String,
    val version: String,
    val sha256: String,
    val repository: String,
    val base: String,
    val languages: List<String>? = null,
    val unsupported: List<String>? = null,
    val checks: List<TemplateCheck>? = null,
    val files: List<TemplateChange>? = null,
    val changes: List<TemplateChange>? = null,
    val baseline: String,
    val instructions: String,
    val prefix: String,
    val trigger: String,
    val zone: String,
    val model: String,
    val task: String,
    @SerialName("run_nano_usd") val runNanoUsd: Long,
    @SerialName("month_nano_usd") val monthNanoUsd: Long,
    @SerialName("runner_id") val runnerId: String,
    val runner: String,
    @SerialName("create_price_nano_usd") val createPriceNanoUsd: Long = 0,
    val lockfiles: Map<String, String>? = null,
    val hosted: Boolean,
    val actions: Boolean,
    @SerialName("missing_pins") val missingPins: List<String>? = null,
    @SerialName("tool_pins") val pins: Map<String, String>? = null,
    @SerialName("can_install") val canInstall: Boolean,
    @SerialName("previous_entry_id") val previousEntry: String? = null,
    val previous: String? = null,
    val proposal: Boolean = false,
    @SerialName("preview_sha256") val digest: String,
) {
    override fun toString() = "TemplatePreview"
}

/** A pending result conveys no completed approval or pushed branch. */
@Serializable
internal class TemplateReceipt(
    val program: String,
    val schedule: String,
    val pending: String? = null,
    val branch: String? = null,
    val parked: Boolean,
    val draft: Boolean,
    val findings: Int,
) {
    override fun toString() = "TemplateReceipt"
}

/** The release list is offline. The host revalidates the committed digest on every install. */
internal object TemplateReview {
    private val hash = Regex("[0-9a-f]{64}")
    private val slug = Regex("[a-z][a-z0-9-]*")
    private val version = Regex("(0|[1-9][0-9]*)(\\.(0|[1-9][0-9]*))*")

    private fun digest(text: String): Boolean = hash.matches(text) && text.any { it != '0' }

    private fun plain(text: String): Boolean =
        text.isNotBlank() && text.trim() == text && text.none { it.isISOControl() } && botSanitize(text) == text

    private fun path(text: String): Boolean = plain(text) && text.none { it == ':' || it == '\\' } &&
        text.split('/').all { part ->
            part.isNotBlank() && part == part.trim() && !part.endsWith('.') && !part.equals(".git", true)
        }

    private fun id(value: String): Boolean = runCatching {
        val parsed = UUID.fromString(value)
        parsed.toString() == value && parsed != UUID(0, 0)
    }.getOrDefault(false)

    fun cards(json: String): List<TemplateCard> {
        val rows = SidecarJson.decodeFromString<List<TemplateCard>>(json)
        require(rows.map { it.id }.distinct().size == rows.size)
        for (row in rows) {
            require(slug.matches(row.id) && version.matches(row.version) && digest(row.sha256))
            require(listOf(row.name, row.summary, row.trigger, row.task).all(::plain))
            require(row.languages.isNotEmpty() && row.installs.isNotEmpty())
            require((row.languages + row.installs).all(::plain))
        }
        return rows
    }

    fun request(selection: TemplateSelection): String {
        require(slug.matches(selection.template) && path(selection.repository))
        require(selection.update == (selection.entryId != null))
        require(selection.trigger.isEmpty() || plain(selection.trigger))
        require(selection.zone.isEmpty() || plain(selection.zone))
        selection.entryId?.let { require(id(it)) }
        selection.digest?.let { require(digest(it)) }
        return SidecarJson.encodeToString(selection)
    }

    fun preview(
        json: String,
        card: TemplateCard,
        selection: TemplateSelection,
        upgrade: TemplateUpgrade?,
    ): TemplatePreview {
        request(selection)
        require(selection.digest == null)
        val result = SidecarJson.decodeFromString<TemplatePreview>(json)
        require(card.id == selection.template && result.template == card.id && result.version == card.version)
        require(result.sha256 == card.sha256 && result.name == card.name && result.task == card.task)
        require(result.repository == selection.repository && result.prefix == "ur/" + card.id + "/")
        require(result.previousEntry == selection.entryId && selection.update == (upgrade != null))
        require(result.proposal == (upgrade?.proposal == true))
        if (upgrade != null) {
            require(id(upgrade.programId) && id(upgrade.entryId) && upgrade.entryId == result.previousEntry)
            require(upgrade.template == card.id && upgrade.repository == result.repository)
            require(upgrade.version == result.version && result.previous != null && version.matches(result.previous))
        } else {
            require(result.previous == null && selection.entryId == null)
        }
        require(selection.trigger.isEmpty() || result.trigger == selection.trigger)
        require(selection.zone.isEmpty() || result.zone == selection.zone)
        require(digest(result.digest) && path(result.baseline) && plain(result.base))
        require(result.runNanoUsd > 0 && result.monthNanoUsd >= result.runNanoUsd)
        require(result.instructions.isNotBlank() && botSanitize(result.instructions) == result.instructions)
        require(plain(result.zone) && plain(result.trigger) && result.createPriceNanoUsd >= 0)
        require(result.baseline == ".ur/" + card.id + "/baseline.json")
        require(result.lockfiles.orEmpty().all { (name, pin) ->
            name in setOf("go.sum", "package-lock.json") && digest(pin)
        })
        require(!result.actions || result.hosted)
        require(result.files.orEmpty().all { file ->
            path(file.path) && file.path != result.baseline && file.action in setOf("adopt", "new", "merge", "beside") &&
                (file.action != "adopt" || file.before == file.after)
        })
        require(result.changes.orEmpty().all { file ->
            upgrade != null && path(file.path) &&
                (file.action == "update" || file.action == "baseline" && file.path == result.baseline && digest(file.before))
        })
        for (files in listOf(result.changes.orEmpty(), result.files.orEmpty())) {
            require(files.map { it.path.lowercase() }.distinct().size == files.size)
            require(files.all { botSanitize(it.before) == it.before && botSanitize(it.after) == it.after })
        }
        require((result.languages.orEmpty() + result.unsupported.orEmpty() + result.missingPins.orEmpty()).all(::plain))
        val required = result.checks.orEmpty().map { it.tool + "@" + it.version }.toSet()
        val pins = result.pins.orEmpty()
        val missing = result.missingPins.orEmpty().toSet()
        require(pins.keys + missing == required && pins.keys.intersect(missing).isEmpty())
        require(pins.values.all(::digest))
        for (check in result.checks.orEmpty()) {
            require(listOf(check.tool, check.version, check.language, check.licence, check.reader).all(::plain))
            require(check.command.isNotEmpty() && check.command.all(::plain) && check.seconds > 0)
            require(check.config.orEmpty().all(::path))
            require(check.tool in card.installs && check.language in card.languages)
        }
        if (result.canInstall) {
            require(!result.proposal && result.missingPins.isNullOrEmpty())
            require(id(result.runnerId) && plain(result.runner) && plain(result.model))
            require(!result.checks.isNullOrEmpty())
            val root = ".ur/" + card.id + "/"
            require(result.files.orEmpty().any { file ->
                file.path == root + "manifest.json" ||
                    file.action == "beside" && file.path == root + "proposals/" + root + "manifest.json"
            })
        }
        return result
    }

    fun receipt(json: String, preview: TemplatePreview, upgrade: TemplateUpgrade?): TemplateReceipt {
        val result = SidecarJson.decodeFromString<TemplateReceipt>(json)
        require(id(result.program) && id(result.schedule))
        if (upgrade != null) require(result.program == upgrade.programId)
        require(preview.canInstall && result.findings >= 0)
        if (result.pending != null) {
            require(id(result.pending) && result.branch == null && !result.draft && !result.parked && result.findings == 0)
        } else {
            val suffix = if (upgrade == null) "install" else "update"
            require(result.branch == preview.prefix + suffix)
            require(!preview.hosted || upgrade == null || result.parked)
            require(result.draft == (preview.hosted && !result.parked))
        }
        return result
    }
}
