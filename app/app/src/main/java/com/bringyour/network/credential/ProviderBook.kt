package com.bringyour.network.credential

import com.bringyour.network.autofill.AutofillAsk
import com.bringyour.network.autofill.AutofillFill
import com.bringyour.network.autofill.AutofillJson
import com.bringyour.network.autofill.AutofillPage
import com.bringyour.network.autofill.AutofillRole
import com.bringyour.network.autofill.AutofillSettings
import com.bringyour.network.autofill.AutofillSite
import com.bringyour.network.autofill.AutofillSiteCheck
import com.bringyour.network.autofill.autofillHostOf
import com.bringyour.network.ui.burner.BurnerRead
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Inline calls over the current fill grant. No service or activity retains an answer on disk. */
internal interface ProviderBook : PasskeyAuthenticator {
    fun fillLogins(request: String): String
    fun fillCredential(request: String): String
    fun categories(request: String): String
    fun createCategory(request: String): String
    fun generatePassword(request: String): String
    fun putEntry(request: String): String
}

/** A chooser label. A new category has neither an address nor an entry id yet. */
internal class ProviderChoice(
    val label: String,
    val entryId: String? = null,
    val credentialId: String? = null,
    val address: String? = null,
) {
    /** Its place in the list, which it keeps as pages come. */
    val key: String get() = entryId ?: address ?: ""
}

internal sealed interface ProviderChoices {
    /** One page. Its cursor asks for the page after it. */
    class ListOf(val page: AutofillPage<ProviderChoice>) : ProviderChoices
    class Elsewhere(val receiver: String) : ProviderChoices
}

