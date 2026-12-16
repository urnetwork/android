package com.bringyour.network.autofill

import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.checkedSidecarReply
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerRead
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One login the vault holds, without its secrets: what the chooser shows and the fill matches. */
data class AutofillLogin(
    val entryId: String,
    val title: String,
    val username: String,
    val urls: List<String>,
    val hasPassword: Boolean,
    val hasCode: Boolean,
)

/** A chosen login's username and password, as Entry answers them. Never logged or kept. */
class AutofillSecret(
    val entryId: String,
    val username: String,
    val password: String,
    val urls: List<String>,
) {
    override fun toString(): String = "AutofillSecret"
}

/**
 * The sdk's Book answers the fill reads, as JSON text (sdk sidecar_mail_book.go:
 * State, Entry). Text that is not the answer it should be is a failed read,
 * never an empty one: an empty list would tell the person they have no login.
 */
internal object AutofillJson {
    /**
     * Book().State's logins: the vault entries under each category and those
     * of no category, live ones only, the secret-free summary State carries.
     * A part State could not read fails the read rather than leave its logins
     * out.
     */
    fun logins(json: String): BurnerRead<List<AutofillLogin>> {
        val state = try {
            SidecarJson.decodeFromString<StateJson>(checkedSidecarReply(json))
        } catch (_: Exception) {
            return malformed()
        }
        state.unavailable.orEmpty().firstOrNull { it.part == PART_CATEGORIES || it.part == PART_VAULT }?.let {
            return BurnerRead.Failed(BurnerFailure(it.code, it.message))
        }
        return read { logins(state) }
    }

    private fun logins(state: StateJson): List<AutofillLogin> {
        val categories = requireNotNull(state.categories) { "a book without its categories" }
        val sites = categories.filter { it.state != STATE_BURNED }.flatMap { it.sites.orEmpty() } +
            state.entries.orEmpty()
        return sites.filter { it.state == STATE_LIVE && it.entryId.isNotEmpty() }
            .distinctBy { it.entryId }
            .map { site ->
                AutofillLogin(
                    entryId = site.entryId,
                    title = site.title,
                    username = site.username,
                    urls = site.urls.orEmpty(),
                    hasPassword = site.hasPassword,
                    hasCode = site.hasTotp,
                )
            }
    }

    /** Book().Entry(entryId): the entry it names, live, or the sdk's refusal. */
    fun secret(json: String, entryId: String): BurnerRead<AutofillSecret> = BurnerJson.answer(json) {
        val answer = SidecarJson.decodeFromString<EntryAnswerJson>(json)
        require(answer.ok) { "an entry without ok" }
        val entry = requireNotNull(answer.entry) { "an answer without its entry" }
        require(entry.entryId == entryId) { "another entry" }
        require(entry.state == STATE_LIVE) { "an entry that is not live" }
        AutofillSecret(
            entryId = entry.entryId,
            username = entry.username,
            password = entry.password,
            urls = entry.urls.orEmpty(),
        )
    }

    private fun <T> read(decode: () -> T): BurnerRead<T> = try {
        BurnerRead.Ok(decode())
    } catch (_: Exception) {
        malformed()
    }

    // the decoder's words can quote what it read: none of it is kept
    private fun malformed(): BurnerRead.Failed = BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, ""))

    private const val PART_CATEGORIES = "categories"
    private const val PART_VAULT = "vault"
    private const val STATE_LIVE = "live"
    private const val STATE_BURNED = "burned"
}

@Serializable
private class StateJson(
    val categories: List<CategoryJson>? = null,
    val entries: List<SiteJson>? = null,
    val unavailable: List<UnavailableJson>? = null,
)

@Serializable
private class CategoryJson(
    val state: String = "",
    val sites: List<SiteJson>? = null,
)

@Serializable
private class SiteJson(
    @SerialName("entry_id") val entryId: String = "",
    val title: String = "",
    val username: String = "",
    val urls: List<String>? = null,
    @SerialName("has_password") val hasPassword: Boolean = false,
    @SerialName("has_totp") val hasTotp: Boolean = false,
    val state: String = "",
)

@Serializable
private class UnavailableJson(
    val part: String = "",
    val code: String = "",
    val message: String = "",
)

@Serializable
private class EntryAnswerJson(
    val ok: Boolean = false,
    val entry: EntryJson? = null,
)

@Serializable
private class EntryJson(
    @SerialName("entry_id") val entryId: String = "",
    val username: String = "",
    val password: String = "",
    val urls: List<String>? = null,
    val state: String = "",
)
