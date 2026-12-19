package com.bringyour.network.ui.bot.intent

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One snapshot from the bound holder's watcher. No counts can be inferred from Folders alone. */
internal sealed interface FolderCoverage {
    data object Unavailable : FolderCoverage
    data object Indexing : FolderCoverage
    enum class Warning { Periodic, Cache }
    data class Ready(val files: Long, val repositories: Long, val warning: Warning?) : FolderCoverage
}

/**
 * A changed or unreadable registration set invalidates the entire display. If the watcher alone is
 * unavailable, the member can still review and remove their own current registrations.
 */
internal class RegisteredFolders private constructor(
    val paths: List<String>,
    val coverage: Map<String, FolderCoverage>,
) {
    companion object {
        fun load(registrations: () -> String, snapshot: () -> String): RegisteredFolders {
            val paths = OpenWorkPreferences.readFolders(registrations())
            if (paths.isEmpty()) return RegisteredFolders(paths, emptyMap())
            val observed = runCatching { read(paths, snapshot()) }.getOrDefault(emptyMap())
            check(OpenWorkPreferences.readFolders(registrations()) == paths)
            return RegisteredFolders(paths, observed)
        }

        private fun read(paths: List<String>, json: String): Map<String, FolderCoverage> {
            val rows = SidecarJson.decodeFromString<List<JsonObject>>(json)
            require(rows.size == paths.size)
            val allowed = paths.toSet()
            val snapshot = mutableMapOf<String, FolderCoverage>()
            for (row in rows) {
                val path = row.text("path")
                require(path in allowed && path !in snapshot)
                val fields = setOf("path", "state")
                snapshot[path] = when (row.text("state")) {
                    "unavailable" -> {
                        require(row.keys == fields)
                        FolderCoverage.Unavailable
                    }
                    "indexing" -> {
                        require(row.keys == fields)
                        FolderCoverage.Indexing
                    }
                    "ready" -> {
                        val counts = fields + setOf("files", "repositories")
                        require(row.keys == counts || row.keys == counts + "warning")
                        val warning = if ("warning" !in row) null else when (row.text("warning")) {
                            "periodic" -> FolderCoverage.Warning.Periodic
                            "cache" -> FolderCoverage.Warning.Cache
                            else -> error("Unknown coverage warning")
                        }
                        FolderCoverage.Ready(row.count("files"), row.count("repositories"), warning)
                    }
                    else -> error("Unknown folder status")
                }
            }
            return snapshot
        }

        private fun JsonObject.text(key: String): String =
            getValue(key).jsonPrimitive.also { require(it.isString) }.content

        private fun JsonObject.count(key: String): Long {
            val raw = getValue(key).jsonPrimitive
            require(!raw.isString)
            val count = raw.content.toLong()
            require(count >= 0 && count.toString() == raw.content)
            return count
        }
    }
}
