package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

/** Cards are release data. No card, URL or archive is a command. */
@Serializable
internal class SkillCard(
    val skill: SkillPin,
    @SerialName("price_per_hour") val price: Long,
) {
    override fun toString() = "SkillCard"
}

@Serializable
internal class SkillPin(
    val name: String,
    val repo: String,
    val category: String,
    val commit: String,
    @SerialName("tree_sha256") val tree: String,
    val date: String,
    val summary: String,
    val detail: String,
    val commands: Map<String, String>,
    val folders: List<SkillFolder>,
    val harness: String,
    val sites: List<String>,
) {
    override fun toString() = "SkillPin"
}

@Serializable
internal class SkillFolder(
    val path: String,
    val licence: String,
    val attribution: String,
    val notice: String = "",
)

@Serializable
internal class SkillOffer(
    val provider: String,
    val label: String,
    @SerialName("price_per_hour") val price: Long,
)

@Serializable
internal class SkillReference(
    val name: String,
    val task: String,
    val values: SkillValues,
    val enclave: String = "",
    val snapshot: String = "",
    val removed: Boolean = false,
) {
    override fun toString() = "SkillReference"
}

@Serializable
internal class SkillValues(
    val source: String,
    val ref: String = "",
    val commit: String,
    @SerialName("tree_sha256") val tree: String,
    val formats: List<String>,
    val harness: String,
    val model: String,
    val size: String,
    @SerialName("setup_hosts") val setupHosts: List<String> = emptyList(),
    val egress: String,
    @SerialName("runtime_hosts") val runtimeHosts: List<String> = emptyList(),
    val env: List<SkillSetting> = emptyList(),
    val repo: String,
    val on: List<String> = emptyList(),
    val off: List<String> = emptyList(),
    @SerialName("idle_stop") val idleMinutes: Int,
    @SerialName("budget_month") val budget: Long,
    val featured: SkillFeatured? = null,
    val licences: List<SkillLicence> = emptyList(),
    @SerialName("update_of") val previous: String = "",
) {
    override fun toString() = "SkillValues"
}

@Serializable
internal class SkillFeatured(val name: String, val release: String, val sha256: String)

@Serializable
internal class SkillLicence(val path: String, val spdx: String = "")

@Serializable
internal class SkillSetting(val name: String, val value: String = "") {
    override fun toString() = "SkillSetting"
}

@Serializable
internal class SkillItem(
    val path: String,
    val kind: String,
    val name: String,
    val folder: String,
    val enabled: Boolean,
    val blocked: Boolean,
    val reason: String = "",
)

@Serializable
internal class SkillReview(
    val offer: SkillOffer,
    val reference: SkillReference,
    val items: List<SkillItem>? = null,
    @SerialName("setup_host_reasons") val reasons: Map<String, String>? = null,
    val notices: List<String>? = null,
) {
    override fun toString() = "SkillReview"
}

@Serializable
internal class SkillProgress(
    val phase: String,
    @SerialName("month_spent_nano_usd") val spent: Long,
    val reference: SkillReference? = null,
) {
    override fun toString() = "SkillProgress"
}

@Serializable
internal class SkillUpdate(
    val before: SkillReference,
    val after: SkillReview,
    val commits: List<SkillCommit>? = null,
    val files: List<SkillFileChange>? = null,
    val licences: List<SkillLicenceChange>? = null,
    @SerialName("needs_licence_review") val needsLicence: Boolean,
    val digest: String,
    val file: SkillComparison? = null,
) {
    override fun toString() = "SkillUpdate"
}

@Serializable
internal class SkillCommit(val commit: String, val date: String, val author: String, val message: String)

@Serializable
internal class SkillFileChange(val path: String, val area: String, val before: String = "", val after: String = "")

@Serializable
internal class SkillComparison(val path: String, val before: String? = null, val after: String? = null, val binary: Boolean) {
    override fun toString() = "SkillComparison"
}

@Serializable
internal class SkillLicenceChange(val folder: String, val before: String = "", val after: String = "")

@Serializable
internal class SkillWarning(val withdrawal: SkillWithdrawal, val commit: String, val digest: String)

@Serializable
internal class SkillWithdrawal(
    val name: String,
    val commits: List<String>,
    val code: String,
    val reason: String,
    val advice: String,
    val date: String,
)

@Serializable
internal class SkillRemoval(val name: String, val commit: String, val enclave: String, val digest: String)

/** Preserve the complete native reference, including values unknown to this app. */
internal class SkillPreview(val data: SkillReview, private val wire: JsonObject) {
    fun confirmation(): String = buildJsonObject {
        put("reference", wire.getValue("reference"))
        put("offer", wire.getValue("offer"))
    }.toString()

    override fun toString() = "SkillPreview"
}

