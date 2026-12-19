package com.bringyour.network.ui.bot.programs

import kotlinx.serialization.json.JsonObject

/** Opens the T51 review. The entry is the exact installed program version, not the release label. */
internal typealias OpenTemplateUpdate = (
    programId: String,
    entryId: String,
    template: String,
    repository: String,
    newVersion: String,
    proposal: Boolean,
) -> Unit

/** The page may offer a preview. It never grants permission to install or to run the template. */
internal class ProgramTemplateUpdate private constructor(
    val entryId: String,
    val template: String,
    val repository: String,
    val version: String,
    val proposal: Boolean,
) {
    companion object {
        private fun versionParts(text: String): List<String>? = text.split('.').takeIf { parts ->
            parts.all { part ->
                part.isNotEmpty() && (part.length == 1 || part.first() != '0') && part.all { it in '0'..'9' }
            }
        }

        // Match the release reader's dotted decimals, including versions larger than a Long.
        private fun newer(candidate: String, installed: String): Boolean {
            val next = versionParts(candidate) ?: return false
            val current = versionParts(installed) ?: return false
            for (index in 0 until maxOf(next.size, current.size)) {
                val a = next.getOrNull(index) ?: "0"
                val b = current.getOrNull(index) ?: "0"
                if (a.length != b.length) return a.length > b.length
                if (a != b) return a > b
            }
            return false
        }

        /** A fresh personal page can open a settings review. Never infer the program version. */
        fun drafts(row: ProgramRow, page: JsonObject): TemplateUpgrade? {
            if (row.kind != "template" || !row.trusted || row.source != null || row.schedulePaused) return null
            if ("favorite" !in page.strings("actions") || "schedule" !in page.strings("actions")) return null
            val origin = row.templateOrigin ?: return null
            val value = page["template_drafts"] as? JsonObject ?: return null
            if (value.id("program_id") != row.programId) return null
            val entry = value.id("entry_id") ?: return null
            val version = value.exact("version") ?: return null
            if (versionParts(version) == null || !origin.endsWith(" $version, unchanged")) return null
            val repository = value.exact("repository") ?: return null
            val model = if ("draft_model" in value) value.exact("draft_model") ?: return null else null
            if (model == "auto" || model == "none" || model?.any(Char::isWhitespace) == true) return null
            return TemplateUpgrade(row.programId, entry, "evals", repository, version, false, true, model)
        }

        fun read(row: ProgramRow, page: JsonObject): ProgramTemplateUpdate? {
            if (row.kind != "template" || "favorite" !in page.strings("actions")) return null
            val origin = row.templateOrigin ?: return null
            val value = page["template_update"] as? JsonObject ?: return null
            val entry = value.id("entry_id") ?: return null
            val installed = value.exact("installed_version") ?: return null
            val next = value.exact("version") ?: return null
            if (!origin.endsWith(" $installed") || !newer(next, installed)) return null
            val template = value.exact("template") ?: return null
            if (template != template.trim() || template.endsWith('.') || template.equals(".git", ignoreCase = true) ||
                template.any { it in "/\\:" }) return null
            val repository = value.exact("repository") ?: return null
            val proposal = value.flag("proposal") ?: return null
            if (!proposal && (!row.trusted || row.source != null || origin.startsWith("changed from "))) return null
            return ProgramTemplateUpdate(entry, template, repository, next, proposal)
        }
    }
}
