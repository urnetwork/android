package com.bringyour.network.autofill

import com.bringyour.network.ui.burner.BurnerCode
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerRead
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One login the vault holds, without its secrets: what the chooser shows and the fill matches. */
data class AutofillLogin(
    val entryId: String,
    val title: String,
    val username: String,
    val urls: List<String>,
    val hasPassword: Boolean,
    val hasCode: Boolean,
)

/** A chosen login's username and password, as FillCredential answers them. Never logged or kept. */
class AutofillSecret(
    val entryId: String,
    val username: String,
    val password: String,
    val urls: List<String>,
) {
    override fun toString(): String = "AutofillSecret"
}

/** Which logins a fill asks for: one page of [target]'s, by what the person typed. */
internal data class AutofillAsk(
    val target: AutofillTarget,
    // the logins in one page
    val limit: Int,
    // only those that hold a one-time code, for a form that takes nothing else
    val withCode: Boolean = false,
    val query: String = "",
    // the page before's [AutofillPage.cursor], "" for the first
    val cursor: String = "",
)

/** The exact requests and replies for the two scoped SDK reads. A malformed reply releases nothing. */
internal object AutofillJson {
    fun query(ask: AutofillAsk): String = buildJsonObject {
        when (ask.target) {
            is AutofillSiteCheck.Verified -> put("origin", "https://${ask.target.site.host}")
            is AutofillSiteCheck.App -> put("app", true)
        }
        put("max", ask.limit)
        if (ask.withCode) put("with_code", true)
        if (ask.query.isNotBlank()) put("query", ask.query)
        if (ask.cursor.isNotEmpty()) put("cursor", ask.cursor)
    }.toString()

    fun selection(entryId: String, site: AutofillSite, code: Boolean): String = buildJsonObject {
        put("entry_id", entryId)
        put("origin", "https://${site.host}")
        put("code", code)
    }.toString()

    fun logins(json: String, ask: AutofillAsk): BurnerRead<AutofillPage<AutofillLogin>> = BurnerJson.answer(json) {
        val answer = Json.decodeFromString<FillReply>(json)
        require(answer.ok && answer.credential == null)
        val accounts = requireNotNull(answer.accounts)
        require(accounts.logins.size <= ask.limit)
        // more comes with a cursor, and one that moves on
        require(accounts.more == accounts.cursor.isNotEmpty() && (!accounts.more || accounts.cursor != ask.cursor))
        val ids = mutableSetOf<String>()
        AutofillPage(
            accounts.logins.map { login ->
                require(login.entryId.isNotBlank() && ids.add(login.entryId))
                require(login.hasTotp || !ask.withCode)
                require(login.urls.isNotEmpty() && login.urls.all { url ->
                    val host = autofillStoredHostOf(url)
                    host != null && url == "https://$host" &&
                        (ask.target !is AutofillSiteCheck.Verified || ask.target.site.host == host)
                })
                AutofillLogin(
                    entryId = login.entryId,
                    title = login.title,
                    username = login.username,
                    urls = login.urls,
                    hasPassword = login.hasPassword,
                    hasCode = login.hasTotp,
                )
            },
            accounts.cursor,
        )
    }

    fun secret(json: String, entryId: String, site: AutofillSite): BurnerRead<AutofillSecret> = BurnerJson.answer(json) {
        val value = selected(json, entryId, site)
        require(value.oneTimeCode.isEmpty() && value.untilMs == 0L)
        AutofillSecret(value.entryId, value.username, value.password, listOf(value.origin))
    }

    fun code(json: String, entryId: String, site: AutofillSite): BurnerRead<List<BurnerCode>> = BurnerJson.answer(json) {
        val value = selected(json, entryId, site)
        require(value.username.isEmpty() && value.password.isEmpty())
        require(value.oneTimeCode.isNotEmpty() && value.oneTimeCode.all { it in '0'..'9' } && value.untilMs > 0L)
        listOf(
            BurnerCode(
                code = value.oneTimeCode,
                fromLogin = true,
                entryId = value.entryId,
                address = "",
                timeMillis = 0L,
                expiresMillis = value.untilMs,
            ),
        )
    }

    private fun selected(json: String, entryId: String, site: AutofillSite): FillValue {
        val answer = Json.decodeFromString<FillReply>(json)
        require(answer.ok && answer.accounts == null)
        val value = requireNotNull(answer.credential)
        require(value.entryId == entryId && value.origin == "https://${site.host}")
        return value
    }
}

@Serializable
private class FillReply(val ok: Boolean, val accounts: FillAccounts? = null, val credential: FillValue? = null)

@Serializable
private class FillAccounts(val logins: List<FillLogin>, val more: Boolean, val cursor: String = "")

@Serializable
private class FillLogin(
    @SerialName("entry_id") val entryId: String,
    val title: String,
    val username: String,
    val urls: List<String>,
    @SerialName("has_password") val hasPassword: Boolean,
    @SerialName("has_totp") val hasTotp: Boolean,
)

@Serializable
private class FillValue(
    @SerialName("entry_id") val entryId: String,
    val origin: String,
    val username: String = "",
    val password: String = "",
    @SerialName("one_time_code") val oneTimeCode: String = "",
    @SerialName("until_ms") val untilMs: Long = 0L,
)
