package com.bringyour.network.credential

import com.bringyour.network.autofill.AutofillFill
import com.bringyour.network.autofill.AutofillJson
import com.bringyour.network.autofill.AutofillRole
import com.bringyour.network.autofill.AutofillSettings
import com.bringyour.network.autofill.AutofillSite
import com.bringyour.network.autofill.AutofillSiteCheck
import com.bringyour.network.autofill.autofillHostOf
import com.bringyour.network.ui.burner.BurnerRead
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
)

internal sealed interface ProviderChoices {
    class ListOf(val choices: List<ProviderChoice>) : ProviderChoices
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

    private fun addresses(): ProviderChoices {
        val request = buildJsonObject { put("max", settings.maxLoginCount) }.toString()
        val answer = result(book.categories(request)).getValue("categories").jsonObject
        if (answer["ready"] != JsonPrimitive(true)) {
            return ProviderChoices.Elsewhere(answer["receiver"]?.jsonPrimitive?.content.orEmpty())
        }
        val rows = answer.getValue("addresses").jsonArray
        require(answer["more"] == JsonPrimitive(false) && rows.size <= settings.maxLoginCount)
        val addresses = rows.map { row ->
            row.jsonPrimitive.also { require(it.isString && '@' in it.content) }.content
        }
        require(addresses.size == addresses.distinct().size)
        return ProviderChoices.ListOf(
            listOf(ProviderChoice("")) + addresses.map { address -> ProviderChoice(address, address = address) },
        )
    }

    /** Assertions are scoped to the RP and the caller's allow list. Registration checks every exclusion. */
    fun choices(): ProviderChoices {
        if (passkey == null) return addresses()
        val query = buildJsonObject {
            put("rp_id", site)
            put("max", settings.maxLoginCount)
        }
        val reply = result(book.fillLogins(query.toString())).getValue("accounts").jsonObject
        val accounts = reply.getValue("logins").jsonArray
        require(reply["more"] == JsonPrimitive(false) && accounts.size <= settings.maxLoginCount)
        val entries = mutableSetOf<String>()
        val ids = mutableSetOf<String>()
        val matching = accounts.mapNotNull { element ->
            val account = element.jsonObject
            require(account.text("rp_id") == site)
            val id = account.text("credential_id")
            val entry = account.text("entry_id")
            require(entries.add(entry) && ids.add(id))
            if (passkey.create) {
                require(passkey.permits(id))
                null
            } else if (passkey.permits(id)) {
                ProviderChoice(account.text("username"), entry, id)
            } else {
                null
            }
        }
        if (!passkey.create) return ProviderChoices.ListOf(matching)
        val target = AutofillSiteCheck.Verified(AutofillSite(site))
        val request = AutofillJson.query(target, settings.maxLoginCount)
        val existing = AutofillJson.logins(book.fillLogins(request), target, settings.maxLoginCount)
        require(existing is BurnerRead.Ok)
        val compatible = existing.value.filter { it.username == passkey.username && it.entryId !in entries }
        if (compatible.isNotEmpty()) {
            return ProviderChoices.ListOf(compatible.map { ProviderChoice(it.username, it.entryId) })
        }
        return addresses()
    }

    /** Recheck the address and receiver at selection. A partial write never returns a password. */
    private fun save(choice: ProviderChoice, password: String?): Pair<String, String> {
        require(choice.entryId == null)
        val current = addresses()
        require(current is ProviderChoices.ListOf && current.choices.any { it.address == choice.address })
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
    fun password(choice: ProviderChoice): AutofillFill {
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
    fun passkey(choice: ProviderChoice, verified: Boolean, linked: Boolean): String {
        val request = requireNotNull(passkey)
        require(verified && (request.native == null || linked))
        val entry = choice.entryId ?: run {
            require(request.create)
            save(choice, null).first
        }
        return request.answer(book, entry, choice.credentialId, verified, linked)
    }
}