internal object SkillReplies {
    val categories = listOf("Engineering", "Apps and media", "Documents and data", "Business and writing", "Infrastructure and security")
    private val digest = Regex("[a-f0-9]{64}")
    private val git = Regex("[a-f0-9]{40}")
    private val named = Regex("[a-z0-9][a-z0-9-]*")

    fun identity(text: String): String {
        require(text.isNotBlank() && text == botSanitize(text) && text.none { it.isISOControl() })
        return text
    }

    fun verifiedDigest(value: String) {
        require(digest.matches(value) && value.any { it != '0' })
    }

    fun cards(json: String): List<SkillCard> {
        val rows = SidecarJson.decodeFromString<List<SkillCard>>(json)
        require(rows.size <= 20 && rows.distinctBy { it.skill.name }.size == rows.size)
        rows.forEach { row ->
            val pin = row.skill
            require(named.matches(pin.name) && pin.category in categories && git.matches(pin.commit) && row.price > 0)
            verifiedDigest(pin.tree)
            listOf(pin.repo, pin.date, pin.summary, pin.detail, pin.harness).forEach(::identity)
            require(pin.commands.isNotEmpty() && pin.folders.isNotEmpty())
        }
        return rows.sortedBy { categories.indexOf(it.skill.category) }
    }

    private fun checkReference(ref: SkillReference, installed: Boolean) {
        require(!ref.removed && ref.task == "build")
        require(if (installed) ref.enclave.isNotBlank() && ref.snapshot.isNotBlank() else ref.enclave.isEmpty() && ref.snapshot.isEmpty())
        val v = ref.values
        listOf(ref.name, v.source, v.commit, v.harness, v.model, v.size, v.repo, v.egress).forEach(::identity)
        require(v.source.startsWith("https://") && v.budget > 0 && v.idleMinutes > 0 && v.formats.isNotEmpty())
        require(v.on.intersect(v.off.toSet()).isEmpty())
        require(java.util.Base64.getDecoder().decode(v.tree).size == 32)
        v.featured?.let { require(it.name == ref.name && it.release.isNotBlank() && it.sha256.isNotBlank()) }
    }

    private fun review(data: SkillReview) {
        checkReference(data.reference, false)
        identity(data.offer.provider)
        identity(data.offer.label)
        require(data.offer.price > 0 && data.items.orEmpty().none { it.enabled && it.blocked })
    }

    fun preview(json: String, card: SkillCard?): SkillPreview {
        val wire = SidecarJson.parseToJsonElement(json).jsonObject
        val data = SidecarJson.decodeFromJsonElement<SkillReview>(wire)
        review(data)
        val ref = data.reference
        val v = ref.values
        require(v.previous.isEmpty())
        if (card == null) {
            require(v.featured == null)
        } else {
            val pin = card.skill
            require(ref.name == pin.name && v.featured?.name == pin.name && v.harness == pin.harness)
            require(v.source == "https://github.com/" + pin.repo && v.commit == pin.commit && data.offer.price == card.price)
            val actual = java.util.Base64.getDecoder().decode(v.tree)
            val expected = pin.tree.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            require(actual.contentEquals(expected))
        }
        return SkillPreview(data, wire)
    }

    fun progress(json: String): SkillProgress = SidecarJson.decodeFromString<SkillProgress>(json).also {
        require(it.spent >= 0 && it.phase.isNotBlank())
        if (it.phase == "ready") checkReference(checkNotNull(it.reference), true)
    }

    fun installed(json: String): List<SkillProgress> {
        val rows = SidecarJson.decodeFromString<List<SkillProgress>?>(json).orEmpty()
        require(rows.distinctBy { it.reference?.name }.size == rows.size)
        rows.forEach {
            checkReference(checkNotNull(it.reference), true)
            require(it.spent >= 0 && it.phase.isNotBlank())
        }
        return rows
    }

    fun update(json: String, current: SkillReference, path: String? = null): SkillUpdate {
        val data = SidecarJson.decodeFromString<SkillUpdate>(json)
        checkReference(data.before, true)
        review(data.after)
        val next = data.after.reference
        require(same(current, data.before) && next.name == current.name && next.values.source == current.values.source)
        require(next.values.previous == current.values.commit && next.values.commit != current.values.commit)
        require(data.needsLicence == (current.values.featured == null && !data.licences.isNullOrEmpty()))
        require(data.file?.path == path && data.files.orEmpty().distinctBy { it.path }.size == data.files.orEmpty().size)
        verifiedDigest(data.digest)
        return data
    }

    fun same(a: SkillReference, b: SkillReference): Boolean =
        a.name == b.name && a.enclave == b.enclave && a.snapshot == b.snapshot &&
            a.values.source == b.values.source && a.values.commit == b.values.commit && a.values.tree == b.values.tree
}