/** Separates chooser reads, a confirmed write and a single sign-in. Synthetic books exercise all three. */
internal class ProviderAccount(
    val site: String,
    private val passkey: PasskeyRequest?,
    private val settings: AutofillSettings,
    private val book: ProviderBook,
) {
    init {
        require(autofillHostOf(site) == site)
        require(passkey == null || passkey.rp == site)
    }

    private val origin = "https://$site"

    private fun result(json: String): JsonObject {
        val answer = Json.parseToJsonElement(json).jsonObject
        require(answer["ok"] == JsonPrimitive(true) && "approval_id" !in answer)
        return answer
    }

    private fun JsonObject.text(key: String): String =
        getValue(key).jsonPrimitive.also { require(it.isString && it.content.isNotBlank()) }.content

    // the cursor of a reply that has more after it, which moves on from the one asked with
    private fun JsonObject.next(cursor: String): String {
        val next = get("cursor")?.jsonPrimitive?.content.orEmpty()
        require(get("more") == JsonPrimitive(next.isNotEmpty()) && (next.isEmpty() || next != cursor))
        return next
    }

    // pages after [cursor] until [enough] rows are held or the list ends: the sdk stops a page after so many entries
    private suspend fun <T> pages(cursor: String, enough: (List<T>) -> Boolean, read: (String) -> AutofillPage<T>): AutofillPage<T> {
        val rows = mutableListOf<T>()
        var next = cursor
        do {
            val page = withTimeout(settings.readWaitMillis) { read(next) }
            rows += page.rows
            next = page.cursor
        } while (next.isNotEmpty() && !enough(rows))
        return AutofillPage(rows, next)
    }

    // a new address first, whatever the person typed, then the current ones
    private fun addresses(query: String, cursor: String): ProviderChoices {
        val request = buildJsonObject {
            put("max", settings.maxLoginCount)
            if (query.isNotBlank()) put("query", query)
            if (cursor.isNotEmpty()) put("cursor", cursor)
        }
        val answer = result(book.categories(request.toString())).getValue("categories").jsonObject
        if (answer["ready"] != JsonPrimitive(true)) {
            return ProviderChoices.Elsewhere(answer["receiver"]?.jsonPrimitive?.content.orEmpty())
        }
        val rows = answer.getValue("addresses").jsonArray
        require(rows.size <= settings.maxLoginCount)
        val addresses = rows.map { row ->
            row.jsonPrimitive.also { require(it.isString && '@' in it.content) }.content
        }
        require(addresses.size == addresses.distinct().size)
        val fresh = if (cursor.isEmpty()) listOf(ProviderChoice("")) else emptyList()
        return ProviderChoices.ListOf(
            AutofillPage(fresh + addresses.map { address -> ProviderChoice(address, address = address) }, answer.next(cursor)),
        )
    }

    // one page of this site's passkeys, each with its credential's id
    private fun passkeys(query: String, cursor: String): AutofillPage<ProviderChoice> {
        val request = buildJsonObject {
            put("rp_id", site)
            put("max", settings.maxLoginCount)
            if (query.isNotBlank()) put("query", query)
            if (cursor.isNotEmpty()) put("cursor", cursor)
        }
        val reply = result(book.fillLogins(request.toString())).getValue("accounts").jsonObject
        val accounts = reply.getValue("logins").jsonArray
        require(accounts.size <= settings.maxLoginCount)
        val rows = accounts.map { element ->
            val account = element.jsonObject
            require(account.text("rp_id") == site)
            ProviderChoice(account.text("username"), account.text("entry_id"), account.text("credential_id"))
        }
        return AutofillPage(rows, reply.next(cursor))
    }

    private fun distinct(rows: List<ProviderChoice>) =
        require(rows.distinctBy { it.entryId }.size == rows.size && rows.distinctBy { it.credentialId }.size == rows.size)

    /**
     * What the person can choose from: the first page, or for [query], what
     * they typed, and [cursor] the ones after it. A list has no most: it is
     * read a page at a time, and narrowed by the sdk.
     */
    suspend fun choices(query: String = "", cursor: String = ""): ProviderChoices {
        val request = passkey ?: return addresses(query, cursor)
        if (!request.create) {
            // within the caller's allow list, which the sdk doesn't know
            val matching = pages(cursor, { it.isNotEmpty() }) { from ->
                val page = passkeys(query, from)
                distinct(page.rows)
                page.copy(rows = page.rows.filter { request.permits(requireNotNull(it.credentialId)) })
            }
            return ProviderChoices.ListOf(matching)
        }
        if (query.isNotBlank() || cursor.isNotEmpty()) return addresses(query, cursor)
        // a registration checks every passkey here against the caller's exclusions, then offers this name's own login
        val held = pages(cursor, { false }) { from -> passkeys("", from) }.rows
        distinct(held)
        require(held.all { request.permits(requireNotNull(it.credentialId)) })
        val entries = held.mapTo(mutableSetOf()) { it.entryId }
        val target = AutofillSiteCheck.Verified(AutofillSite(site))
        val compatible = pages(cursor, { false }) { from ->
            val ask = AutofillAsk(target, settings.maxLoginCount, cursor = from)
            val existing = AutofillJson.logins(book.fillLogins(AutofillJson.query(ask)), ask)
            require(existing is BurnerRead.Ok)
            existing.value.copy(rows = existing.value.rows.filter { it.username == request.username && it.entryId !in entries })
        }.rows
        if (compatible.isNotEmpty()) {
            return ProviderChoices.ListOf(AutofillPage(compatible.map { ProviderChoice(it.username, it.entryId) }, ""))
        }
        return addresses(query, cursor)
    }

    /** Recheck the address and receiver at selection. A partial write never returns a password. */
    private suspend fun save(choice: ProviderChoice, password: String?): Pair<String, String> {
        require(choice.entryId == null)
        val current = pages("", { rows -> rows.any { it.address == choice.address } }) { from ->
            val page = addresses(choice.address.orEmpty(), from)
            require(page is ProviderChoices.ListOf)
            page.page
        }
        require(current.rows.any { it.address == choice.address })
        var createdId: String? = null
        val address = choice.address ?: run {
            val request = buildJsonObject { put("site", origin) }
            val made = result(book.createCategory(request.toString()))
            require(made["no_vault_entry"] != JsonPrimitive(true))
            createdId = made.text("entry_id")
            made.text("address")
        }
        val username = passkey?.username ?: address
        val update = buildJsonObject {
            createdId?.let { put("entry_id", it) }
            put("address", address)
            put("username", username)
            put("title", site)
            putJsonArray("urls") { add(JsonPrimitive(origin)) }
            password?.let { put("password", it) }
        }
        val written = result(book.putEntry(update.toString()))
        val id = written.text("entry_id")
        require(createdId == null || createdId == id)
        return id to username
    }

    /** Fill only the freshly written login, re-read through the normal origin-scoped path. */
    suspend fun password(choice: ProviderChoice): AutofillFill {
        require(passkey == null)
        val policy = buildJsonObject {
            put("policy", buildJsonObject {
                put("length", settings.generatedPasswordLength)
                putJsonArray("classes") {
                    listOf("lowercase", "uppercase", "digits", "symbols").forEach { add(JsonPrimitive(it)) }
                }
            })
        }
        val password = Json.parseToJsonElement(book.generatePassword(policy.toString())).jsonObject.text("password")
        require(password.length == settings.generatedPasswordLength)
        val (id, username) = save(choice, password)
        val requested = AutofillSite(site)
        val value = AutofillJson.secret(book.fillCredential(AutofillJson.selection(id, requested, false)), id, requested)
        require(value is BurnerRead.Ok && value.value.username == username && value.value.password == password)
        return AutofillFill(mapOf(AutofillRole.USERNAME to username, AutofillRole.PASSWORD to password))
    }

    /** No category or credential is made before the verified person's explicit confirmation. */
    suspend fun passkey(choice: ProviderChoice, verified: Boolean, linked: Boolean): String {
        val request = requireNotNull(passkey)
        require(verified && (request.native == null || linked))
        val entry = choice.entryId ?: run {
            require(request.create)
            save(choice, null).first
        }
        return request.answer(book, entry, choice.credentialId, verified, linked)
    }
}
