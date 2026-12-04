package com.bringyour.network.ui.burner.category

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerRead
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal object BurnerCategoryJson {
    fun request(change: CategoryChange): String = buildJsonObject {
        when (change) {
            is CategoryChange.Create -> put("site", change.site)
            is CategoryChange.Pause -> {
                put("address", change.label)
                put("paused", change.paused)
            }
            is CategoryChange.Burn -> put("address", change.label)
            is CategoryChange.Login -> {
                change.entryId?.let { put("entry_id", it) }
                change.address?.let { put("address", it) }
                change.site?.let {
                    put("title", it)
                    putJsonArray("urls") { add(it) }
                }
                change.username?.let { put("username", it) }
                change.password?.let { put("password", it) }
                change.notes?.let { put("notes", it) }
            }
        }
    }.toString()

    fun secret(json: String, entryId: String, field: CategoryField): BurnerRead<CategorySecret?> =
        BurnerJson.answer(json) {
            val answer = SidecarJson.decodeFromString<EntryAnswer>(json)
            require(answer.ok)
            val entry = requireNotNull(answer.entry)
            require(entry.entryId == entryId)
            val text = when (field) {
                CategoryField.PASSWORD -> entry.password
                CategoryField.NOTES -> entry.notes
                CategoryField.CODE -> error("vault entry has no code")
            }
            text?.let { CategorySecret(it) }
        }

    /** Drops the raw PutEntry answer on the worker, before it can reach UI state. */
    fun written(change: CategoryChange, answer: SidecarAnswer): CategoryWrite {
        if (answer !is SidecarAnswer.Done) {
            return CategoryWrite(
                if (answer is SidecarAnswer.Refused && answer.code == SidecarAnswers.CODE_ERROR) {
                    answer.copy(message = "")
                } else {
                    answer
                },
            )
        }
        return runCatching {
            val result = SidecarJson.decodeFromString<WriteAnswer>(answer.value)
            require(result.ok)
            if (change is CategoryChange.Create) {
                require(result.label.isNotBlank() && result.address.isNotBlank())
                CategoryWrite(
                    SidecarAnswer.Done(""),
                    CategoryCreated(result.label, result.address, result.coverageCopy, result.noVaultEntry),
                )
            } else {
                require(change !is CategoryChange.Login || result.entryId.isNotBlank())
                CategoryWrite(SidecarAnswer.Done(""))
            }
        }.getOrElse {
            CategoryWrite(SidecarAnswer.Refused(SidecarAnswers.CODE_MALFORMED_ANSWER, ""))
        }
    }
}

@Serializable
private class EntryAnswer(val ok: Boolean, val entry: EntrySecrets? = null)

@Serializable
private class EntrySecrets(
    @SerialName("entry_id") val entryId: String,
    val password: String? = null,
    val notes: String? = null,
)

@Serializable
private class WriteAnswer(
    val ok: Boolean,
    val label: String = "",
    val address: String = "",
    @SerialName("entry_id") val entryId: String = "",
    @SerialName("coverage_copy") val coverageCopy: String = "",
    @SerialName("no_vault_entry") val noVaultEntry: Boolean = false,
)
