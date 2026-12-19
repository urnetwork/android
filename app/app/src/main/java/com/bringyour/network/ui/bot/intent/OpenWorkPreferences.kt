package com.bringyour.network.ui.bot.intent

import com.bringyour.network.sidecar.SidecarJson
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
internal data class Weekly(val day: Int, val hour: Int, val minute: Int) {
    val valid get() = day in 0..6 && hour in 0..23 && minute in 0..59
}

@Serializable
internal data class FinishPolicy(
    val repository: String,
    val target: String,
    val remote: String,
    val destination: String,
    val practice: String,
    val standing: Boolean,
) {
    override fun toString() = "FinishPolicy"

    fun valid() = practice in listOf("merge", "pull_request") &&
        listOf(repository, target, remote, destination).all { it.isNotBlank() && it.none(Char::isISOControl) }
}

internal data class Digest(val weekly: Weekly?)

internal data class OpenWorkPreferences(
    val digest: Digest?,
    val policies: List<FinishPolicy>?,
    val folders: List<String>?,
    val coverage: Map<String, FolderCoverage> = emptyMap(),
) {
    override fun toString() = "OpenWorkPreferences"

    companion object {
        fun readDigest(json: String): Digest {
            val review = SidecarJson.decodeFromString<JsonObject>(json)
            val weekly = review["weekly"] ?: return Digest(null)
            require(weekly is JsonObject && weekly.keys == setOf("day", "hour", "minute"))
            return Digest(SidecarJson.decodeFromJsonElement<Weekly>(weekly).also { require(it.valid) })
        }

        fun readPolicies(json: String): List<FinishPolicy> {
            val rows = SidecarJson.decodeFromString<List<JsonObject>>(json)
            return rows.map { row ->
                require(row.keys == setOf("repository", "target", "remote", "destination", "practice", "standing"))
                SidecarJson.decodeFromJsonElement<FinishPolicy>(row).also { require(it.valid()) }
            }.also { require(it.distinct().size == it.size) }
        }

        fun readFolders(json: String): List<String> =
            SidecarJson.decodeFromString<List<String>>(json).also { paths ->
                require(paths.all(::displayablePath) && paths.distinct().size == paths.size)
            }
    }
}

private fun displayablePath(path: String): Boolean =
    path.none(Char::isISOControl) && File(path).isAbsolute &&
        path.drop(1).split('/').all { it.isNotEmpty() && it != "." && it != ".." }

/** Never infer access from a document URI or request a wider grant. Resolve on the read worker only. */
internal fun accessibleDirectory(path: String, roots: List<File>): Boolean = runCatching {
    require(displayablePath(path))
    val directory = File(path)
    val actual = directory.canonicalFile
    require(actual.path == path && actual.isDirectory && actual.canRead() && actual.canExecute())
    roots.any { actual.path.startsWith(it.canonicalPath + File.separator) }
}.getOrDefault(false)

internal sealed interface OpenWorkChange {
    data class Schedule(val next: Weekly?) : OpenWorkChange
    data class Revoke(val policy: FinishPolicy) : OpenWorkChange
    data class Add(val path: String) : OpenWorkChange {
        override fun toString() = "Add"
    }
    data class Remove(val path: String) : OpenWorkChange {
        override fun toString() = "Remove"
    }
}

internal interface OpenWorkWriter {
    fun weekly(scheduleJson: String)
    fun revoke(policyJson: String)
    fun add(path: String)
    fun remove(path: String)
}

/** Only the selected setting is revalidated. Another repository's policy cannot authorize a change. */
internal fun OpenWorkPreferences.applyConfirmed(
    fresh: OpenWorkPreferences,
    choice: OpenWorkChange,
    allowed: (String) -> Boolean,
    writer: OpenWorkWriter,
) {
    when (choice) {
        is OpenWorkChange.Schedule -> {
            require(digest != null && fresh.digest == digest && choice.next != digest.weekly)
            writer.weekly(choice.next?.let {
                require(it.valid)
                Json.encodeToString(Weekly.serializer(), it)
            }.orEmpty())
        }
        is OpenWorkChange.Revoke -> {
            val selected = choice.policy
            require(selected.standing && selected.valid() && selected in policies.orEmpty())
            require(selected in fresh.policies.orEmpty())
            writer.revoke(Json.encodeToString(FinishPolicy.serializer(), selected))
        }
        is OpenWorkChange.Add -> {
            require(folders != null && fresh.folders == folders && choice.path !in folders)
            require(allowed(choice.path))
            writer.add(choice.path)
        }
        is OpenWorkChange.Remove -> {
            require(folders != null && fresh.folders == folders && choice.path in folders)
            writer.remove(choice.path)
        }
    }
}
