package com.bringyour.network.sidecar

import android.content.Context
import android.net.Uri
import com.bringyour.sdk.SidecarConnectHost
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the sidecar asks to open: a sign-in's page, and the link that ends it. */
@Serializable
internal data class ConnectPage(
    val url: String,
    @SerialName("redirect_uri") val redirect: String = "",
    @SerialName("expires_at_ms") val expiresAtMillis: Long = 0,
)

/** An access token for a service of the account that the person picked, asked for as DESIGN-COMPUTE.md 25.5 has it. */
@Serializable
internal data class AccountRequest(val account: String = "", val scopes: List<String> = emptyList(), val interactive: Boolean = false)

@Serializable
private class AccountAnswerJson(
    @SerialName("access_token") val accessToken: String = "",
    val scopes: List<String> = emptyList(),
    val error: String = "",
)

internal sealed interface AccountAnswer {
    class Token(val accessToken: String, val scopes: List<String>) : AccountAnswer

    /** The service would ask the person, who isn't here to be asked. */
    data object ConsentRequired : AccountAnswer

    /** This phone doesn't have the account. */
    data object AccountMissing : AccountAnswer
}

/** The phone's own account picker, where the build has Google Play services. It throws where the person leaves it. */
internal fun interface AccountAuthorizer {
    fun authorize(request: AccountRequest): AccountAnswer
}

/**
 * Signs the person in to another service (DESIGN-COMPUTE.md 25.5): in their
 * own browser, or with the phone's account picker. The sdk calls it off the
 * main thread and waits. What it throws ends the sign-in, and only says that
 * it was left: an error's text could carry the page's address.
 */
internal class AndroidConnectHost(
    // opens a page and answers the link it came back by, null where the person left it
    private val openAndWait: (page: ConnectPage, timeoutMillis: Long) -> String?,
    // opens a page that comes back to the core itself
    private val openOnly: (url: String) -> Unit,
    private val accounts: AccountAuthorizer?,
    private val now: () -> Long = System::currentTimeMillis,
) : SidecarConnectHost {

    constructor(context: Context, accounts: AccountAuthorizer?) : this(
        openAndWait = { page, timeout ->
            val url = Uri.parse(page.url)
            // what ends the sign-in comes back to this process, which has to run until then
            SidecarSignInWindow.during(context, url.host.orEmpty()) { SidecarConnectPages.open(context, url, Uri.parse(page.redirect), timeout) }
        },
        openOnly = { url -> openPage(context, Uri.parse(url), newTask = true) },
        accounts = accounts,
    )

    override fun open(requestJson: String?): String {
        val page = connectPageOf(requestJson.orEmpty()) ?: throw ConnectLeft()
        if (page.redirect.isEmpty() || page.redirect.startsWith(LOOPBACK)) {
            openOnly(page.url)
            return ""
        }
        val timeout = if (page.expiresAtMillis == 0L) SIGN_IN_MILLIS else page.expiresAtMillis - now()
        if (timeout <= 0) throw ConnectLeft()
        return openAndWait(page, minOf(timeout, SIGN_IN_MILLIS)) ?: throw ConnectLeft()
    }

    override fun authorize(requestJson: String?): String {
        val request = accountRequestOf(requestJson.orEmpty()) ?: throw ConnectLeft()
        return accountAnswerJson((accounts ?: throw ConnectLeft()).authorize(request))
    }

    private companion object {
        const val LOOPBACK = "http://127.0.0.1"

        // the longest a page is waited for, whatever the sign-in allows
        const val SIGN_IN_MILLIS = 15 * 60 * 1000L
    }
}

internal class ConnectLeft : Exception("the sign-in was left")

/** The page of an Open request, null for one that is no secure web page. */
internal fun connectPageOf(requestJson: String): ConnectPage? = try {
    SidecarJson.decodeFromString<ConnectPage>(requestJson).takeIf { it.url.startsWith("https://") }
} catch (_: IllegalArgumentException) {
    null
}

internal fun accountRequestOf(requestJson: String): AccountRequest? = try {
    SidecarJson.decodeFromString<AccountRequest>(requestJson).takeIf { it.scopes.isNotEmpty() }
} catch (_: IllegalArgumentException) {
    null
}

internal fun accountAnswerJson(answer: AccountAnswer): String = SidecarJson.encodeToString(
    when (answer) {
        is AccountAnswer.Token -> AccountAnswerJson(accessToken = answer.accessToken, scopes = answer.scopes)
        AccountAnswer.ConsentRequired -> AccountAnswerJson(error = "consent_required")
        AccountAnswer.AccountMissing -> AccountAnswerJson(error = "account_missing")
    },
)
